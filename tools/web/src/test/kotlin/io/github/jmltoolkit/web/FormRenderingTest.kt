/* This file is part of jmltoolkit project - https://github.com/jmltoolkit
 * jmltk is licensed under the Lesser GNU General Public License Version 2 and Apache License
 * SPDX-License-Identifier: LGPL-3.0-or-later Apache-2.0
 */
package io.github.jmltoolkit.web

import io.ktor.http.Parameters
import io.ktor.http.parametersOf
import kotlinx.html.*
import kotlinx.html.stream.createHTML
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test

class FormRenderingTest {
    private fun parameters(vararg pairs: Pair<String, String>): Parameters =
        parametersOf(pairs.associate { it.first to listOf(it.second) })

    private fun inputTag(
        html: String,
        name: String,
    ): String =
        Regex("""<input[^>]*name="$name"[^>]*>""").find(html)?.value
            ?: error("no input named $name in: $html")

    @Test
    fun `checked key and disableJml boxes remain checked after submission`() {
        val html = renderForm(parameters("key" to "on", "disableJml" to "on", "input" to "class A {}"))
        assertThat(inputTag(html, "key")).contains("checked")
        assertThat(inputTag(html, "disableJml")).contains("checked")
        assertThat(inputTag(html, "esc")).doesNotContain("checked")
    }

    @Test
    fun `checkbox renders its label once and outside the icon`() {
        val html =
            createHTML().div {
                spectreCheckBox(name = "key", checked = true, label = "KEY")
            }
        assertThat(html.split("KEY")).hasSize(2)
        assertThat(html).doesNotContain("form-icon\">KEY")
        assertThat(inputTag(html, "key")).contains("checked")
    }

    @Test
    fun `submitted source text is preserved in the text area`() {
        val html = renderForm(parameters("input" to "class Submitted {}"))
        assertThat(html).contains("class Submitted {}")
    }

    @Test
    fun `page pins one CodeMirror version with integrity`() {
        val html = DefaultPage().render()
        val version = CODEMIRROR_VERSION
        assertThat(html).contains("codemirror/$version/codemirror.min.js")
        assertThat(html).contains("codemirror/$version/mode/clike/clike.min.js")
        assertThat(html).contains("codemirror/$version/codemirror.min.css")
        assertThat(Regex("""integrity="sha512-""").findAll(html).count()).isEqualTo(3)
        assertThat(html).doesNotContain("spectre-exp.min.css")
    }
}
