/* This file is part of jmltoolkit project - https://github.com/jmltoolkit
 * jmltk is licensed under the Lesser GNU General Public License Version 2 and Apache License
 * SPDX-License-Identifier: LGPL-3.0-or-later Apache-2.0
 */
package io.github.jmltoolkit.xpath

import com.github.javaparser.JavaParser
import com.github.javaparser.ast.CompilationUnit
import com.github.javaparser.ast.Node as AstNode
import com.github.javaparser.ast.body.ClassOrInterfaceDeclaration
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertSame
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.w3c.dom.DOMException
import org.w3c.dom.Element

class DomContractTest {
    private val parser = JavaParser()

    private fun parse(source: String): CompilationUnit = parser.parse(source).result.orElseThrow()

    private fun unitOf(document: JPDocument): JPElement =
        document.documentElement.childNodes.item(0) as JPElement

    private fun declarationElement(document: JPDocument): JPElement =
        unitOf(document).children.first { it.astNode is ClassOrInterfaceDeclaration }

    private fun assertReadOnly(action: () -> Unit) {
        val exception = assertThrows(DOMException::class.java) { action() }
        assertEquals(DOMException.NO_MODIFICATION_ALLOWED_ERR, exception.code)
        assertEquals("read-only", exception.message)
    }

    @Test
    fun hasAttributesReflectsThePresenceOfRealAndPseudoAttributes() {
        val cu = parse("public class A { int x; }")
        val document = JPDocument(cu)
        val root = document.documentElement
        val element = declarationElement(document)

        assertFalse(root.hasAttributes())
        assertTrue(element.hasAttributes())
        assertTrue(element.getAttributes().length > 0)
        assertFalse(element.getAttributeNode("isInterface")!!.hasAttributes())
        assertFalse(element.getAttributeNode("PUBLIC")!!.hasAttributes())
    }

    @Test
    fun outOfRangeNodeListAndNamedNodeMapIndicesReturnNull() {
        val cu = parse("class A { int x; }")
        val document = JPDocument(cu)
        val unit = unitOf(document)
        val element = declarationElement(document)

        val attributes = element.getAttributes()
        assertNotNull(attributes.item(0))
        assertNull(attributes.item(-1))
        assertNull(attributes.item(attributes.length))

        val children = element.getChildNodes()
        assertNotNull(children.item(0))
        assertNull(children.item(-1))
        assertNull(children.item(children.length))

        val documentChildren = document.childNodes
        assertNotNull(documentChildren.item(0))
        assertNull(documentChildren.item(documentChildren.length))
        assertNull(documentChildren.item(-1))

        val wrapped = DocumentFactories.wrap(unit)
        assertNotNull(wrapped.item(0))
        assertNull(wrapped.item(1))
        assertNull(wrapped.item(-1))
    }

    @Test
    fun documentMutationMethodsThrowReadOnlyDomException() {
        val cu = parse("class A {}")
        val document = JPDocument(cu)
        val root = document.documentElement

        assertReadOnly { document.insertBefore(root, root) }
        assertReadOnly { document.replaceChild(root, root) }
        assertReadOnly { document.removeChild(root) }
        assertReadOnly { document.appendChild(root) }
        assertReadOnly { document.setNodeValue("value") }
        assertReadOnly { document.setTextContent("value") }
        assertReadOnly { document.setPrefix("p") }
        assertReadOnly { document.setXmlStandalone(false) }
        assertReadOnly { document.setXmlVersion("1.1") }
        assertReadOnly { document.setStrictErrorChecking(true) }
        assertReadOnly { document.setDocumentURI("file:///tmp/a.java") }
        assertReadOnly { document.adoptNode(root) }
        assertReadOnly { document.importNode(root, true) }
        assertReadOnly { document.renameNode(root, "urn:x", "x:project") }
    }

    @Test
    fun namedNodeMapMutationMethodsThrowReadOnlyDomException() {
        val cu = parse("public class A {}")
        val document = JPDocument(cu)
        val root = document.documentElement
        val element = declarationElement(document)
        val attr = element.getAttributeNode("isInterface")!!

        for (map in listOf(element.getAttributes(), root.getAttributes())) {
            assertReadOnly { map.setNamedItem(attr) }
            assertReadOnly { map.removeNamedItem("isInterface") }
            assertReadOnly { map.setNamedItemNS(attr) }
            assertReadOnly { map.removeNamedItemNS("urn:x", "isInterface") }
        }
    }

    @Test
    fun rootElementMutationMethodsThrowReadOnlyDomException() {
        val cu = parse("public class A {}")
        val document = JPDocument(cu)
        val root = document.documentElement
        val attr = declarationElement(document).getAttributeNode("isInterface")!!

        assertReadOnly { root.setAttribute("name", "value") }
        assertReadOnly { root.removeAttribute("name") }
        assertReadOnly { root.setAttributeNS("urn:x", "x:name", "value") }
        assertReadOnly { root.removeAttributeNS("urn:x", "name") }
        assertReadOnly { root.setAttributeNode(attr) }
        assertReadOnly { root.removeAttributeNode(attr) }
        assertReadOnly { root.setAttributeNodeNS(attr) }
        assertReadOnly { root.setIdAttribute("name", true) }
        assertReadOnly { root.setIdAttributeNS("urn:x", "name", true) }
        assertReadOnly { root.setIdAttributeNode(attr, true) }
        assertReadOnly { root.insertBefore(root, root) }
        assertReadOnly { root.replaceChild(root, root) }
        assertReadOnly { root.removeChild(root) }
        assertReadOnly { root.appendChild(root) }
        assertReadOnly { root.setNodeValue("value") }
        assertReadOnly { root.setTextContent("value") }
        assertReadOnly { root.setPrefix("p") }
    }

