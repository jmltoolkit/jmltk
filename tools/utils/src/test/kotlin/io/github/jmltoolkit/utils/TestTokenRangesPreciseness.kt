/* This file is part of jmltoolkit project - https://github.com/jmltoolkit
 * jmltk is licensed under the Lesser GNU General Public License Version 2 and Apache License
 * SPDX-License-Identifier: LGPL-3.0-or-later Apache-2.0
 */
package io.github.jmltoolkit.utils

import com.github.javaparser.GeneratedJavaParserConstants
import com.github.javaparser.TokenRange
import com.github.javaparser.ast.CompilationUnit
import com.github.javaparser.ast.Node
import com.github.javaparser.ast.jml.NodeWithJmlTags
import com.github.javaparser.jml.JmlUtility
import com.google.common.collect.Streams
import com.google.common.truth.Truth
import org.junit.jupiter.api.Assertions
import org.junit.jupiter.api.DynamicTest
import org.junit.jupiter.api.TestFactory
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.Paths
import java.util.stream.Stream

/**
 * @author Alexander Weigl
 * @version 1 (18.10.22)
 */
internal class TestTokenRangesPreciseness : TestWithJavaParser(null) {
    @TestFactory
    @Throws(Throwable::class)
    fun ihm(): Stream<DynamicTest> {
        val content = Files.readString(
            repositoryRoot().resolve("tools/examples/ihm/VerifiedIdentityHashMap.java")
        )
        val result = parser.parse(content)
        Assertions.assertTrue(result.isSuccessful)
        return testTokenRanges(result.result.get(), content)
    }

    @TestFactory
    @Throws(Throwable::class)
    fun test(): Stream<DynamicTest> {
        val content = javaClass.getResourceAsStream("/TokenTest.java")
            ?.use { it.readBytes().decodeToString() }
            ?: throw IllegalStateException("TokenTest.java not found on classpath")
        val result = parser.parse(content)
        Assertions.assertTrue(result.isSuccessful)
        return testTokenRanges(result.result.get(), content)
    }

    private fun repositoryRoot(): Path {
        val configured = System.getProperty("jmltk.repositoryRoot")
        if (!configured.isNullOrBlank()) return Paths.get(configured)
        var dir: Path? = Paths.get("").toAbsolutePath()
        while (dir != null) {
            if (Files.isRegularFile(dir.resolve("tools/examples/ihm/VerifiedIdentityHashMap.java"))) {
                return dir
            }
            dir = dir.parent
        }
        throw IllegalStateException("Cannot locate repository root (set jmltk.repositoryRoot or run via Gradle)")
    }

    private fun testTokenRanges(node: CompilationUnit, content: String): Stream<DynamicTest> {
        val lci = LineColumnIndex(content)
        return JmlUtility.getAllNodes(node)
            .filter { it: Node? -> it is NodeWithJmlTags<*> }
            .flatMap { it: Node -> checkTokenRange(lci, it) }
    }

    private fun checkTokenRange(lci: LineColumnIndex, it: Node): Stream<DynamicTest?> {
        val tr = it.tokenRange
        return tr.map { javaTokens: TokenRange -> checkTokenRange(lci, javaTokens) }
            .orElse(Stream.empty<DynamicTest?>())
    }

    private fun checkTokenRange(lci: LineColumnIndex, javaTokens: TokenRange): Stream<DynamicTest?> = Streams.stream(javaTokens)
        .filter { it.kind != GeneratedJavaParserConstants.EOF }
        .map { javaToken ->
            DynamicTest.dynamicTest(javaToken.toString()) {
                val substring = lci.substring(javaToken.range.get())
                val text = javaToken.text
                // JML doc sanitization replaces the leading comment `@` marker with a space in the token text;
                // the token range still points at the original `@` in the source.
                val expected = if (text == " " && substring == "@") "@" else text
                Truth.assertThat(substring).isEqualTo(expected)
            }
        }
}
