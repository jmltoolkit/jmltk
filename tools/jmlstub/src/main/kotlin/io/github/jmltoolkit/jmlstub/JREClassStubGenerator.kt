/* This file is part of jmltoolkit project - https://github.com/jmltoolkit
 * jmltk is licensed under the Lesser GNU General Public License Version 2 and Apache License
 * SPDX-License-Identifier: LGPL-3.0-or-later Apache-2.0
 */
package io.github.jmltoolkit.jmlstub

import com.github.javaparser.StaticJavaParser
import com.github.javaparser.ast.CompilationUnit
import com.github.javaparser.ast.Modifier
import com.github.javaparser.ast.NodeList
import com.github.javaparser.ast.body.AnnotationDeclaration
import com.github.javaparser.ast.body.ClassOrInterfaceDeclaration
import com.github.javaparser.ast.body.ConstructorDeclaration
import com.github.javaparser.ast.body.FieldDeclaration
import com.github.javaparser.ast.body.MethodDeclaration
import com.github.javaparser.ast.body.Parameter
import com.github.javaparser.ast.body.TypeDeclaration
import com.github.javaparser.ast.body.VariableDeclarator
import com.github.javaparser.ast.expr.AnnotationExpr
import com.github.javaparser.ast.expr.ArrayInitializerExpr
import com.github.javaparser.ast.expr.BooleanLiteralExpr
import com.github.javaparser.ast.expr.CharLiteralExpr
import com.github.javaparser.ast.expr.ClassExpr
import com.github.javaparser.ast.expr.DoubleLiteralExpr
import com.github.javaparser.ast.expr.Expression
import com.github.javaparser.ast.expr.IntegerLiteralExpr
import com.github.javaparser.ast.expr.MarkerAnnotationExpr
import com.github.javaparser.ast.expr.MemberValuePair
import com.github.javaparser.ast.expr.Name
import com.github.javaparser.ast.expr.NormalAnnotationExpr
import com.github.javaparser.ast.expr.NullLiteralExpr
import com.github.javaparser.ast.expr.SimpleName
import com.github.javaparser.ast.expr.SingleMemberAnnotationExpr
import com.github.javaparser.ast.expr.StringLiteralExpr
import com.github.javaparser.ast.jml.clauses.JmlClause
import com.github.javaparser.ast.jml.clauses.JmlClauseKeyword.*
import com.github.javaparser.ast.jml.clauses.JmlClauseKind
import com.github.javaparser.ast.jml.clauses.JmlContract
import com.github.javaparser.ast.jml.clauses.JmlContractBehavior
import com.github.javaparser.ast.jml.clauses.JmlBehaviorKeyword
import com.github.javaparser.ast.jml.clauses.JmlMultiExprClause
import com.github.javaparser.ast.jml.clauses.JmlSignalsClause
import com.github.javaparser.ast.jml.clauses.JmlSimpleExprClause
import com.github.javaparser.ast.stmt.BlockStmt
import com.github.javaparser.ast.type.ArrayType
import com.github.javaparser.ast.type.ClassOrInterfaceType
import com.github.javaparser.ast.type.PrimitiveType
import com.github.javaparser.ast.type.ReferenceType
import com.github.javaparser.ast.type.Type
import com.github.javaparser.ast.type.TypeParameter
import com.github.javaparser.ast.type.VoidType
import com.github.javaparser.ast.type.WildcardType
import java.lang.reflect.Constructor
import java.lang.reflect.Field
import java.lang.reflect.GenericArrayType
import java.lang.reflect.Method
import java.lang.reflect.Modifier as JavaModifier
import java.lang.reflect.ParameterizedType
import java.lang.reflect.TypeVariable
import java.lang.reflect.WildcardType as ReflectWildcardType

/**
 * Generates a Java/JML stub compilation unit for a JRE class using reflection.
 *
 * Supertypes, interfaces, type parameters, field types, method signatures, exceptions,
 * annotations and varargs are reconstructed from reflection's generic type information. Primitive
 * and array types are built as proper JavaParser type nodes, and nested classes use their canonical
 * dotted name (`java.lang.invoke.MethodHandles.Lookup`) instead of the binary `$` name. Concrete
 * methods and constructors receive a throwing body so generated stubs reparse and compile; abstract
 * and native methods keep no body. Deterministic sorting makes output independent of reflection
 * order.
 *
 * @param clazz class to generate a stub for
 */
