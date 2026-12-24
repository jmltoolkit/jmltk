/* This file is part of jmltoolkit project - https://github.com/jmltoolkit
 * jmltk is licensed under the Lesser GNU General Public License Version 2 and Apache License
 * SPDX-License-Identifier: LGPL-3.0-or-later Apache-2.0
 */
package io.github.jmltoolkit.prettyprinting

import org.assertj.core.api.Assertions.assertThat
import org.assertj.core.api.Assertions.assertThatThrownBy
import org.junit.jupiter.api.Test

class LatexRendererTest {
    @Test
    fun `minted mode emits PYG macros and groups equal styles`() {
        val spans = listOf(
            Span("public", StyleClass.KEYWORD_DECLARATION),
            Span(" "),
            Span("class", StyleClass.KEYWORD_DECLARATION),
        )
        assertThat(LatexRenderer(raw = false).render(spans))
            .isEqualTo("\\PYG{kd}{public} \\PYG{kd}{class}")
    }

    @Test
    fun `minted mode escapes latex specials`() {
        val spans = listOf(
            Span("{", StyleClass.PUNCTUATION),
            Span("a_b", StyleClass.NAME),
            Span("\\", StyleClass.STRING),
            Span("<", StyleClass.OPERATOR),
        )
        assertThat(LatexRenderer(raw = false).render(spans))
            .isEqualTo("\\PYG{p}{\\PYGZob{}}\\PYG{n}{a\\PYGZus{}b}\\PYG{s}{\\PYGZbs{}}\\PYG{o}{\\PYGZlt{}}")
    }

    @Test
    fun `minted mode escapes text spans with pygments macros`() {
        val spans = listOf(Span("\\{ '&_"))
        assertThat(LatexRenderer(raw = false).render(spans))
            .isEqualTo("\\PYGZbs{}\\PYGZob{} \\PYGZsq{}\\PYGZam{}\\PYGZus{}")
    }

    @Test
    fun `raw mode matches pygments macros for text spans with latex escaping`() {
        val spans = listOf(Span("\\{ '&_"))
        assertThat(LatexRenderer(raw = true).render(spans))
            .isEqualTo("\\textbackslash{}\\{ \\textquotesingle{}\\&\\_")
    }

    @Test
    fun `raw mode emits semantic macros`() {
        val spans = listOf(
            Span("public", StyleClass.KEYWORD_DECLARATION),
            Span(" "),
            Span("// x", StyleClass.COMMENT_SINGLE),
        )
        assertThat(LatexRenderer(raw = true).render(spans))
            .isEqualTo("\\jmlkd{public} \\jmlcOne{// x}")
    }

    @Test
    fun `raw mode escapes latex specials`() {
        val spans = listOf(Span("{a_b}", StyleClass.NAME))
        assertThat(LatexRenderer(raw = true).render(spans))
            .isEqualTo("\\jmln{\\{a\\_b\\}}")
    }

    @Test
    fun `raw preamble defines colors and macros`() {
        val preamble = LatexRenderer(raw = true).preamble()
        assertThat(preamble).contains("\\definecolor{jmltkKd}{HTML}{008000}")
        assertThat(preamble).contains("\\newcommand{\\jmlkd}[1]{\\textcolor{jmltkKd}{\\textbf{#1}}}")
        assertThat(preamble).contains("\\definecolor{jmltkKt}{HTML}{B00040}")
        assertThat(preamble).contains("\\newcommand{\\jmlcOne}[1]{\\textcolor{jmltkCOne}{\\textit{#1}}}")
    }

    @Test
    fun `raw preamble includes font encoding`() {
        val preamble = LatexRenderer(raw = true).preamble()
        assertThat(preamble).contains("\\usepackage[T1]{fontenc}")
        assertThat(preamble).contains("\\usepackage{textcomp}")
    }

    @Test
    fun `preamble requires raw mode`() {
        assertThatThrownBy { LatexRenderer(raw = false).preamble() }
            .isInstanceOf(IllegalArgumentException::class.java)
    }

    @Test
    fun `minted mode keeps newlines outside macros`() {
        val out = LatexRenderer(raw = false).render(
            listOf(Span("/* a\nb */", StyleClass.COMMENT_MULTILINE))
        )
        assertThat(out).isEqualTo("\\PYG{cm}{/* a}\n\\PYG{cm}{b */}")
    }

    @Test
    fun `minted mode keeps crlf outside macros`() {
        val out = LatexRenderer(raw = false).render(
            listOf(Span("/* a\r\nb */", StyleClass.COMMENT_MULTILINE))
        )
        assertThat(out).isEqualTo("\\PYG{cm}{/* a}\r\n\\PYG{cm}{b */}")
        assertThat(out).doesNotContain("\r\\")
        assertThat(Regex("(?<!\r)\n").containsMatchIn(out)).isFalse()
    }

    @Test
    fun `raw mode keeps crlf outside macros`() {
        val out = LatexRenderer(raw = true).render(
            listOf(Span("/* a\r\nb */", StyleClass.COMMENT_MULTILINE))
        )
        assertThat(out).isEqualTo("\\jmlcm{/* a}\r\n\\jmlcm{b */}")
        assertThat(Regex("(?<!\r)\n").containsMatchIn(out)).isFalse()
    }
}
