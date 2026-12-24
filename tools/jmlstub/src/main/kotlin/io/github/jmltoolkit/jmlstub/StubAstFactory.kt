/* This file is part of jmltoolkit project - https://github.com/jmltoolkit
 * jmltk is licensed under the Lesser GNU General Public License Version 2 and Apache License
 * SPDX-License-Identifier: LGPL-3.0-or-later Apache-2.0
 */
package io.github.jmltoolkit.jmlstub

import com.github.javaparser.StaticJavaParser
import com.github.javaparser.ast.Modifier
import com.github.javaparser.ast.NodeList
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
import com.github.javaparser.ast.jml.clauses.JmlBehaviorKeyword
import com.github.javaparser.ast.jml.clauses.JmlClause
import com.github.javaparser.ast.jml.clauses.JmlClauseKeyword.ASSIGNABLE
import com.github.javaparser.ast.jml.clauses.JmlClauseKeyword.ENSURES
import com.github.javaparser.ast.jml.clauses.JmlClauseKeyword.REQUIRES
import com.github.javaparser.ast.jml.clauses.JmlClauseKind
import com.github.javaparser.ast.jml.clauses.JmlContract
import com.github.javaparser.ast.jml.clauses.JmlContractBehavior
import com.github.javaparser.ast.jml.clauses.JmlMultiExprClause
import com.github.javaparser.ast.jml.clauses.JmlSignalsClause
import com.github.javaparser.ast.jml.clauses.JmlSimpleExprClause
import com.github.javaparser.ast.stmt.BlockStmt
import com.github.javaparser.ast.stmt.Statement
import com.github.javaparser.ast.type.ArrayType
import com.github.javaparser.ast.type.ClassOrInterfaceType
import com.github.javaparser.ast.type.PrimitiveType
import com.github.javaparser.ast.type.ReferenceType
import com.github.javaparser.ast.type.Type
import com.github.javaparser.ast.type.TypeParameter
import com.github.javaparser.ast.type.VoidType
import com.github.javaparser.ast.type.WildcardType
import javassist.CtClass
import javassist.bytecode.AccessFlag
import javassist.bytecode.SignatureAttribute
import java.lang.reflect.Constructor
import java.lang.reflect.Method
import java.lang.reflect.Modifier as JavaModifier
import java.lang.reflect.ParameterizedType
import java.lang.reflect.TypeVariable
import java.lang.reflect.WildcardType as ReflectWildcardType

/**
 * Shared factory for constructing stub AST nodes and converting reflection/Javassist types,
 * annotations and modifiers into JavaParser AST nodes.
 *
 * Both [JREClassStubGenerator] and [ClassStubGenerator] use this factory so generated types,
 * fields, constructors and methods share the same visibility policy (all non-synthetic declared
 * members are kept), body policy (concrete methods and constructors throw
 * `UnsupportedOperationException`, abstract/native methods have no body), contract generation and
 * type/annotation conversion.
 */
internal object StubAstFactory {
    /**
     * Adds a field with the given type, modifiers and annotations to [type].
     */
    fun addField(
        type: TypeDeclaration<*>,
        name: String,
        astType: Type,
        modifiers: List<Modifier.DefaultKeyword>,
        annotations: List<AnnotationExpr> = emptyList(),
    ): FieldDeclaration {
        val modifierList = NodeList<Modifier>()
        modifiers.forEach { modifierList.add(Modifier(it)) }
        val annotationList = NodeList<AnnotationExpr>()
        annotations.forEach { annotationList.add(it) }
        val declaration = FieldDeclaration(
            modifierList,
            annotationList,
            NodeList(VariableDeclarator(astType, name)),
        )
        type.members.add(declaration)
        return declaration
    }