class JREClassStubGenerator(private val clazz: Class<*>) {
    /**
     * Generates the stub compilation unit for [clazz].
     */
    fun generate(): CompilationUnit = buildSourceFromClass(clazz)

    private fun buildSourceFromClass(clazz: Class<*>): CompilationUnit {
        val imports = sortedSetOf<String>()
        val cu = CompilationUnit()
        val packageName = clazz.packageName
        if (!packageName.isNullOrBlank()) {
            cu.setPackageDeclaration(packageName)
        }

        val type: TypeDeclaration<*> = when {
            clazz.isInterface -> cu.addInterface(clazz.simpleName)
            clazz.isAnnotation -> cu.addAnnotationDeclaration(clazz.simpleName)
            clazz.isEnum -> cu.addEnum(clazz.simpleName)
            else -> cu.addClass(clazz.simpleName)
        }
        type.modifiers.clear()
        type.modifiers.addAll(getModifier(clazz.modifiers).map { Modifier(it) })
        clazz.annotations.filter { it.isStubAnnotation() }.sortedBy { it.annotationClass.java.name }.forEach { annotation ->
            type.addAnnotation(annotation.toJavaParser(imports))
        }

        if (type is ClassOrInterfaceDeclaration) {
            clazz.typeParameters.forEach { type.addTypeParameter(it.toTypeParameter(imports)) }
            if (!type.isInterface) {
                val superClass = clazz.genericSuperclass
                if (superClass != null && rawClassOf(superClass) != Any::class.java) {
                    type.extendedTypes().add(superClass.toAstType(imports) as ClassOrInterfaceType)
                }
                clazz.genericInterfaces.forEach { iface ->
                    type.implementedTypes().add(iface.toAstType(imports) as ClassOrInterfaceType)
                }
            } else {
                clazz.genericInterfaces.forEach { iface ->
                    type.extendedTypes().add(iface.toAstType(imports) as ClassOrInterfaceType)
                }
            }
        }

        clazz.declaredFields
            .filterNot { it.isSynthetic }
            .sortedBy { it.name }
            .forEach { field -> addField(type, field, imports) }

        clazz.declaredConstructors
            .filterNot { it.isSynthetic }
            .sortedWith(constructorComparator)
            .forEach { constructor -> addConstructor(type, constructor, imports) }

        clazz.declaredMethods
            .filterNot { it.isSynthetic || isClinitOrInit(it.name) }
            .sortedWith(methodComparator)
            .forEach { method -> addMethod(type, method, imports) }

        imports.forEach { cu.addImport(it) }
        return cu
    }

    private fun addField(type: TypeDeclaration<*>, field: Field, imports: MutableSet<String>) {
        val modifiers = NodeList<Modifier>()
        getModifier(field.modifiers).forEach { modifiers.add(Modifier(it)) }
        val annotations = NodeList<AnnotationExpr>()
        field.annotations.filter { it.isStubAnnotation() }.sortedBy { it.annotationClass.java.name }.forEach {
            annotations.add(it.toJavaParser(imports))
        }
        val variable = VariableDeclarator(field.genericType.toAstType(imports), field.name)
        val declaration = FieldDeclaration(modifiers, annotations, NodeList(variable))
        type.members.add(declaration)
    }

    private fun addConstructor(
        type: TypeDeclaration<*>,
        constructor: Constructor<*>,
        imports: MutableSet<String>,
    ) {
        val declaration = ConstructorDeclaration()
        declaration.name = SimpleName(type.nameAsString)
        declaration.modifiers.clear()
        getBehaviorModifier(constructor.modifiers).forEach {
            declaration.modifiers.add(Modifier(it))
        }
        constructor.annotations.filter { it.isStubAnnotation() }.sortedBy { it.annotationClass.java.name }.forEach {
            declaration.addAnnotation(it.toJavaParser(imports))
        }
        constructor.typeParameters.forEach {
            declaration.addTypeParameter(it.toTypeParameter(imports))
        }
        declaration.parameters.addAll(
            buildParameters(
                constructor.genericParameterTypes,
                constructor.parameters,
                constructor.isVarArgs,
                imports,
            )
        )
        constructor.genericExceptionTypes.forEach {
            declaration.addThrownException(it.toAstType(imports) as ReferenceType)
        }
        declaration.setBody(stubBody())
        type.members.add(declaration)
    }

