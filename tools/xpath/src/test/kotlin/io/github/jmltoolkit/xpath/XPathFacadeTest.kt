/* This file is part of jmltoolkit project - https://github.com/jmltoolkit
 * jmltk is licensed under the Lesser GNU General Public License Version 2 and Apache License
 * SPDX-License-Identifier: LGPL-3.0-or-later Apache-2.0
 */
package io.github.jmltoolkit.xpath

import com.github.javaparser.StaticJavaParser
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Test
import java.io.ByteArrayOutputStream
import java.io.PrintStream
import javax.xml.xpath.XPathExpressionException

class XPathFacadeTest {
    private fun parse(source: String) = StaticJavaParser.parse(source)

    @Test
    fun `query returns element, root, and attribute results`() {
        val cu = parse("class A { int x; }")
        assertThat(XPathFacade.query(cu, "//ClassOrInterfaceDeclaration")).hasSize(1)
        assertThat(XPathFacade.query(cu, "/project")).hasSize(1)
        assertThat(XPathFacade.query(cu, "//@name").map { it.nodeName }).allMatch { it == "name" }
    }

    @Test
    fun `query returns scalar typed results`() {
        val cu = parse("public class A { int x; }")
        assertThat(XPathFacade.queryString(cu, "//@PUBLIC")).isEqualTo("true")
        assertThat(XPathFacade.queryBoolean(cu, "count(//ClassOrInterfaceDeclaration) = 1")).isTrue()
        assertThat(XPathFacade.queryNumber(cu, "count(//ClassOrInterfaceDeclaration)")).isEqualTo(1.0)
    }

    @Test
    fun invalidXPathThrowsXPathExpressionException() {
        val cu = parse("class A {}")
        assertThrows(XPathExpressionException::class.java) {
            XPathFacade.query(cu, "//[")
        }
    }

    @Test
    fun blankXPathThrowsXPathExpressionException() {
        val cu = parse("class A {}")
        assertThrows(XPathExpressionException::class.java) {
            XPathFacade.query(cu, "   ")
        }
    }

    @Test
    fun queryDoesNotWriteToStandardOut() {
        val cu = parse("class A {}")
        val original = System.out
        val buffer = ByteArrayOutputStream()
        System.setOut(PrintStream(buffer))
        try {
            XPathFacade.query(cu, "//ClassOrInterfaceDeclaration")
        } finally {
            System.setOut(original)
        }
        assertThat(buffer.toString()).isEmpty()
    }
}