    @Test
    fun elementMutationMethodsThrowReadOnlyDomException() {
        val cu = parse("public class A {}")
        val document = JPDocument(cu)
        val root = document.documentElement
        val element = declarationElement(document)
        val attr = element.getAttributeNode("isInterface")!!
        val pseudoAttr = element.getAttributeNode("PUBLIC")!!

        assertReadOnly { element.setAttribute("name", "value") }
        assertReadOnly { element.removeAttribute("name") }
        assertReadOnly { element.setAttributeNS("urn:x", "x:name", "value") }
        assertReadOnly { element.removeAttributeNS("urn:x", "name") }
        assertReadOnly { element.setAttributeNode(attr) }
        assertReadOnly { element.removeAttributeNode(attr) }
        assertReadOnly { element.setAttributeNodeNS(pseudoAttr) }
        assertReadOnly { element.setIdAttribute("name", true) }
        assertReadOnly { element.setIdAttributeNS("urn:x", "name", true) }
        assertReadOnly { element.setIdAttributeNode(attr, true) }
        assertReadOnly { element.insertBefore(root, root) }
        assertReadOnly { element.replaceChild(root, root) }
        assertReadOnly { element.removeChild(root) }
        assertReadOnly { element.appendChild(root) }
        assertReadOnly { element.setNodeValue("value") }
        assertReadOnly { element.setTextContent("value") }
        assertReadOnly { element.setPrefix("p") }
    }

    @Test
    fun attributeMutationMethodsThrowReadOnlyDomException() {
        val cu = parse("public class A {}")
        val document = JPDocument(cu)
        val root = document.documentElement
        val element = declarationElement(document)
        val attrs = listOf(
            element.getAttributeNode("isInterface")!!,
            element.getAttributeNode("PUBLIC")!!,
        )

        for (attr in attrs) {
            assertReadOnly { attr.setValue("value") }
            assertReadOnly { attr.setNodeValue("value") }
            assertReadOnly { attr.setTextContent("value") }
            assertReadOnly { attr.insertBefore(root, root) }
            assertReadOnly { attr.replaceChild(root, root) }
            assertReadOnly { attr.removeChild(root) }
            assertReadOnly { attr.appendChild(root) }
            assertReadOnly { attr.setPrefix("p") }
        }
    }

    @Test
    fun pseudoAttributeHelperMatchesSubclassesAndPassesNonNullOwner() {
        val owners = mutableListOf<Element>()
        val provider = object : PseudoAttributeHelper<AstNode>(AstNode::class.java) {
            override fun attributes(node: AstNode, owner: Element): Collection<JPAttrPseudo> {
                owners.add(owner)
                return listOf(JPAttrPseudo("custom", { node.metaModel.typeName }, owner))
            }
        }
        val document = JPDocument(parse("class A {}"))
        val unit = unitOf(document)

        val attributes = provider.attributeForNode(unit.astNode, unit)

        assertEquals(1, attributes.size)
        assertEquals("custom", attributes.single().name)
        assertEquals("CompilationUnit", attributes.single().value)
        assertSame(unit, attributes.single().ownerElement)
        assertSame(unit, owners.single())
    }

    @Test
    fun multiCompilationUnitRootLinksSiblingsCorrectly() {
        val firstCu = parse("class A {}")
        val secondCu = parse("class B {}")
        val document = JPDocument(firstCu)
        val root = JPRootElement(listOf(firstCu, secondCu), document)

        assertEquals(2, root.childNodes.length)
        val first = root.childNodes.item(0) as JPElement
        val second = root.childNodes.item(1) as JPElement
        assertSame(firstCu, first.astNode)
        assertSame(secondCu, second.astNode)
        assertSame(root, first.parentNode)
        assertSame(root, second.parentNode)
        assertSame(document, first.ownerDocument)
        assertSame(document, second.ownerDocument)
        assertNull(first.previousSibling)
        assertSame(second, first.nextSibling)
        assertSame(first, second.previousSibling)
        assertNull(second.nextSibling)
    }

    @Test
    fun emptyRootReturnsNullForFirstAndLastChild() {
        val cu = parse("class A {}")
        val root = JPRootElement(emptyList(), JPDocument(cu))

        assertEquals(0, root.childNodes.length)
        assertFalse(root.hasChildNodes())
        assertNull(root.firstChild)
        assertNull(root.lastChild)
    }

    @Test
    fun getPropertyReturnsNullWhenThePropertyDoesNotExist() {
        val document = JPDocument(parse("class A {}"))
        val element = declarationElement(document)

        assertNotNull(element.getProperty("isInterface"))
        assertNull(element.getProperty("doesNotExist"))
    }
}
