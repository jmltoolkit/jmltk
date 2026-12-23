/* This file is part of jmltoolkit project - https://github.com/jmltoolkit
 * jmltk is licensed under the Lesser GNU General Public License Version 2 and Apache License
 * SPDX-License-Identifier: LGPL-3.0-or-later Apache-2.0
 */
package io.github.jmltoolkit.jmlstub

import com.github.javaparser.ast.CompilationUnit
import com.github.javaparser.ast.NodeList
import com.github.javaparser.ast.body.ClassOrInterfaceDeclaration
import com.github.javaparser.ast.body.TypeDeclaration
import com.github.javaparser.ast.expr.AnnotationExpr
import com.github.javaparser.ast.type.ClassOrInterfaceType
import com.github.javaparser.ast.type.ReferenceType
import com.github.javaparser.ast.type.Type
import java.lang.reflect.Constructor
import java.lang.reflect.Field
import java.lang.reflect.GenericArrayType
import java.lang.reflect.Method
import java.lang.reflect.Modifier as JavaModifier
import java.lang.reflect.ParameterizedType

/**
 * Generates a Java/JML stub compilation unit for a JRE class using reflection.
 *
 * Supertypes, interfaces, type parameters, field types, method signatures, exceptions,
 * annotations and varargs are reconstructed from reflection's generic type information. Primitive
 * and array types are built as proper JavaParser type nodes, and nested classes use their canonical
 * dotted name (`java.lang.invoke.MethodHandles.Lookup`) instead of the binary `$` name. Concrete
 * methods and constructors receive a throwing body so generated stubs reparse and compile; abstract
 * and native methods keep no body. Public constructors are emitted consistently (non-public
 * constructors are omitted); all non-synthetic fields and methods are included. Deterministic
 * sorting makes output independent of reflection order.
 *
 * Example:
 * ```kotlin
 * val stub = JREClassStubGenerator(java.util.List::class.java).generate()
 * ```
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
        type.modifiers.addAll(modifierList(clazz.modifiers))
        clazz.annotations
            .filter { it.isStubAnnotation() }
            .sortedBy { it.annotationClass.java.name }
            .forEach { annotation -> type.addAnnotation(annotation.toJavaParser(imports)) }

        if (type is ClassOrInterfaceDeclaration) {
            clazz.typeParameters.forEach { type.addTypeParameter(it.toAstTypeParameter(imports)) }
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
            .filter { JavaModifier.isPublic(it.modifiers) }
            .filterNot { it.isSynthetic }
            .sortedWith(constructorComparator)
            .forEach { constructor -> addConstructor(type, constructor, imports) }

        clazz.declaredMethods
            .filterNot { it.isSynthetic || it.isBridge || isClinitOrInit(it.name) }
            .sortedWith(methodComparator)
            .forEach { method -> addMethod(type, method, imports) }

        imports.forEach { cu.addImport(it) }
        return cu
    }

    private fun addField(type: TypeDeclaration<*>, field: Field, imports: MutableSet<String>) {
        val annotations = NodeList<AnnotationExpr>()
        field.annotations
            .filter { it.isStubAnnotation() }
            .sortedBy { it.annotationClass.java.name }
            .forEach { annotations.add(it.toJavaParser(imports)) }
        StubAstFactory.addField(
            type,
            field.name,
            field.genericType.toAstType(imports),
            getModifier(field.modifiers),
            annotations,
        )
    }

    private fun addConstructor(
        type: TypeDeclaration<*>,
        constructor: Constructor<*>,
        imports: MutableSet<String>,
    ) {
        val annotations = NodeList<AnnotationExpr>()
        constructor.annotations
            .filter { it.isStubAnnotation() }
            .sortedBy { it.annotationClass.java.name }
            .forEach { annotations.add(it.toJavaParser(imports)) }
        StubAstFactory.addConstructor(
            type,
            getModifier(constructor.modifiers, behavior = true),
            constructor.typeParameters.map { it.toAstTypeParameter(imports) },
            buildParameters(
                constructor.genericParameterTypes,
                constructor.parameters,
                constructor.isVarArgs,
                imports,
            ),
            constructor.genericExceptionTypes.map { it.toAstType(imports) as ReferenceType },
            annotations,
        )
    }

    private fun addMethod(type: TypeDeclaration<*>, method: Method, imports: MutableSet<String>) {
        val annotations = NodeList<AnnotationExpr>()
        method.annotations
            .filter { it.isStubAnnotation() }
            .sortedBy { it.annotationClass.java.name }
            .forEach { annotations.add(it.toJavaParser(imports)) }
        val returnType = method.genericReturnType.toAstType(imports)
        method.annotatedReturnType.annotations
            .filter { it.isStubAnnotation() }
            .sortedBy { it.annotationClass.java.name }
            .forEach { returnType.annotations.add(it.toJavaParser(imports)) }
        val isAbstractOrNative =
            JavaModifier.isAbstract(method.modifiers) || JavaModifier.isNative(method.modifiers)
        StubAstFactory.addMethod(
            type,
            method.name,
            returnType,
            getModifier(method.modifiers, behavior = true),
            method.typeParameters.map { it.toAstTypeParameter(imports) },
            buildParameters(
                method.genericParameterTypes,
                method.parameters,
                method.isVarArgs,
                imports,
            ),
            method.genericExceptionTypes.map { it.toAstType(imports) as ReferenceType },
            annotations,
            isAbstractOrNative,
            addContracts = true,
        )
    }

    private fun buildParameters(
        genericTypes: Array<java.lang.reflect.Type>,
        parameters: Array<java.lang.reflect.Parameter>,
        varArgs: Boolean,
        imports: MutableSet<String>,
    ): List<com.github.javaparser.ast.body.Parameter> {
        val result = mutableListOf<com.github.javaparser.ast.body.Parameter>()
        parameters.forEachIndexed { index, parameter ->
            var type = genericTypes[index]
            val isVarArgs = varArgs && index == parameters.lastIndex
            if (isVarArgs) {
                type = stripOneArray(type)
            }
            val annotations = NodeList<AnnotationExpr>()
            parameter.annotations
                .filter { it.isStubAnnotation() }
                .sortedBy { it.annotationClass.java.name }
                .forEach { annotations.add(it.toJavaParser(imports)) }
            result.add(
                StubAstFactory.parameter(
                    type.toAstType(imports),
                    parameter.name,
                    annotations,
                    isVarArgs,
                ),
            )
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
