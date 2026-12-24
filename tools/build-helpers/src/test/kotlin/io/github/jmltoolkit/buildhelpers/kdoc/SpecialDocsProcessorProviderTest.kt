/* This file is part of jmltoolkit project - https://github.com/jmltoolkit
 * jmltk is licensed under the Lesser GNU General Public License Version 2 and Apache License
 * SPDX-License-Identifier: LGPL-3.0-or-later Apache-2.0
 */
package io.github.jmltoolkit.buildhelpers.kdoc

import com.google.devtools.ksp.processing.CodeGenerator
import com.google.devtools.ksp.processing.Dependencies
import com.google.devtools.ksp.processing.KSPLogger
import com.google.devtools.ksp.processing.Resolver
import com.google.devtools.ksp.processing.SymbolProcessorEnvironment
import com.google.devtools.ksp.processing.SymbolProcessorProvider
import com.google.devtools.ksp.symbol.ClassKind
import com.google.devtools.ksp.symbol.KSAnnotated
import com.google.devtools.ksp.symbol.KSAnnotation
import com.google.devtools.ksp.symbol.KSClassDeclaration
import com.google.devtools.ksp.symbol.KSDeclaration
import com.google.devtools.ksp.symbol.KSFile
import com.google.devtools.ksp.symbol.KSName
import com.google.devtools.ksp.symbol.KSNode
import com.google.devtools.ksp.symbol.KSType
import com.google.devtools.ksp.symbol.KSTypeReference
import com.google.devtools.ksp.symbol.Modifier
import com.google.devtools.ksp.symbol.Nullability
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.io.OutputStream
import java.lang.reflect.Proxy
import java.util.ServiceLoader

private const val TARGET = "io.example.Rule"

class SpecialDocsProcessorProviderTest {
    @Test
    fun `missing specialInterface option fails fast`() {
        val environment = environment(options = emptyMap())

        val exception = assertThrows(IllegalStateException::class.java) {
            SpecialDocsProcessorProvider().create(environment)
        }

        assertEquals("KSP option 'specialInterface' is required", exception.message)
    }

    @Test
    fun `output option does not replace missing specialInterface option`() {
        val environment = environment(options = mapOf("output" to "build/resources/META-INF/docs"))

        val exception = assertThrows(IllegalStateException::class.java) {
            SpecialDocsProcessorProvider().create(environment)
        }

        assertEquals("KSP option 'specialInterface' is required", exception.message)
    }

    @Test
    fun `valid specialInterface option creates processor`() {
        val processor = SpecialDocsProcessorProvider().create(
            environment(options = mapOf("specialInterface" to TARGET)),
        )

        assertNotNull(processor)
    }

    @Test
    fun `top-level and nested concrete rule docs are generated`() {
        val target = ksClass(TARGET, classKind = ClassKind.INTERFACE)
        val declarations = mutableListOf<KSDeclaration>()
        val file = ksFile("/src/Rules.kt") { declarations }
        val topLevel = ksClass(
            "io.example.TopLevelRule",
            docString = "Top level doc",
            superTypes = listOf(target),
            containingFile = file,
        )
        val nested = ksClass(
            "io.example.Holder.NestedRule",
            docString = "Nested doc",
            superTypes = listOf(target),
            containingFile = file,
        )
        val holder = ksClass(
            "io.example.Holder",
            classKind = ClassKind.OBJECT,
            declarations = listOf(nested),
            containingFile = file,
        )
        declarations += listOf(topLevel, holder)
        val codeGenerator = RecordingCodeGenerator()
        val processor = SpecialDocsProcessorProvider().create(
            environment(mapOf("specialInterface" to TARGET), codeGenerator),
        )

        processor.process(resolver(listOf(file)))

        assertEquals(
            listOf(
                "META-INF/docs/io.example.TopLevelRule.md" to "Top level doc",
                "META-INF/docs/io.example.Holder.NestedRule.md" to "Nested doc",
            ),
            codeGenerator.files.map { it.path to it.content },
        )
        assertTrue(codeGenerator.files.all { it.dependencies.aggregating.not() })
        assertTrue(codeGenerator.files.all { it.dependencies.originatingFiles == listOf(file) })
    }