    private fun addMethod(type: TypeDeclaration<*>, method: Method, imports: MutableSet<String>) {
        val declaration = MethodDeclaration()
        declaration.name = SimpleName(method.name)
        declaration.modifiers.clear()
        getBehaviorModifier(method.modifiers).forEach {
            declaration.modifiers.add(Modifier(it))
        }
        method.annotations.filter { it.isStubAnnotation() }.sortedBy { it.annotationClass.java.name }.forEach {
            declaration.addAnnotation(it.toJavaParser(imports))
        }
        method.typeParameters.forEach {
            declaration.addTypeParameter(it.toTypeParameter(imports))
        }
        val returnType = method.genericReturnType.toAstType(imports)
        method.annotatedReturnType.annotations.filter { it.isStubAnnotation() }.sortedBy { it.annotationClass.java.name }.forEach {
            returnType.annotations.add(it.toJavaParser(imports))
        }
        declaration.setType(returnType)
        declaration.parameters.addAll(
            buildParameters(
                method.genericParameterTypes,
                method.parameters,
                method.isVarArgs,
                imports,
            )
        )
        method.genericExceptionTypes.forEach {
            declaration.addThrownException(it.toAstType(imports) as ReferenceType)
        }
        val isAbstractOrNative =
            JavaModifier.isAbstract(method.modifiers) || JavaModifier.isNative(method.modifiers)
        if (clazz.isInterface &&
            !isAbstractOrNative &&
            !JavaModifier.isStatic(method.modifiers) &&
            !JavaModifier.isPrivate(method.modifiers)
        ) {
            declaration.modifiers.add(Modifier(Modifier.DefaultKeyword.DEFAULT))
        }
        declaration.setBody(if (isAbstractOrNative) null else stubBody())
        declaration.addStubContracts()
        type.members.add(declaration)
    }

    private fun buildParameters(
        genericTypes: Array<java.lang.reflect.Type>,
        parameters: Array<java.lang.reflect.Parameter>,
        varArgs: Boolean,
        imports: MutableSet<String>,
    ): NodeList<Parameter> {
        val result = NodeList<Parameter>()
        parameters.forEachIndexed { index, parameter ->
            var type = genericTypes[index]
            val isVarArgs = varArgs && index == parameters.lastIndex
            if (isVarArgs) {
                type = stripOneArray(type)
            }
            val ast = Parameter(type.toAstType(imports), parameter.name)
            parameter.annotations.filter { it.isStubAnnotation() }.sortedBy { it.annotationClass.java.name }.forEach {
                ast.addAnnotation(it.toJavaParser(imports))
            }
            if (isVarArgs) {
                ast.isVarArgs = true
            }
            result.add(ast)
        }
        return result
    }
}

private val constructorComparator: Comparator<Constructor<*>> =
    compareBy<Constructor<*>> { it.parameterCount }
        .thenBy { it.genericParameterTypes.joinToString(",") { t -> t.typeName } }

private val methodComparator: Comparator<Method> =
    compareBy<Method> { it.name }
        .thenBy { it.parameterCount }
        .thenBy { it.genericParameterTypes.joinToString(",") { t -> t.typeName } }
        .thenBy { it.genericReturnType.typeName }

private fun isClinitOrInit(name: String): Boolean = name == "<clinit>" || name == "<init>"

private fun Annotation.isStubAnnotation(): Boolean {
    val type = annotationClass.java
    if (!JavaModifier.isPublic(type.modifiers)) return false
    val name = type.canonicalName ?: type.name
    return !name.startsWith("jdk.internal.") &&
        !name.startsWith("sun.") &&
        !name.startsWith("com.sun.")
}

