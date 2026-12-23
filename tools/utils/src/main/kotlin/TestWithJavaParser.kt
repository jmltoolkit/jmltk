/* This file is part of jmltoolkit project - https://github.com/jmltoolkit
 * jmltk is licensed under the Lesser GNU General Public License Version 2 and Apache License
 * SPDX-License-Identifier: LGPL-3.0-or-later Apache-2.0
 */
package io.github.jmltoolkit.utils

import com.github.javaparser.JavaParser
import com.github.javaparser.ParserConfiguration
import com.github.javaparser.symbolsolver.JavaSymbolSolver
import com.github.javaparser.symbolsolver.resolution.typesolvers.ClassLoaderTypeSolver

/**
 * Base class for tests that parse Java/JML with a configured symbol solver.
 *
 * By default the classpath-root resource `Test.java` is parsed and checked; subclasses in another package still find
 * the root resource. Pass an explicit resource path to `TestWithJavaParser("path/Test.java")`, or `null` to skip
 * fixture parsing. A missing or unparsable expected resource fails loudly with an [IllegalStateException].
 *
 * Example:
 * ```kotlin
 * class MyParserTest : TestWithJavaParser() {
 *     @Test fun parses() {
 *         val result = parser.parse("class A {}")
 *         assert(result.isSuccessful)
 *     }
 * }
 * ```
 *
 * @author Alexander Weigl
 * @version 1 (14.10.22)
 */
open class TestWithJavaParser @JvmOverloads constructor(testResource: String? = DEFAULT_TEST_RESOURCE) {
    protected val parser: JavaParser

    init {
        val config = ParserConfiguration()
        config.setProcessJml(true)
        config.setSymbolResolver(JavaSymbolSolver(ClassLoaderTypeSolver(ClassLoader.getSystemClassLoader())))
        parser = JavaParser(config)

        if (testResource != null) {
            val resourcePath = testResource.removePrefix("/")
            val stream = javaClass.classLoader.getResourceAsStream(resourcePath)
                ?: javaClass.getResourceAsStream("/$resourcePath")
            if (stream == null) {
                throw IllegalStateException("Test resource '$testResource' was not found on the classpath")
            }
            stream.use { input ->
                val result = parser.parse(input)
                if (!result.isSuccessful) {
                    throw IllegalStateException(
                        "Failed to parse test resource '$testResource': " +
                            result.problems.joinToString(separator = "; ") { it.toString() }
                    )
                }
            }
        }
    }

    companion object {
        const val DEFAULT_TEST_RESOURCE: String = "Test.java"
    }
}
