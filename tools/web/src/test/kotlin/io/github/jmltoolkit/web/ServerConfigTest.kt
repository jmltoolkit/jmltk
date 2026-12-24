/* This file is part of jmltoolkit project - https://github.com/jmltoolkit
 * jmltk is licensed under the Lesser GNU General Public License Version 2 and Apache License
 * SPDX-License-Identifier: LGPL-3.0-or-later Apache-2.0
 */
package io.github.jmltoolkit.web

import com.github.javaparser.JavaParser
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test

class ServerConfigTest {
    @Test
    fun `ast rendering stops at the configured depth`() {
        val result = JavaParser().parse("class C { void m() { int x = 1; } }")
        val html = renderResult(result, maxDepth = 1)
        assertThat(html).contains("maximum AST depth 1 exceeded")
    }

    @Test
    fun `default host binds loopback only`() {
        assertThat(serverHost(emptyMap())).isEqualTo("127.0.0.1")
    }

    @Test
    fun `host environment override is honored`() {
        assertThat(serverHost(mapOf("JMLTK_WEB_HOST" to "0.0.0.0"))).isEqualTo("0.0.0.0")
    }

    @Test
    fun `blank host falls back to loopback`() {
        assertThat(serverHost(mapOf("JMLTK_WEB_HOST" to "  "))).isEqualTo("127.0.0.1")
    }

    @Test
    fun `input over the byte limit is rejected`() {
        assertThat(exceedsInputLimit("x".repeat(MAX_INPUT_BYTES + 1))).isTrue()
        assertThat(exceedsInputLimit("x".repeat(MAX_INPUT_BYTES))).isFalse()
    }

    @Test
    fun `input limit counts utf8 bytes`() {
        assertThat(exceedsInputLimit("é", maxBytes = 1)).isTrue()
        assertThat(exceedsInputLimit("é", maxBytes = 2)).isFalse()
    }

    @Test
    fun `content length over the limit is rejected`() {
        assertThat(exceedsContentLengthLimit((MAX_INPUT_BYTES + 1).toLong())).isTrue()
        assertThat(exceedsContentLengthLimit(MAX_INPUT_BYTES.toLong())).isFalse()
        assertThat(exceedsContentLengthLimit(null)).isFalse()
    }

    @Test
    fun `ast depth above the limit is rejected`() {
        assertThat(astDepthWithinLimit(MAX_AST_DEPTH)).isTrue()
        assertThat(astDepthWithinLimit(MAX_AST_DEPTH - 1)).isTrue()
        assertThat(astDepthWithinLimit(MAX_AST_DEPTH + 1)).isFalse()
    }
}