private fun getBehaviorModifier(modifiers: Int): List<Modifier.DefaultKeyword> =
    getModifier(modifiers).filterNot { it == Modifier.DefaultKeyword.TRANSIENT }

private fun stubBody(): BlockStmt =
    BlockStmt().apply {
        addStatement(StaticJavaParser.parseStatement("throw new UnsupportedOperationException();"))
    }

private fun rawClassOf(type: java.lang.reflect.Type): Class<*>? = when (type) {
    is Class<*> -> type
    is ParameterizedType -> type.rawType as? Class<*>
    else -> null
}

private fun stripOneArray(type: java.lang.reflect.Type): java.lang.reflect.Type = when (type) {
    is Class<*> -> {
        require(type.isArray) { "Varargs parameter type is not an array: ${type.name}" }
        type.componentType
    }

    is GenericArrayType -> type.genericComponentType

    else -> throw IllegalArgumentException("Varargs parameter type is not an array: $type")
}

private fun TypeVariable<*>.toTypeParameter(imports: MutableSet<String>): TypeParameter {
    val typeBounds = NodeList<ClassOrInterfaceType>()
    bounds.filterNot { rawClassOf(it) == Any::class.java }.forEach { bound ->
        typeBounds.add(bound.toAstType(imports) as ClassOrInterfaceType)
    }
    return TypeParameter(name, typeBounds)
}

private fun java.lang.reflect.Type.toAstType(imports: MutableSet<String>): Type = when (this) {
    is Class<*> -> classToAstType(imports)

    is ParameterizedType -> {
        val raw = (rawType as Class<*>).classToAstType(imports) as ClassOrInterfaceType
        val arguments = NodeList<Type>()
        actualTypeArguments.forEach { arguments.add(it.toAstType(imports)) }
        raw.setTypeArguments(arguments)
        raw
    }

    is GenericArrayType -> ArrayType(genericComponentType.toAstType(imports))

    is ReflectWildcardType -> {
        val upper = upperBounds.firstOrNull()
        val lower = lowerBounds.firstOrNull()
        when {
            lower != null && rawClassOf(lower) != Any::class.java ->
                WildcardType().setSuperType(lower.toAstType(imports) as ReferenceType)

            upper != null && rawClassOf(upper) != Any::class.java ->
                WildcardType(upper.toAstType(imports) as ReferenceType)

            else -> WildcardType()
        }
    }

    is TypeVariable<*> -> StaticJavaParser.parseType(name)

    else -> throw IllegalArgumentException("Unsupported reflection type: $this")
}

private fun Class<*>.classToAstType(imports: MutableSet<String>): Type {
    if (isPrimitive) {
        return when (name) {
            "boolean" -> PrimitiveType.booleanType()
            "char" -> PrimitiveType.charType()
            "byte" -> PrimitiveType.byteType()
            "short" -> PrimitiveType.shortType()
            "int" -> PrimitiveType.intType()
            "long" -> PrimitiveType.longType()
            "float" -> PrimitiveType.floatType()
            "double" -> PrimitiveType.doubleType()
            "void" -> VoidType()
            else -> throw IllegalArgumentException("Unknown primitive type: $name")
        }
    }
    if (isArray) {
        return ArrayType(componentType.classToAstType(imports))
    }
    val canonical = canonicalName ?: name.replace('$', '.')
    imports.add(canonical)
    return StaticJavaParser.parseType(canonical)
}

internal fun MethodDeclaration.addStubContracts() {
    addStubNormalBehaviorContract()
    addStubExceptionalBehaviorContract()
}

private fun MethodDeclaration.addStubExceptionalBehaviorContract() {
    if (this.thrownExceptions.isEmpty()) return

    val c = JmlContract()
    c.setBehavior(JmlContractBehavior(JmlBehaviorKeyword.EXCEPTIONAL))
    c.addModifier(Modifier.DefaultKeyword.PUBLIC)
    c.setName(SimpleName("with_exception"))

    c.clauses.add(clauseRequires("true"))
    c.clauses.add(clauseEnsures("true"))

    this.thrownExceptions.forEach {
        c.clauses.add(clauseSignals(it, "true"))
    }

    c.clauses.add(clauseAssignable("\\everything"))

    addContract(c)
}