    /**
     * Adds a constructor to [type] with a non-empty throwing body.
     */
    fun addConstructor(
        type: TypeDeclaration<*>,
        modifiers: List<Modifier.DefaultKeyword>,
        typeParameters: List<TypeParameter> = emptyList(),
        parameters: List<Parameter> = emptyList(),
        exceptions: List<ReferenceType> = emptyList(),
        annotations: List<AnnotationExpr> = emptyList(),
        throwUnsupported: Boolean = true,
    ): ConstructorDeclaration {
        val declaration = ConstructorDeclaration()
        declaration.name = SimpleName(type.nameAsString)
        declaration.modifiers.clear()
        modifiers.forEach { declaration.modifiers.add(Modifier(it)) }
        annotations.forEach { declaration.annotations.add(it) }
        typeParameters.forEach { declaration.typeParameters.add(it) }
        parameters.forEach { declaration.parameters.add(it) }
        exceptions.forEach { declaration.thrownExceptions.add(it) }
        declaration.setBody(stubBody(throwUnsupported))
        type.members.add(declaration)
        return declaration
    }

    /**
     * Adds a method to [type]. Abstract/native methods have no body; concrete methods get a
     * throwing body. Interface default methods receive the `default` modifier automatically.
     */
    fun addMethod(
        type: TypeDeclaration<*>,
        name: String,
        returnType: Type,
        modifiers: List<Modifier.DefaultKeyword>,
        typeParameters: List<TypeParameter> = emptyList(),
        parameters: List<Parameter> = emptyList(),
        exceptions: List<ReferenceType> = emptyList(),
        annotations: List<AnnotationExpr> = emptyList(),
        isAbstractOrNative: Boolean = false,
        addContracts: Boolean = true,
        throwUnsupported: Boolean = true,
    ): MethodDeclaration {
        val declaration = MethodDeclaration()
        declaration.name = SimpleName(name)
        declaration.modifiers.clear()
        modifiers.forEach { declaration.modifiers.add(Modifier(it)) }
        if (type is ClassOrInterfaceDeclaration &&
            type.isInterface &&
            !isAbstractOrNative &&
            !modifiers.contains(Modifier.DefaultKeyword.STATIC) &&
            !modifiers.contains(Modifier.DefaultKeyword.PRIVATE)
        ) {
            declaration.modifiers.add(Modifier(Modifier.DefaultKeyword.DEFAULT))
        }
        annotations.forEach { declaration.annotations.add(it) }
        typeParameters.forEach { declaration.typeParameters.add(it) }
        declaration.setType(returnType)
        parameters.forEach { declaration.parameters.add(it) }
        exceptions.forEach { declaration.thrownExceptions.add(it) }
        declaration.setBody(if (isAbstractOrNative) null else stubBody(throwUnsupported))
        if (addContracts) {
            declaration.addStubContracts()
        }
        type.members.add(declaration)
        return declaration
    }

    /**
     * Creates a parameter with optional annotations and varargs marker.
     */
    fun parameter(
        type: Type,
        name: String,
        annotations: List<AnnotationExpr> = emptyList(),
        varArgs: Boolean = false,
    ): Parameter {
        val parameter = Parameter(type, name)
        annotations.forEach { parameter.annotations.add(it) }
        if (varArgs) {
            parameter.isVarArgs = true
        }
        return parameter
    }
}

private val unsupportedThrowTemplate: Statement by lazy {
    StaticJavaParser.parseStatement("throw new UnsupportedOperationException();")
}

/**
 * Creates a block body for generated stubs. When [throwUnsupported] is true the block contains a
 * `throw new UnsupportedOperationException();` statement, otherwise it is empty.
 */
internal fun stubBody(throwUnsupported: Boolean = true): BlockStmt {
    val block = BlockStmt()
    if (throwUnsupported) {
        block.addStatement(unsupportedThrowTemplate.clone())
    }
    return block
}

/**
 * Maps JVM/Java reflection modifier bits to JavaParser modifiers.
 *
 * For behaviors ([behavior] true) the `0x80` bit denotes varargs, not `transient`, so it is
 * deliberately ignored here.
 */
