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
}
