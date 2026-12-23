/* This file is part of jmltoolkit project - https://github.com/jmltoolkit
 * jmltk is licensed under the Lesser GNU General Public License Version 2 and Apache License
 * SPDX-License-Identifier: LGPL-3.0-or-later Apache-2.0
 */
package io.github.jmltoolkit.prettyprinting

import org.assertj.core.api.Assertions.assertThat
import org.assertj.core.api.Assertions.assertThatThrownBy
import org.junit.jupiter.api.Test
import org.mockito.Mockito

class PrettyPrintingFacadeTest {
    private val facade = PrettyPrintingFacade()

    @Test
    fun `pretty prints a compilation unit`() {
        val out = facade.render(
            "public class A { int f(){return 1;} }",
            RenderOptions(prettyPrint = true),
        )
        val expected = """
            public class A {
              int f() {
                return 1;
              }
            }
        """.trimIndent() + "\n"
        assertThat(out).isEqualTo(expected)
    }

    @Test
    fun `pretty prints every member of a snippet`() {
        val out = facade.render("int a = 1;\nint b = 2;", RenderOptions(prettyPrint = true))
        assertThat(out).contains("int a = 1;")
        assertThat(out).contains("int b = 2;")
    }

    @Test
    fun `pretty prints class level jml clauses with the member`() {
        val out = facade.render("/*@ invariant x > 0; @*/\nint x = 1;", RenderOptions(prettyPrint = true))
        assertThat(out).contains("invariant x > 0")
        assertThat(out).contains("int x = 1;")
    }

    @Test
    fun `renders html with pygments classes`() {
        val out = facade.render("class A {}", RenderOptions(format = OutputFormat.HTML))
        assertThat(out).contains("<span class=\"kd\">class</span>")
        assertThat(out).contains("<span class=\"nc\">A</span>")
    }

    @Test
    fun `renders ansi`() {
        val out = facade.render("public class A {}", RenderOptions(format = OutputFormat.ANSI))
        assertThat(out).contains("\u001B[1;38;5;2mpublic\u001B[0m")
    }

    @Test
    fun `renders raw latex`() {
        val out = facade.render(
            "public class A {}",
            RenderOptions(format = OutputFormat.LATEX, latexRaw = true),
        )
        assertThat(out).contains("\\jmlkd{public}")
        assertThat(out).contains("\\jmlkd{class}")
    }

    @Test
    fun `highlights jml snippets`() {
        val out = facade.render(
            "requires x > 0;",
            RenderOptions(language = Language.JML, format = OutputFormat.HTML),
        )
        assertThat(out).contains("<span class=\"kd\">requires</span>")
        assertThat(out).contains("<span class=\"o\">&gt;</span>")
        assertThat(out).contains("<span class=\"mi\">0</span>")
    }

    @Test
    fun `falls back to plain text for invalid input`() {
        val out = facade.render("class {", RenderOptions(format = OutputFormat.HTML))
        assertThat(out).contains("class {")
    }

    @Test
    fun `warns on plain fallback`() {
        val warnings = mutableListOf<String>()
        val warningFacade = PrettyPrintingFacade(warning = { warnings.add(it) })
        val out = warningFacade.render("class {", RenderOptions(format = OutputFormat.HTML))
        assertThat(out).contains("class {")
        assertThat(warnings).hasSize(1)
    }

    @Test
    fun `html full with several inputs has one document`() {
        val out = facade.renderAll(
            listOf("class A {}", "class B {}"),
            RenderOptions(format = OutputFormat.HTML, htmlFull = true),
        )
        assertThat(out).containsOnlyOnce("<!DOCTYPE html>")
        assertThat(out).containsOnlyOnce("<html>")
        assertThat(out).contains("<span class=\"nc\">A</span>")
        assertThat(out).contains("<span class=\"nc\">B</span>")
    }

    @Test
    fun `renderAll separates chunks with a blank line`() {
        val out = facade.renderAll(
            listOf("class A {}", "class B {}"),
            RenderOptions(format = OutputFormat.ANSI, color = false),
        )
        assertThat(out).contains("}\n\n")
    }

    @Test
    fun `pretty printing invalid input throws`() {
        assertThatThrownBy { facade.render("class {", RenderOptions(prettyPrint = true)) }
            .isInstanceOf(PrettyPrintingException::class.java)
    }

    @Test
    fun `style emits usemintedstyle in minted mode`() {
        val out = facade.render(
            "class A {}",
            RenderOptions(format = OutputFormat.LATEX, style = "monokai"),
        )
        assertThat(out).startsWith("\\usemintedstyle{monokai}\n")
    }

    @Test
    fun `pretty prints an explicit statement snippet`() {
        val out = facade.render("int x = 1;", RenderOptions(prettyPrint = true, snippet = SnippetKind.STMT))
        assertThat(out).isEqualTo("int x = 1;\n")
    }

    @Test
    fun `pretty printing keeps snippet comments`() {
        val statement = facade.render("return 1; /* done */", RenderOptions(prettyPrint = true))
        assertThat(statement).contains("return 1; /* done */")

        val tagged = facade.render("//+KEY@ ghost int g;\nreturn 1;", RenderOptions(prettyPrint = true))
        assertThat(tagged).contains("//+KEY@ ghost int g;")
        assertThat(tagged).contains("return 1;")

        val member = facade.render("int x = 1; // trailing", RenderOptions(prettyPrint = true))
        assertThat(member).contains("// trailing")
        assertThat(member).contains("int x = 1;")

        val expression = facade.render("1 /* c */ + 2", RenderOptions(prettyPrint = true))
        assertThat(expression).contains("/* c */")
        assertThat(expression).contains("1")
        assertThat(expression).contains("2")
    }

