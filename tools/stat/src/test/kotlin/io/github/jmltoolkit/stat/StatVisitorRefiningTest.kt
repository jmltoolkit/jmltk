/* This file is part of jmltoolkit project - https://github.com/jmltoolkit
 * jmltk is licensed under the Lesser GNU General Public License Version 2 and Apache License
 * SPDX-License-Identifier: LGPL-3.0-or-later Apache-2.0
 */
package io.github.jmltoolkit.stat

import com.github.javaparser.JavaParser
import com.github.javaparser.ParserConfiguration
import com.google.common.truth.Truth.assertThat
import org.junit.jupiter.api.Test
import org.w3c.dom.Document
import org.w3c.dom.Element
import javax.xml.parsers.DocumentBuilderFactory

class StatVisitorRefiningTest {
    @Test
    fun `xml element of a refining block contains its contract and statements`() {
        val cu = JavaParser(ParserConfiguration().setProcessJml(true))
            .parse(
                """
                class A {
                    void m(int i) {
                        int j = 0;
                        //@ refining
                        //@ assignable j;
                        //@ ensures j >= 11;
                        //@ begin
                        j = i + 10;
                        j++;
                        //@ end
                    }
                }
                """.trimIndent()
            )
            .result
            .orElseThrow()

        val document: Document =
            DocumentBuilderFactory.newInstance().newDocumentBuilder().newDocument()
        val root = document.createElement("statistics-model")
        document.appendChild(root)

        cu.getType(0).accept(StatVisitor(document, emptyList(), ExpressionCosts()), root)

        val refining = document.getElementsByTagName("jml-refining")
        assertThat(refining.length).isEqualTo(1)
        assertThat((refining.item(0) as Element).childNodes.length).isGreaterThan(0)
    }

    @Test
    fun `xml handles string compilation unit without storage and common expressions`() {
        val cu =
            JavaParser(ParserConfiguration().setProcessJml(true))
                .parse(
                    """
                    class A {
                        boolean x;
                        /*@ requires s.equals("a") && this.x && new Object() != null; @*/
                        void m(String s) {}
                    }
                    """.trimIndent()
                )
                .result
                .orElseThrow()
        val document: Document =
            DocumentBuilderFactory.newInstance().newDocumentBuilder().newDocument()
        val root = document.createElement("statistics-model")
        document.appendChild(root)

        cu.accept(StatVisitor(document, emptyList(), ExpressionCosts()), root)

        val compilationUnit = document.getElementsByTagName("CompilationUnit")
        assertThat(compilationUnit.length).isEqualTo(1)
        assertThat((compilationUnit.item(0) as Element).getAttribute("name")).isNotEmpty()
        val expressions = document.getElementsByTagName("expr")
        assertThat(expressions.length).isAtLeast(1)
        val complexity = (expressions.item(0) as Element).getAttribute("complexity")
        assertThat(complexity.toInt()).isGreaterThan(0)
        assertThat(document.toXml()).doesNotContain("Optional")
    }

    @Test
    fun `xml renders resolved behavior names and tolerates missing ranges`() {
        val cu =
            JavaParser(ParserConfiguration().setProcessJml(true))
                .parse(
                    """
                    class A {
                        /*@ normal_behavior
                            requires true;
                        @*/
                        void m() {}
                    }
                    """.trimIndent()
                )
                .result
                .orElseThrow()
        val document: Document =
            DocumentBuilderFactory.newInstance().newDocumentBuilder().newDocument()
        val root = document.createElement("statistics-model")
        document.appendChild(root)

        cu.accept(StatVisitor(document, emptyList(), ExpressionCosts()), root)

        val contracts = document.getElementsByTagName("JmlContract")
        assertThat(contracts.length).isEqualTo(1)
        assertThat((contracts.item(0) as Element).getAttribute("behavior")).isEqualTo("normal_behavior")

        val synthetic = com.github.javaparser.ast.jml.clauses.JmlContract()
        val visitor = StatVisitor(document, emptyList(), ExpressionCosts())
        visitor.visit(synthetic, root)
        val element = root.lastChild as Element
        assertThat(element.getAttribute("name")).startsWith("contract")
    }

    private fun Document.toXml(): String {
        val transformer = javax.xml.transform.TransformerFactory.newInstance().newTransformer()
        val writer = java.io.StringWriter()
        transformer.transform(javax.xml.transform.dom.DOMSource(this), javax.xml.transform.stream.StreamResult(writer))
        return writer.toString()
    }
}
