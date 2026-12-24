/* This file is part of jmltoolkit project - https://github.com/jmltoolkit
 * jmltk is licensed under the Lesser GNU General Public License Version 2 and Apache License
 * SPDX-License-Identifier: LGPL-3.0-or-later Apache-2.0
 */
package io.github.jmltoolkit.utils

import com.github.javaparser.ParseResult
import com.github.javaparser.ast.CompilationUnit
import org.assertj.core.api.Assertions.assertThat
import org.assertj.core.api.Assertions.assertThatThrownBy
import org.junit.jupiter.api.Test

internal class TestWithJavaParserTest {
    @Test
    fun `resource lookup resolves from the classpath root`() {
        val fixture = Fixture("TokenTest.java")

        assertThat(fixture.parsed().isSuccessful).isTrue()
    }

    @Test
    fun `missing resource fails loudly`() {
        assertThatThrownBy { Fixture("does-not-exist/Test.java") }
            .isInstanceOf(IllegalStateException::class.java)
            .hasMessageContaining("does-not-exist/Test.java")
    }

    @Test
    fun `unparsable resource reports the parser problems`() {
        assertThatThrownBy { Fixture("InvalidTest.java") }
            .isInstanceOf(IllegalStateException::class.java)
            .hasMessageContaining("InvalidTest.java")
            .hasMessageContaining("Failed to parse")
    }

    private class Fixture(resource: String) : TestWithJavaParser(resource) {
        fun parsed(): ParseResult<CompilationUnit> = parser.parse("class A {}")
    }
}