private fun MethodDeclaration.addStubNormalBehaviorContract() {
    val c = JmlContract()
    c.setBehavior(JmlContractBehavior(JmlBehaviorKeyword.NORMAL))
    c.addModifier(Modifier.DefaultKeyword.PUBLIC)
    c.setName(SimpleName("normal"))

    c.clauses.add(clauseRequires("true"))
    c.clauses.add(clauseEnsures("true"))
    c.clauses.add(clauseAssignable("\\everything"))

    addContract(c)
}

internal fun clauseSignals(
    it: ReferenceType,
    expr: String,
) = JmlSignalsClause(
    Parameter(it.clone(), "e"),
    StaticJavaParser.parseJmlExpression(expr),
)

internal fun clauseRequires(expr: String): JmlClause =
    JmlSimpleExprClause(JmlClauseKind(REQUIRES), null, NodeList(), StaticJavaParser.parseJmlExpression(expr))

internal fun clauseEnsures(expr: String): JmlClause =
    JmlSimpleExprClause(JmlClauseKind(ENSURES), null, NodeList(), StaticJavaParser.parseJmlExpression(expr))

internal fun clauseAssignable(expr: String): JmlClause = JmlMultiExprClause(
    JmlClauseKind(ASSIGNABLE),
    null,
    NodeList(),
    NodeList(StaticJavaParser.parseJmlExpression<Expression>(expr)),
)

@Suppress("UNCHECKED_CAST")
internal fun Annotation.toJavaParser(imports: MutableSet<String> = mutableSetOf()): AnnotationExpr {
    val annotationType = this.annotationClass.java
    val canonicalName = annotationType.canonicalName ?: annotationType.name
    imports.add(canonicalName)
    val name = Name(canonicalName)

    val memberMethods = annotationType.declaredMethods
        .filter { it.name != "annotationType" }
        .sortedBy { it.name }

    if (memberMethods.isEmpty()) {
        return MarkerAnnotationExpr(name)
    }

    val pairs = NodeList<MemberValuePair>()
    var singleValue: Expression? = null
    for (method in memberMethods) {
        method.isAccessible = true
        val value = method.invoke(this)
        val expr = value.toExpression(imports)
        if (memberMethods.size == 1 && method.name == "value") {
            singleValue = expr
        } else {
            pairs.add(MemberValuePair(SimpleName(method.name), expr))
        }
    }

    return when {
        singleValue != null -> SingleMemberAnnotationExpr(name, singleValue)
        pairs.isNotEmpty() -> NormalAnnotationExpr(name, pairs)
        else -> MarkerAnnotationExpr(name)
    }
}

internal fun Any?.toExpression(imports: MutableSet<String> = mutableSetOf()): Expression {
    if (this == null) {
        return NullLiteralExpr()
    }
    if (this.javaClass.isArray) {
        val elements = NodeList<Expression>()
        val length = java.lang.reflect.Array.getLength(this)
        for (index in 0 until length) {
            elements.add(java.lang.reflect.Array.get(this, index).toExpression(imports))
        }
        return ArrayInitializerExpr(elements)
    }
    return when (this) {
        is String -> StringLiteralExpr(this)

        is Boolean -> BooleanLiteralExpr(this)

        is Char -> CharLiteralExpr(this)

        is Int -> IntegerLiteralExpr(toString())

        is Long -> IntegerLiteralExpr("${this}L")

        is Float -> DoubleLiteralExpr("${this}f")

        is Double -> DoubleLiteralExpr(toString())

        is Short -> IntegerLiteralExpr(toString())

        is Byte -> IntegerLiteralExpr(toString())

        is Class<*> -> ClassExpr(classToAstType(imports))

        is Enum<*> -> {
            val enumClass = javaClass.enclosingClass ?: javaClass
            val enumName = enumClass.canonicalName ?: enumClass.name.replace('$', '.')
            imports.add(enumName)
            StaticJavaParser.parseExpression("$enumName.$name")
        }

        is Annotation -> toJavaParser(imports)

        else -> throw IllegalArgumentException("Unsupported annotation value type: ${this::class.java.name}")
    }
}