    @Test
    fun `declaration without containing file is skipped`() {
        val target = ksClass(TARGET, classKind = ClassKind.INTERFACE)
        val orphan = ksClass(
            "io.example.OrphanRule",
            docString = "Orphan doc",
            superTypes = listOf(target),
            containingFile = null,
        )
        val file = ksFile("/src/Orphan.kt") { listOf(orphan) }
        val codeGenerator = RecordingCodeGenerator()
        val processor = SpecialDocsProcessorProvider().create(
            environment(mapOf("specialInterface" to TARGET), codeGenerator),
        )

        processor.process(resolver(listOf(file)))

        assertTrue(codeGenerator.files.isEmpty())
    }

    @Test
    fun `processing the same file in a later round emits docs once`() {
        val target = ksClass(TARGET, classKind = ClassKind.INTERFACE)
        val declarations = mutableListOf<KSDeclaration>()
        val file = ksFile("/src/Rules.kt") { declarations }
        declarations += ksClass(
            "io.example.TopLevelRule",
            docString = "Top level doc",
            superTypes = listOf(target),
            containingFile = file,
        )
        val codeGenerator = RecordingCodeGenerator()
        val processor = SpecialDocsProcessorProvider().create(
            environment(mapOf("specialInterface" to TARGET), codeGenerator),
        )
        val resolver = resolver(listOf(file))

        processor.process(resolver)
        processor.process(resolver)

        assertEquals(
            listOf("META-INF/docs/io.example.TopLevelRule.md" to "Top level doc"),
            codeGenerator.files.map { it.path to it.content },
        )
    }

    @Test
    fun `duplicate qualified names emit one doc and warn`() {
        val target = ksClass(TARGET, classKind = ClassKind.INTERFACE)
        val declarations = mutableListOf<KSDeclaration>()
        val file = ksFile("/src/Rules.kt") { declarations }
        declarations += ksClass(
            "io.example.DuplicateRule",
            docString = "First doc",
            superTypes = listOf(target),
            containingFile = file,
        )
        declarations += ksClass(
            "io.example.DuplicateRule",
            docString = "Second doc",
            superTypes = listOf(target),
            containingFile = file,
        )
        val codeGenerator = RecordingCodeGenerator()
        val logger = RecordingLogger()
        val processor = SpecialDocsProcessorProvider().create(
            environment(mapOf("specialInterface" to TARGET), codeGenerator, logger),
        )

        processor.process(resolver(listOf(file)))

        assertEquals(
            listOf("META-INF/docs/io.example.DuplicateRule.md" to "First doc"),
            codeGenerator.files.map { it.path to it.content },
        )
        assertEquals(1, logger.warnings.size)
        assertTrue(logger.warnings.single().contains("io.example.DuplicateRule"))
    }

    @Test
    fun `runtime classpath does not include jmlparser-core`() {
        assertThrows(ClassNotFoundException::class.java) {
            Class.forName("com.github.javaparser.JavaParser")
        }
    }

    @Test
    fun `service descriptor is packaged and loads provider`() {
        val resource = SpecialDocsProcessorProvider::class.java.classLoader.getResourceAsStream(
            "META-INF/services/com.google.devtools.ksp.processing.SymbolProcessorProvider",
        )
        assertNotNull(resource, "service descriptor must be on the runtime classpath")
        val content = resource.use { it.reader().readText() }
        assertTrue(content.lineSequence().any { it.trim() == SpecialDocsProcessorProvider::class.java.name })
        val providers = ServiceLoader.load(SymbolProcessorProvider::class.java)
            .filterIsInstance<SpecialDocsProcessorProvider>()
            .toList()
        assertEquals(1, providers.size)
    }

