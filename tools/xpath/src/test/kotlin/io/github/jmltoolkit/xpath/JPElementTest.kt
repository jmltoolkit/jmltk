/* This file is part of jmltoolkit project - https://github.com/jmltoolkit
 * jmltk is licensed under the Lesser GNU General Public License Version 2 and Apache License
 * SPDX-License-Identifier: LGPL-3.0-or-later Apache-2.0
 */
package io.github.jmltoolkit.xpath

import com.github.javaparser.JavaParser
import com.github.javaparser.ast.ImportDeclaration
import com.github.javaparser.ast.body.ClassOrInterfaceDeclaration
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertSame
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class JPElementTest {
    private val parser = JavaParser()

    private fun parse(source: String) = parser.parse(source).result.orElseThrow()

    @Test
    fun childAccessDoesNotReenterLazyInitializer() {
        val cu = parse("class A { int x; }")
        val document = JPDocument(cu)
        val unit = document.documentElement.getChildNodes().item(0) as JPElement
        val children = unit.children

        assertTrue(children.isNotEmpty())
        assertSame(unit, children[0].parentNode)
        for (i in 1 until children.size) {
            assertSame(children[i - 1], children[i].previousSibling)
            assertSame(children[i], children[i - 1].nextSibling)
        }
    }

    @Test
    fun printXmlAndQueryWorkOnCompilationUnit() {
        val cu = parse("class A { int x; }")
        val xml = XPathFacade.printXml(cu)
        assertTrue(xml.contains("<project>"), xml)
        assertTrue(xml.contains("<ClassOrInterfaceDeclaration "), xml)
        XPathFacade.query(cu, "//ClassOrInterfaceDeclaration")
    }

    @Test
    fun attributesAreNameAwareAndIncludePseudoAttributes() {
        val cu = parse("import bar.Baz; public class Foo {}")
        val document = JPDocument(cu)
        val unit = document.documentElement.getChildNodes().item(0) as JPElement

        val importDeclaration = cu.findFirst(ImportDeclaration::class.java).orElseThrow()
        val importElement = unit.children.first { it.astNode === importDeclaration }
        assertTrue(importElement.hasAttribute("name"))
        assertEquals("bar.Baz", importElement.getAttribute("name"))

        val declaration = cu.findFirst(ClassOrInterfaceDeclaration::class.java).orElseThrow()
        val element = unit.children.first { it.astNode === declaration }
        assertTrue(element.hasAttribute("isInterface"))
        assertEquals("false", element.getAttribute("isInterface"))
        assertTrue(element.hasAttribute("PUBLIC"))
        assertEquals("true", element.getAttribute("PUBLIC"))

        assertFalse(element.hasAttribute("doesNotExist"))
        assertEquals("", element.getAttribute("doesNotExist"))
    }
}
