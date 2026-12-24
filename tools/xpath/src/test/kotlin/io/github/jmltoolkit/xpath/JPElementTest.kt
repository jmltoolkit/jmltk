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
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertSame
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.w3c.dom.Node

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
        assertEquals(1, XPathFacade.query(cu, "//ClassOrInterfaceDeclaration").size)
    }

    @Test
    fun domNodeTypesAndAttributeMetadataFollowTheDomContract() {
        val cu = parse("public class A { int x; }")
        val document = JPDocument(cu)

        assertEquals(Node.DOCUMENT_NODE, document.nodeType)
        assertNull(document.ownerDocument)
        assertTrue(document.hasChildNodes())
        assertNull(document.nodeValue)

        val root = document.documentElement
        assertEquals(Node.ELEMENT_NODE, root.nodeType)
        assertSame(document, root.ownerDocument)
        assertNull(root.nodeValue)
        assertNull(root.lookupPrefix("urn:missing"))

        val unit = root.childNodes.item(0) as JPElement
        assertEquals(Node.ELEMENT_NODE, unit.nodeType)
        val declaration = cu.findFirst(ClassOrInterfaceDeclaration::class.java).orElseThrow()
        val element = unit.children.first { it.astNode === declaration }
        assertEquals(Node.ELEMENT_NODE, element.nodeType)
        assertNull(element.nodeValue)
        assertSame(document, element.ownerDocument)

        val realAttr = element.attributes.first { it.name == "isInterface" }
        assertEquals(Node.ATTRIBUTE_NODE, realAttr.nodeType)
        assertEquals("isInterface", realAttr.nodeName)
        assertNull(realAttr.parentNode)
        assertSame(element, realAttr.ownerElement)
        assertNotNull(realAttr.ownerDocument)
        assertSame(document, realAttr.ownerDocument)
        assertTrue(realAttr.isSameNode(realAttr))
        assertFalse(element.isSameNode(unit))

        val pseudoAttr = element.getAttributeNode("PUBLIC")
        assertNotNull(pseudoAttr)
        assertTrue(pseudoAttr is JPAttrPseudo)
        assertEquals(Node.ATTRIBUTE_NODE, pseudoAttr!!.nodeType)
        assertEquals("PUBLIC", pseudoAttr.nodeName)
        assertNull(pseudoAttr.parentNode)
        assertSame(element, pseudoAttr.ownerElement)
        assertSame(document, pseudoAttr.ownerDocument)
        assertTrue(pseudoAttr.isSameNode(pseudoAttr))

        assertTrue(document.isSameNode(document))
        assertTrue(root.isSameNode(root))
        assertTrue(unit.isSameNode(unit))
        assertTrue(element.isSameNode(element))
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