    @Test
    fun `pretty printing reparses with the requested snippet kind`() {
        val input = "int x = 1;"
        val first = SnippetParser().parse(input, Language.JAVA, SnippetKind.STMT)
        val parser = Mockito.mock(SnippetParser::class.java)
        Mockito.doReturn(first)
            .doReturn(ParsedSource(input, ParsedKind.PLAIN, emptyList(), emptyList()))
            .`when`(parser)
            .parse(input, Language.JAVA, SnippetKind.STMT)
        val warnings = mutableListOf<String>()
        val warningFacade = PrettyPrintingFacade(parser = parser, warning = { warnings.add(it) })
        val out =
            warningFacade.render(
                input,
                RenderOptions(prettyPrint = true, snippet = SnippetKind.STMT, format = OutputFormat.HTML),
            )
        assertThat(out).contains("int")
        assertThat(warnings).hasSize(1)
        Mockito.verify(parser, Mockito.times(2)).parse(input, Language.JAVA, SnippetKind.STMT)
    }

    @Test
    fun `renderAll emits usemintedstyle once for several inputs`() {
        val out =
            facade.renderAll(
                listOf("class A {}", "class B {}"),
                RenderOptions(format = OutputFormat.LATEX, style = "monokai"),
            )
        assertThat(out).startsWith("\\usemintedstyle{monokai}\n")
        assertThat(out).containsOnlyOnce("\\usemintedstyle{monokai}")
        assertThat(out).contains("A")
        assertThat(out).contains("B")
    }

    @Test
    fun `rejects invalid minted style names`() {
        assertThatThrownBy {
            facade.render("class A {}", RenderOptions(format = OutputFormat.LATEX, style = "bad}name"))
        }.isInstanceOf(PrettyPrintingException::class.java)
    }

    @Test
    fun `renderAll preserves trailing blank lines`() {
        assertThat(facade.renderAll(listOf("a\n\n"), RenderOptions()))
            .isEqualTo("a\n\n")
        assertThat(facade.renderAll(listOf("a  \n\n"), RenderOptions()))
            .isEqualTo("a  \n\n")
    }

    @Test
    fun `renderAll preserves trailing blank lines in ansi and latex`() {
        assertThat(
            facade.renderAll(
                listOf("a\n\n"),
                RenderOptions(format = OutputFormat.ANSI, color = false),
            )
        ).isEqualTo("a\n\n")
        assertThat(
            facade.renderAll(
                listOf("a\n\n"),
                RenderOptions(format = OutputFormat.LATEX, latexRaw = true),
            )
        ).isEqualTo("\\jmln{a}\n\n")
        assertThat(
            facade.renderAll(
                listOf("a\n\n"),
                RenderOptions(format = OutputFormat.LATEX),
            )
        ).isEqualTo("\\PYG{n}{a}\n\n")
    }

    @Test
    fun `renderAll preserves crlf line endings without mixing`() {
        assertThat(facade.renderAll(listOf("a\r\n\r\n"), RenderOptions()))
            .isEqualTo("a\r\n\r\n")
        assertThat(facade.renderAll(listOf("a\r\n", "b\r\n"), RenderOptions()))
            .isEqualTo("a\r\n\r\nb\r\n")
    }

    @Test
    fun `renderAll preserves crlf in ansi latex style and html full`() {
        val inputs = listOf("class A {}\r\n", "class B {}\r\n")

        val ansi = facade.renderAll(inputs, RenderOptions(format = OutputFormat.ANSI, color = false))
        assertThat(ansi).isEqualTo("class A {}\r\n\r\nclass B {}\r\n")
        assertNoBareLf(ansi)

        val latexRaw = facade.renderAll(inputs, RenderOptions(format = OutputFormat.LATEX, latexRaw = true))
        assertThat(latexRaw).contains("\r\n")
        assertNoBareLf(latexRaw)

        val latexMinted =
            facade.renderAll(inputs, RenderOptions(format = OutputFormat.LATEX, style = "monokai"))
        assertThat(latexMinted).startsWith("\\usemintedstyle{monokai}\r\n")
        assertThat(latexMinted).containsOnlyOnce("\\usemintedstyle{monokai}")
        assertNoBareLf(latexMinted)

        val htmlFull = facade.renderAll(inputs, RenderOptions(format = OutputFormat.HTML, htmlFull = true))
        assertThat(htmlFull).startsWith("<!DOCTYPE html>\r\n")
        assertThat(htmlFull).endsWith("</html>\r\n")
        assertNoBareLf(htmlFull)
    }

    @Test
    fun `single render uses the input line ending for minted style prefix and html`() {
        val input = "class A {}\r\n"
        val latex = facade.render(input, RenderOptions(format = OutputFormat.LATEX, style = "monokai"))
        assertThat(latex).startsWith("\\usemintedstyle{monokai}\r\n")
        assertNoBareLf(latex)

        val html = facade.render(input, RenderOptions(format = OutputFormat.HTML, htmlFull = true))
        assertThat(html).startsWith("<!DOCTYPE html>\r\n")
        assertNoBareLf(html)
    }

    private fun assertNoBareLf(text: String) {
        assertThat(Regex("(?<!\\r)\\n").containsMatchIn(text)).isFalse()
    }
}