internal fun getModifier(modifiers: Int, behavior: Boolean = false): List<Modifier.DefaultKeyword> {
    val mods = mutableListOf<Modifier.DefaultKeyword>()
    if (JavaModifier.isPublic(modifiers)) mods.add(Modifier.DefaultKeyword.PUBLIC)
    if (JavaModifier.isProtected(modifiers)) mods.add(Modifier.DefaultKeyword.PROTECTED)
    if (JavaModifier.isPrivate(modifiers)) mods.add(Modifier.DefaultKeyword.PRIVATE)
    if (JavaModifier.isStatic(modifiers)) mods.add(Modifier.DefaultKeyword.STATIC)
    if (JavaModifier.isAbstract(modifiers)) mods.add(Modifier.DefaultKeyword.ABSTRACT)
    if (JavaModifier.isFinal(modifiers)) mods.add(Modifier.DefaultKeyword.FINAL)
    if (JavaModifier.isSynchronized(modifiers)) mods.add(Modifier.DefaultKeyword.SYNCHRONIZED)
    if (JavaModifier.isNative(modifiers)) mods.add(Modifier.DefaultKeyword.NATIVE)
    if (JavaModifier.isStrict(modifiers)) mods.add(Modifier.DefaultKeyword.STRICTFP)
    if (!behavior && JavaModifier.isTransient(modifiers)) mods.add(Modifier.DefaultKeyword.TRANSIENT)
    if (JavaModifier.isVolatile(modifiers)) mods.add(Modifier.DefaultKeyword.VOLATILE)
    return mods
}

internal fun modifierList(modifiers: Int, behavior: Boolean = false): NodeList<Modifier> {
    val result = NodeList<Modifier>()
    getModifier(modifiers, behavior).forEach { result.add(Modifier(it)) }
    return result
}

internal fun isSyntheticModifiers(modifiers: Int): Boolean =
    (modifiers and AccessFlag.SYNTHETIC) != 0

internal fun isBridgeModifiers(modifiers: Int): Boolean =
    (modifiers and AccessFlag.BRIDGE) != 0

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

/**
 * Returns true if [annotation] is a public, user-accessible runtime annotation that is safe to
 * emit into a generated stub (internal JDK annotations such as `jdk.internal.*` are skipped).
 */
internal fun Annotation.isStubAnnotation(): Boolean {
    val type = annotationClass.java
    if (!JavaModifier.isPublic(type.modifiers)) return false
    val name = type.canonicalName ?: type.name
    return !name.startsWith("jdk.internal.") &&
        !name.startsWith("sun.") &&
        !name.startsWith("com.sun.")
}

/**
 * Converts a runtime [Annotation] into a JavaParser annotation expression.
 */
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

/**
 * Converts a Java reflection annotation value into a JavaParser expression, handling nulls, chars,
 * primitive/object arrays, class literals, qualified enum constants and nested annotations.
 */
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

