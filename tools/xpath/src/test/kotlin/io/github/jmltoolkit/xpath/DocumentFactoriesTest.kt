/* This file is part of jmltoolkit project - https://github.com/jmltoolkit
 * jmltk is licensed under the Lesser GNU General Public License Version 2 and Apache License
 * SPDX-License-Identifier: LGPL-3.0-or-later Apache-2.0
 */
package io.github.jmltoolkit.xpath

import com.github.javaparser.JavaParser
import com.github.javaparser.ast.CompilationUnit
import com.github.javaparser.ast.Modifier.DefaultKeyword
import com.github.javaparser.ast.Node
import com.github.javaparser.ast.expr.SimpleName
import com.github.javaparser.metamodel.JavaParserMetaModel
import com.github.javaparser.metamodel.PropertyMetaModel
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertSame
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.w3c.dom.Element
import java.util.Optional

class DocumentFactoriesTest {
    private val parser = JavaParser()

    private fun parse(source: String): CompilationUnit = parser.parse(source).result.orElseThrow()

    private fun unitOf(document: JPDocument): JPElement =
        document.documentElement.childNodes.item(0) as JPElement

    @Test
    fun blankAndWhitespaceAttributeNamesAndValuesAreHandled() {
        val document = JPDocument(parse("class A {}"))
        val element = DocumentFactories.getElement(SimpleName(" \t "), document.documentElement)

        assertEquals(" \t ", element.getAttribute("identifier"))
        assertFalse(element.hasAttribute(""))
        assertFalse(element.hasAttribute("   "))
        assertEquals("", element.getAttribute(""))
        assertEquals("", element.getAttribute("   "))
    }

    @Test
    fun nullPropertyValuesStringifyToEmptyString() {
        val element = DocumentFactories.getElement(SimpleName("A"), JPDocument(parse("class A {}")).documentElement)
        val nullMeta = object : PropertyMetaModel(
            JavaParserMetaModel.simpleNameMetaModel,
            "identifier",
            String::class.java,
            Optional.empty(),
            false,
            false,
            false,
            false,
        ) {
            override fun getValue(node: Node): Any? = null
        }

        val attr = DocumentFactories.getAttribute(element, nullMeta)

        assertEquals("", attr.value)
        assertEquals("", attr.nodeValue)
        assertEquals("", attr.textContent)
    }

    @Test
    fun modifierPseudoAttributesAreAlwaysPresentAndRequireValuePredicates() {
        val cu = parse("public class A {} class B {}")
        val classes = unitOf(JPDocument(cu)).children
            .filter { it.tagName == "ClassOrInterfaceDeclaration" }
        assertEquals(2, classes.size)

        for (element in classes) {
            for (keyword in DefaultKeyword.entries) {
                assertTrue(element.hasAttribute(keyword.name), "missing modifier attribute ${keyword.name}")
                val value = element.getAttribute(keyword.name)
                assertTrue(value == "true" || value == "false", "unexpected modifier value '$value'")
            }
        }
        assertEquals("true", classes[0].getAttribute("PUBLIC"))
        assertEquals("false", classes[1].getAttribute("PUBLIC"))

        assertThat(XPathFacade.query(cu, "//ClassOrInterfaceDeclaration[@PUBLIC='true']")).hasSize(1)
        assertThat(XPathFacade.query(cu, "//ClassOrInterfaceDeclaration[@PUBLIC]")).hasSize(2)
    }

    @Test
    fun documentFactoriesDiscoversPseudoAttributeProvidersThroughServiceLoader() {
        val providers = DocumentFactories.attributeProviders

        assertTrue(providers.any { it is AttribNodeWithName })
        assertTrue(providers.any { it is AttribModifier })
    }

    @Test
    fun pseudoAttributeProviderExtensionSuppliesAttributesForNodes() {
        val provider = object : PseudoAttributeProvider {
            override fun attributeForNode(node: Node, owner: Element): Collection<JPAttrPseudo> =
                listOf(JPAttrPseudo("kind", { node.metaModel.typeName }, owner))
        }
        val document = JPDocument(parse("class A {}"))
        val declaration = unitOf(document).children.first { it.tagName == "ClassOrInterfaceDeclaration" }

        val attributes = provider.attributeForNode(declaration.astNode, declaration)

        val attribute = attributes.single()
        assertEquals("kind", attribute.name)
        assertEquals("ClassOrInterfaceDeclaration", attribute.value)
        assertSame(declaration, attribute.ownerElement)
        assertSame(document, attribute.ownerDocument)
    }
}
