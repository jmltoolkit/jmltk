/* This file is part of jmltoolkit project - https://github.com/jmltoolkit
 * jmltk is licensed under the Lesser GNU General Public License Version 2 and Apache License
 * SPDX-License-Identifier: LGPL-3.0-or-later Apache-2.0
 */
package io.github.jmltoolkit.jmlstub

import com.github.javaparser.ast.CompilationUnit
import com.github.javaparser.ast.NodeList
import com.github.javaparser.ast.body.ClassOrInterfaceDeclaration
import com.github.javaparser.ast.body.Parameter
import com.github.javaparser.ast.body.TypeDeclaration
import com.github.javaparser.ast.expr.AnnotationExpr
import com.github.javaparser.ast.type.ArrayType
import com.github.javaparser.ast.type.ClassOrInterfaceType
import com.github.javaparser.ast.type.ReferenceType
import com.github.javaparser.ast.type.Type
import com.github.javaparser.ast.type.TypeParameter
import javassist.ClassPool
import javassist.CtBehavior
import javassist.CtClass
import javassist.CtConstructor
import javassist.CtField
import javassist.CtMethod
import javassist.bytecode.MethodParametersAttribute
import javassist.bytecode.SignatureAttribute
import java.nio.file.Files
import java.nio.file.Path
import kotlin.io.path.extension
import kotlin.io.path.inputStream
import java.lang.reflect.Modifier as JavaModifier

/**
 * Generates a Java/JML stub compilation unit from a compiled `.class` file.
 *
 * Each call creates an isolated Javassist [ClassPool] and detaches the created [CtClass] afterwards,
 * so generating the same class repeatedly in one JVM does not cause duplicate-definition errors.
 * Generic class/method signatures, type variables, arrays, varargs, exceptions and annotations are
 * reconstructed through the shared [StubAstFactory]. All declared non-synthetic fields and methods
 * are emitted (regardless of visibility), public constructors are emitted consistently,
 * bridge/synthetic members and class initializers are skipped, and members are sorted
 * deterministically. Concrete methods and constructors get a throwing body; abstract and native
 * methods have no body. Stub JML contracts are attached to methods.
 *
 * Example:
 * ```kotlin
 * val stub = ClassStubGenerator(Path("build/classes/java/main/Foo.class")).generate()
 * ```
 *
 * @param path path to the `.class` file
 */
class ClassStubGenerator(private val path: Path) {
    /**
     * Generates the stub compilation unit for the class file at [path].
     *
     * @throws IllegalArgumentException if [path] does not exist or is not a `.class` file
     */
    fun generate(): CompilationUnit {
        require(Files.exists(path)) { "Class file does not exist: $path" }
        require(path.extension == "class") { "Path must point to a .class file: $path" }

        val pool = ClassPool(true)
        val ctClass = path.inputStream().use { pool.makeClass(it) }
        return try {
            pool.appendClassPath(classRoot(path, ctClass.packageName).toString())
            pool.appendClassPath(path.toAbsolutePath().parent.toString())
            buildSourceFromCtClass(ctClass)
        } finally {
            ctClass.detach()
        }
    }

    private fun classRoot(path: Path, packageName: String?): Path {
        val parent = path.toAbsolutePath().parent ?: return path.toAbsolutePath()
        if (packageName.isNullOrBlank()) return parent
        var root: Path? = parent
        repeat(packageName.split('.').size) {
            root = root?.parent
        }
        return root ?: parent
    }

    private fun buildSourceFromCtClass(ctClass: CtClass): CompilationUnit {
        val imports = sortedSetOf<String>()
        val cu = CompilationUnit()

        val packageName = ctClass.packageName
        if (!packageName.isNullOrBlank()) {
            cu.setPackageDeclaration(packageName)
        }

        val type: TypeDeclaration<*> = when {
            ctClass.isInterface -> cu.addInterface(ctClass.simpleName)
            ctClass.isAnnotation -> cu.addAnnotationDeclaration(ctClass.simpleName)
            ctClass.isEnum -> cu.addEnum(ctClass.simpleName)
            else -> cu.addClass(ctClass.simpleName)
        }
        type.modifiers.clear()
        type.modifiers.addAll(modifierList(ctClass.modifiers))
        annotationList(ctClass.getAvailableAnnotations(), imports).forEach { type.addAnnotation(it) }

        val classSignature = ctClass.genericSignature?.let { SignatureAttribute.toClassSignature(it) }
        if (type is ClassOrInterfaceDeclaration) {
            classSignature?.parameters?.forEach {
                type.addTypeParameter(it.toAstTypeParameter(imports))
            }
            if (!type.isInterface) {
                val superClassAst: Type? = classSignature?.superClass?.toAstType(imports)
                    ?: ctClass.superclass?.takeIf { it.name != "java.lang.Object" }?.toAstType(imports)
                if (superClassAst != null && superClassAst.toString() != "java.lang.Object") {
                    type.extendedTypes().add(superClassAst as ClassOrInterfaceType)
                }
                val interfaces: List<Type> = if (classSignature != null) {
                    classSignature.interfaces.map { it.toAstType(imports) }
                } else {
                    ctClass.interfaces.map { it.toAstType(imports) }
                }
                interfaces.forEach { type.implementedTypes().add(it as ClassOrInterfaceType) }
            } else {
                val interfaces: List<Type> = if (classSignature != null) {
                    classSignature.interfaces.map { it.toAstType(imports) }
                } else {
                    ctClass.interfaces.map { it.toAstType(imports) }
                }
                interfaces.forEach { type.extendedTypes().add(it as ClassOrInterfaceType) }
            }
        }

        ctClass.declaredFields
            .filterNot { isSyntheticModifiers(it.modifiers) }
            .sortedBy { it.name }
            .forEach { field -> addField(type, field, imports) }

        ctClass.declaredConstructors
            .filter { it.isConstructor && JavaModifier.isPublic(it.modifiers) }
            .filterNot { isSyntheticModifiers(it.modifiers) }
            .sortedBy { it.signature }
            .forEach { constructor -> addConstructor(type, constructor, imports) }

        ctClass.declaredMethods
            .filterNot { isSyntheticModifiers(it.modifiers) || isBridgeModifiers(it.modifiers) }
            .filterNot { it.name == "<clinit>" || it.name == "<init>" }
            .sortedWith(compareBy<CtMethod> { it.name }.thenBy { it.signature })
            .forEach { method -> addMethod(type, method, imports) }

        imports.forEach { cu.addImport(it) }
        return cu
    }