private fun primitiveAstType(name: String): Type = when (name) {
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

private fun rawClassOf(type: java.lang.reflect.Type): Class<*>? = when (type) {
    is Class<*> -> type
    is ParameterizedType -> type.rawType as? Class<*>
    else -> null
}

private fun Class<*>.canonicalOrDottedName(): String = canonicalName ?: name.replace('$', '.')

internal fun Class<*>.classToAstType(imports: MutableSet<String>): Type {
    if (isPrimitive) {
        return primitiveAstType(name)
    }
    if (isArray) {
        return ArrayType(componentType.classToAstType(imports))
    }
    val canonical = canonicalOrDottedName()
    imports.add(canonical)
    return StaticJavaParser.parseType(canonical)
}

/**
 * Converts a Java reflection type (including generic types and wildcards) into a JavaParser type.
 */
internal fun java.lang.reflect.Type.toAstType(imports: MutableSet<String>): Type = when (this) {
    is Class<*> -> classToAstType(imports)

    is ParameterizedType -> {
        val raw = (rawType as Class<*>).classToAstType(imports) as ClassOrInterfaceType
        val arguments = NodeList<Type>()
        actualTypeArguments.forEach { arguments.add(it.toAstType(imports)) }
        raw.setTypeArguments(arguments)
        raw
    }

    is java.lang.reflect.GenericArrayType -> ArrayType(genericComponentType.toAstType(imports))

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

internal fun TypeVariable<*>.toAstTypeParameter(imports: MutableSet<String>): TypeParameter {
    val typeBounds = NodeList<ClassOrInterfaceType>()
    bounds.filterNot { rawClassOf(it) == Any::class.java }.forEach { bound ->
        typeBounds.add(bound.toAstType(imports) as ClassOrInterfaceType)
    }
    return TypeParameter(name, typeBounds)
}

/**
 * Converts a Javassist [CtClass] descriptor into a JavaParser type.
 */
internal fun CtClass.toAstType(imports: MutableSet<String>): Type {
    if (isPrimitive) {
        return primitiveAstType(name)
    }
    if (isArray) {
        return ArrayType(componentType.toAstType(imports))
    }
    val canonical = name.replace('$', '.')
    imports.add(canonical)
    return StaticJavaParser.parseType(canonical)
}

private fun SignatureAttribute.ClassType.canonicalSignatureName(): String {
    val declaring = declaringClass
    val normalized = name.replace('/', '.')
    return if (declaring != null) {
        "${declaring.canonicalSignatureName()}.$normalized"
    } else {
        normalized
    }
}

private fun SignatureAttribute.TypeArgument.toAstType(imports: MutableSet<String>): Type {
    val kind = kind
    val arg = type
    return when {
        kind == '*' || arg == null -> WildcardType()
        kind == '+' -> WildcardType(arg.toAstType(imports) as ReferenceType)
        kind == '-' -> WildcardType().setSuperType(arg.toAstType(imports) as ReferenceType)
        else -> arg.toAstType(imports)
    }
}

/**
 * Converts a Javassist generic signature type (class, type variable, array, wildcard) into a
 * JavaParser type, preserving canonical nested class names and type arguments.
 */
internal fun SignatureAttribute.Type.toAstType(imports: MutableSet<String>): Type = when (this) {
    is SignatureAttribute.BaseType -> primitiveAstType(
        when (descriptor) {
            'Z' -> "boolean"
            'C' -> "char"
            'B' -> "byte"
            'S' -> "short"
            'I' -> "int"
            'J' -> "long"
            'F' -> "float"
            'D' -> "double"
            'V' -> "void"
            else -> throw IllegalArgumentException("Unknown base signature descriptor: $descriptor")
        },
    )

    is SignatureAttribute.ArrayType -> {
        var type: Type = componentType.toAstType(imports)
        repeat(dimension) { type = ArrayType(type) }
        type
    }

    is SignatureAttribute.TypeVariable -> StaticJavaParser.parseType(name)

    is SignatureAttribute.ClassType -> {
        val canonical = canonicalSignatureName()
        imports.add(canonical)
        val ast = StaticJavaParser.parseType(canonical) as ClassOrInterfaceType
        val typeArguments = typeArguments
        if (typeArguments != null && typeArguments.isNotEmpty()) {
            val arguments = NodeList<Type>()
            typeArguments.forEach { arguments.add(it.toAstType(imports)) }
            ast.setTypeArguments(arguments)
        }
        ast
    }

    else -> throw IllegalArgumentException("Unsupported Javassist signature type: $this")
}

/**
 * Converts a Javassist signature type parameter into a JavaParser [TypeParameter].
 */
internal fun SignatureAttribute.TypeParameter.toAstTypeParameter(imports: MutableSet<String>): TypeParameter {
    val typeBounds = NodeList<ClassOrInterfaceType>()
    val classBound = classBound
    if (classBound != null &&
        !(
            classBound is SignatureAttribute.ClassType &&
            classBound.canonicalSignatureName() == "java.lang.Object"
        )
    ) {
        typeBounds.add(classBound.toAstType(imports) as ClassOrInterfaceType)
    }
    interfaceBound.forEach { bound ->
        typeBounds.add(bound.toAstType(imports) as ClassOrInterfaceType)
    }
    return TypeParameter(name, typeBounds)
}
