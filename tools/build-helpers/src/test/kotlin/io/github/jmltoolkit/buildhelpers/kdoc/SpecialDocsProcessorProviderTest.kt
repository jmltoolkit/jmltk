/* This file is part of jmltoolkit project - https://github.com/jmltoolkit
 * jmltk is licensed under the Lesser GNU General Public License Version 2 and Apache License
 * SPDX-License-Identifier: LGPL-3.0-or-later Apache-2.0
 */
package io.github.jmltoolkit.buildhelpers.kdoc

import com.google.devtools.ksp.processing.CodeGenerator
import com.google.devtools.ksp.processing.Dependencies
import com.google.devtools.ksp.processing.KSPLogger
import com.google.devtools.ksp.processing.SymbolProcessorEnvironment
import com.google.devtools.ksp.symbol.KSClassDeclaration
import com.google.devtools.ksp.symbol.KSFile
import com.google.devtools.ksp.symbol.KSNode
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Test
import java.io.OutputStream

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