    private fun addField(type: TypeDeclaration<*>, field: CtField, imports: MutableSet<String>) {
        val fieldType = field.genericSignature
            ?.let { SignatureAttribute.toFieldSignature(it).toAstType(imports) }
            ?: field.type.toAstType(imports)
        StubAstFactory.addField(
            type,
            field.name,
            fieldType,
            getModifier(field.modifiers),
            annotationList(field.getAvailableAnnotations(), imports),
        )
    }

    private fun addConstructor(
        type: TypeDeclaration<*>,
        constructor: CtConstructor,
        imports: MutableSet<String>,
    ) {
        val signature = constructor.genericSignature?.let { SignatureAttribute.toMethodSignature(it) }
        val typeParameters = signature?.typeParameters?.map { it.toAstTypeParameter(imports) }
            ?: emptyList()
        val parameterTypes = parameterTypes(constructor, signature, imports)
        StubAstFactory.addConstructor(
            type,
            getModifier(constructor.modifiers, behavior = true),
            typeParameters,
            buildParameters(constructor, parameterTypes, imports),
            exceptionTypes(constructor, signature, imports),
            annotationList(constructor.getAvailableAnnotations(), imports),
        )
    }

    private fun addMethod(type: TypeDeclaration<*>, method: CtMethod, imports: MutableSet<String>) {
        val signature = method.genericSignature?.let { SignatureAttribute.toMethodSignature(it) }
        val typeParameters = signature?.typeParameters?.map { it.toAstTypeParameter(imports) }
            ?: emptyList()
        val returnType = signature?.returnType?.toAstType(imports)
            ?: method.returnType.toAstType(imports)
        val parameterTypes = parameterTypes(method, signature, imports)
        val isAbstractOrNative =
            JavaModifier.isAbstract(method.modifiers) || JavaModifier.isNative(method.modifiers)
        StubAstFactory.addMethod(
            type,
            method.name,
            returnType,
            getModifier(method.modifiers, behavior = true),
            typeParameters,
            buildParameters(method, parameterTypes, imports),
            exceptionTypes(method, signature, imports),
            annotationList(method.getAvailableAnnotations(), imports),
            isAbstractOrNative,
            addContracts = true,
        )
    }

    private fun parameterTypes(
        behavior: CtBehavior,
        signature: SignatureAttribute.MethodSignature?,
        imports: MutableSet<String>,
    ): List<Type> = signature
        ?.parameterTypes
        ?.map { it.toAstType(imports) }
        ?: behavior.parameterTypes.map { it.toAstType(imports) }

    private fun exceptionTypes(
        behavior: CtBehavior,
        signature: SignatureAttribute.MethodSignature?,
        imports: MutableSet<String>,
    ): List<ReferenceType> {
        val signatureExceptions = signature?.exceptionTypes
            ?.map { it.toAstType(imports) as ReferenceType }
            .orEmpty()
        if (signatureExceptions.isNotEmpty()) return signatureExceptions
        return behavior.exceptionTypes.map { it.toAstType(imports) as ReferenceType }
    }

    private fun buildParameters(
        behavior: CtBehavior,
        parameterTypes: List<Type>,
        imports: MutableSet<String>,
    ): List<Parameter> {
        val varArgs = javassist.Modifier.isVarArgs(behavior.modifiers)
        val info = behavior.getMethodInfo()
        val attribute = info.getAttribute(MethodParametersAttribute.tag) as? MethodParametersAttribute
        val parameterAnnotations = behavior.getAvailableParameterAnnotations()
        return parameterTypes.mapIndexed { index, type ->
            val isVarArgs = varArgs && index == parameterTypes.lastIndex
            val effectiveType = if (isVarArgs) stripOneArrayType(type) else type
            val annotations = if (index < parameterAnnotations.size) {
                annotationList(parameterAnnotations[index], imports)
            } else {
                NodeList()
            }
            val name = attribute?.parameterName(index)?.takeIf { it.isNotEmpty() } ?: "arg$index"
            StubAstFactory.parameter(effectiveType, name, annotations, isVarArgs)
        }
    }

    private fun stripOneArrayType(type: Type): Type = when (type) {
        is ArrayType -> type.componentType
        else -> throw IllegalArgumentException("Varargs parameter type is not an array type: $type")
    }

    private fun annotationList(annotations: Array<*>?, imports: MutableSet<String>): NodeList<AnnotationExpr> {
        val result = NodeList<AnnotationExpr>()
        annotations
            ?.filterIsInstance<Annotation>()
            ?.filter { it.isStubAnnotation() }
            ?.sortedBy { it.annotationClass.java.name }
            ?.forEach { result.add(it.toJavaParser(imports)) }
        return result
    }
}
