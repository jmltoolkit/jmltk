/* This file is part of jmltoolkit project - https://github.com/jmltoolkit
 * jmltk is licensed under the Lesser GNU General Public License Version 2 and Apache License
 * SPDX-License-Identifier: LGPL-3.0-or-later Apache-2.0
 */
package io.github.jmltoolkit.lsp

import com.github.javaparser.JavaParser
import com.github.javaparser.ParserConfiguration
import com.github.javaparser.ast.CompilationUnit
import com.github.javaparser.symbolsolver.JavaSymbolSolver
import com.github.javaparser.symbolsolver.resolution.typesolvers.ClassLoaderTypeSolver
import com.github.javaparser.symbolsolver.resolution.typesolvers.CombinedTypeSolver
import java.io.File

/**
 * Resolves the LSP test workspace explicitly: from the Gradle-provided `jmltk.lsp.workspace`
 * system property when present, otherwise relative to this module's class output, with a
 * final fallback to `workspace` under the current directory. This keeps tests independent of
 * the process working directory.
 */
internal fun lspWorkspace(): File {
    val configured = System.getProperty("jmltk.lsp.workspace")
    if (!configured.isNullOrBlank()) {
        return File(configured).absoluteFile.normalize()
    }
    val direct = File("workspace")
    if (direct.isDirectory) return direct.absoluteFile.normalize()
    val codeSource = TestUtilities::class.java.protectionDomain?.codeSource?.location
        ?.let { runCatching { File(it.toURI()) }.getOrNull() }
    var current: File? = codeSource?.parentFile
    while (current != null) {
        for (candidate in listOf(File(current, "workspace"), File(current, "tools/lsp/workspace"))) {
            if (candidate.isDirectory) return candidate.absoluteFile.normalize()
        }
        current = current.parentFile
    }
    return direct.absoluteFile.normalize()
}

/**
 * Helpers to parse Java/JML sources in the same way the language server parses
 * documents (JML processing enabled, optional symbol solver attached).
 */
object JmlTestSupport {
    fun javaParser(withSymbolSolver: Boolean = true): JavaParser {
        val config = ParserConfiguration()
        config.isProcessJml = true
        config.languageLevel = ParserConfiguration.LanguageLevel.JAVA_25
        if (withSymbolSolver) {
            config.setSymbolResolver(
                JavaSymbolSolver(
                    CombinedTypeSolver(
                        ClassLoaderTypeSolver(ClassLoader.getSystemClassLoader())
                    )
                )
            )
        }
        return JavaParser(config)
    }

    fun parse(code: String, withSymbolSolver: Boolean = true): CompilationUnit {
        val result = javaParser(withSymbolSolver).parse(code)
        check(result.isSuccessful) {
            "Parsing failed:\n" + result.problems.joinToString("\n") { it.verboseMessage }
        }
        return result.result.get()
    }
}