    @Test
    fun `only concrete classes implementing target are documented`() {
        val target = ksClass(TARGET, docString = "Target doc", classKind = ClassKind.INTERFACE)
        val declarations = mutableListOf<KSDeclaration>()
        val file = ksFile("/src/Rules.kt") { declarations }
        val helper = ksClass(
            "io.example.HelperRule",
            docString = "Helper doc",
            modifiers = setOf(Modifier.ABSTRACT),
            superTypes = listOf(target),
            containingFile = file,
        )
        val objectRule = ksClass(
            "io.example.ObjectRule",
            docString = "Object doc",
            classKind = ClassKind.OBJECT,
            superTypes = listOf(target),
            containingFile = file,
        )
        val concrete = ksClass(
            "io.example.ConcreteRule",
            docString = "Concrete doc",
            superTypes = listOf(target),
            containingFile = file,
        )
        declarations += listOf(target, helper, objectRule, concrete)
        val codeGenerator = RecordingCodeGenerator()
        val processor = SpecialDocsProcessorProvider().create(
            environment(mapOf("specialInterface" to TARGET), codeGenerator),
        )

        processor.process(resolver(listOf(file)))

        assertEquals(
            listOf("META-INF/docs/io.example.ConcreteRule.md" to "Concrete doc"),
            codeGenerator.files.map { it.path to it.content },
        )
    }
}

private class RecordingCodeGenerator : CodeGenerator {
    data class GeneratedFile(
        val path: String,
        val content: String,
        val dependencies: Dependencies,
    )

    val files = mutableListOf<GeneratedFile>()

    override fun createNewFile(
        dependencies: Dependencies,
        packageName: String,
        fileName: String,
        extensionName: String,
    ): OutputStream = create("$packageName$fileName.$extensionName", dependencies)

    override fun createNewFileByPath(
        dependencies: Dependencies,
        path: String,
        extensionName: String,
    ): OutputStream {
        val fullPath = if (extensionName.isEmpty()) path else "$path.$extensionName"
        return create(fullPath, dependencies)
    }

    private fun create(path: String, dependencies: Dependencies): OutputStream {
        val content = StringBuilder()
        files += GeneratedFile(path, "", dependencies)
        val index = files.lastIndex
        return object : OutputStream() {
            override fun write(b: Int) {
                content.append(b.toChar())
                files[index] = files[index].copy(content = content.toString())
            }
        }
    }

    override fun associate(
        sources: List<KSFile>,
        packageName: String,
        fileName: String,
        extensionName: String,
    ) = Unit

    override fun associateByPath(sources: List<KSFile>, path: String, extensionName: String) = Unit

    override fun associateWithClasses(
        classes: List<KSClassDeclaration>,
        packageName: String,
        fileName: String,
        extensionName: String,
    ) = Unit

    override val generatedFile: Collection<java.io.File> = emptyList()
}

private class RecordingLogger : KSPLogger {
    val infos = mutableListOf<String>()
    val warnings = mutableListOf<String>()
    val errors = mutableListOf<String>()
    val exceptions = mutableListOf<Throwable>()

    override fun logging(message: String, symbol: KSNode?) {
        infos += message
    }

    override fun info(message: String, symbol: KSNode?) {
        infos += message
    }

    override fun warn(message: String, symbol: KSNode?) {
        warnings += message
    }

    override fun error(message: String, symbol: KSNode?) {
        errors += message
    }

    override fun exception(e: Throwable) {
        exceptions += e
    }
}

private fun environment(
    options: Map<String, String>,
    codeGenerator: CodeGenerator = RecordingCodeGenerator(),
    logger: KSPLogger = RecordingLogger(),
): SymbolProcessorEnvironment =
    SymbolProcessorEnvironment(options, KotlinVersion.CURRENT, codeGenerator, logger)

