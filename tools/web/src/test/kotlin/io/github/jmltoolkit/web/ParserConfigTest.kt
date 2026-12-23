/* This file is part of jmltoolkit project - https://github.com/jmltoolkit
 * jmltk is licensed under the Lesser GNU General Public License Version 2 and Apache License
 * SPDX-License-Identifier: LGPL-3.0-or-later Apache-2.0
 */
package io.github.jmltoolkit.web

import com.github.javaparser.ParseResult
import com.github.javaparser.Problem
import com.github.javaparser.ast.CompilationUnit
import io.ktor.http.Parameters
import io.ktor.http.parametersOf
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test

class ParserConfigTest {
    private fun parameters(vararg pairs: Pair<String, String>): Parameters =
        parametersOf(pairs.associate { it.first to listOf(it.second) })

    @Test
    fun `single key produces one key list`() {
        val config = buildParserConfiguration(parameters("key" to "on"))
        assertThat(config.jmlKeys).containsExactly(listOf("key"))
    }

    @Test
    fun `multiple keys are collected in one lowercased list`() {
        val config = buildParserConfiguration(parameters("ESC" to "on", "OpenJml" to "on"))
        assertThat(config.jmlKeys).hasSize(1)
        assertThat(config.jmlKeys.single()).containsExactlyInAnyOrder("esc", "openjml")
    }

    @Test
    fun `esc key is lowercased`() {
        val config = buildParserConfiguration(parameters("ESC" to "on"))
        assertThat(config.jmlKeys).containsExactly(listOf("esc"))
    }

    @Test
    fun `disableJml turns processing off`() {
        val config = buildParserConfiguration(parameters("disableJml" to "on", "key" to "on"))
        assertThat(config.isProcessJml).isFalse()
        assertThat(config.jmlKeys).containsExactly(listOf("key"))
    }

    @Test
    fun `no selected keys keeps a single empty key list`() {
        val config = buildParserConfiguration(parameters())
        assertThat(config.jmlKeys).containsExactly(emptyList())
        assertThat(config.isProcessJml).isTrue()
    }

    @Test
    fun `parse failure without AST renders problems not exception`() {
        val result = ParseResult<CompilationUnit>(null, listOf(Problem("broken input", null, null)), null)
        val html = renderResult(result)
        assertThat(html).contains("Parse Issues")
        assertThat(html).contains("broken input")
        assertThat(html).contains("No AST")
    }
}