private fun resolver(files: List<KSFile>): Resolver = fakeProxy { name, _ ->
    when (name) {
        "getAllFiles" -> files.asSequence()
        "getNewFiles" -> files.asSequence()
        "getSymbolsWithAnnotation" -> emptySequence<KSAnnotated>()
        else -> unsupported(name)
    }
}

private fun ksName(value: String): KSName = fakeProxy { name, _ ->
    when (name) {
        "asString" -> value
        "getQualifier" -> value.substringBeforeLast('.', "")
        "getShortName" -> value.substringAfterLast('.')
        else -> unsupported(name)
    }
}

private fun ksClass(
    qualifiedName: String?,
    docString: String? = null,
    classKind: ClassKind = ClassKind.CLASS,
    modifiers: Set<Modifier> = emptySet(),
    superTypes: List<KSClassDeclaration> = emptyList(),
    declarations: List<KSDeclaration> = emptyList(),
    containingFile: KSFile? = null,
): KSClassDeclaration = fakeProxy { name, _ ->
    when (name) {
        "getSimpleName" -> ksName(qualifiedName?.substringAfterLast('.') ?: "")
        "getQualifiedName" -> qualifiedName?.let(::ksName)
        "getPackageName" -> ksName(qualifiedName?.substringBeforeLast('.', "") ?: "")
        "getContainingFile" -> containingFile
        "getDocString" -> docString
        "getClassKind" -> classKind
        "getModifiers" -> modifiers
        "getSuperTypes" -> superTypes.map(::ksTypeRef).asSequence()
        "getDeclarations" -> declarations.asSequence()
        "getAnnotations" -> emptySequence<KSAnnotation>()
        "findActuals", "findExpects" -> emptySequence<KSDeclaration>()
        "isActual", "isExpect" -> false
        "getParent" -> null
        "getParentDeclaration" -> null
        else -> unsupported(name)
    }
}

private fun ksFile(
    path: String,
    declarations: () -> List<KSDeclaration>,
): KSFile = fakeProxy { name, _ ->
    when (name) {
        "getDeclarations" -> declarations().asSequence()
        "getPackageName" -> ksName("io.example")
        "getFileName" -> path.substringAfterLast('/')
        "getFilePath" -> path
        "getAnnotations" -> emptySequence<KSAnnotation>()
        "getParent" -> null
        else -> unsupported(name)
    }
}

private fun ksTypeRef(declaration: KSClassDeclaration): KSTypeReference {
    val type = fakeProxy<KSType> { name, _ ->
        when (name) {
            "getDeclaration" -> declaration

            "getNullability" -> Nullability.NOT_NULL

            "getAnnotations" -> emptySequence<KSAnnotation>()

            "getArguments" -> emptyList<Any>()

            "isAssignableFrom", "isMutabilityFlexible", "isCovarianceFlexible",
            "isMarkedNullable", "isError", "isFunctionType", "isSuspendFunctionType" -> false

            else -> unsupported(name)
        }
    }
    return fakeProxy { name, _ ->
        when (name) {
            "resolve" -> type
            "getAnnotations" -> emptySequence<KSAnnotation>()
            "getModifiers" -> emptySet<Modifier>()
            "getElement" -> null
            "getParent" -> null
            else -> unsupported(name)
        }
    }
}

private inline fun <reified T> fakeProxy(noinline handler: (String, Array<out Any?>?) -> Any?): T =
    @Suppress("UNCHECKED_CAST")
    Proxy.newProxyInstance(T::class.java.classLoader, arrayOf(T::class.java)) { proxy, method, args ->
        when (method.name) {
            "toString" -> "Fake${T::class.simpleName}"
            "hashCode" -> System.identityHashCode(proxy)
            "equals" -> proxy === args?.firstOrNull()
            else -> handler(method.name, args)
        }
    } as T

private fun unsupported(method: String): Nothing =
    throw UnsupportedOperationException("Unsupported KSP call: $method")
