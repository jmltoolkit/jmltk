/* This file is part of jmltoolkit project - https://github.com/jmltoolkit
 * jmltk is licensed under the Lesser GNU General Public License Version 2 and Apache License
 * SPDX-License-Identifier: LGPL-3.0-or-later Apache-2.0
 */
package io.github.jmltoolkit.xpath

import com.github.javaparser.ast.CompilationUnit
import org.w3c.dom.Document
import org.w3c.dom.Node
import org.w3c.dom.NodeList
import java.io.StringWriter
import javax.xml.transform.OutputKeys
import javax.xml.transform.Source
import javax.xml.transform.TransformerException
import javax.xml.transform.TransformerFactory
import javax.xml.transform.dom.DOMSource
import javax.xml.transform.stream.StreamResult
import javax.xml.xpath.XPathConstants
import javax.xml.xpath.XPathExpression
import javax.xml.xpath.XPathExpressionException
import javax.xml.xpath.XPathFactory

/**
 * Entry point for serializing the JavaParser/JML AST as XML and querying it with XPath.
 *
 * The AST is mapped through [JPDocument]: `<project>` is the synthetic document element, every AST
 * node is an element named after its metamodel type, AST node properties are child elements, and
 * scalar properties plus [PseudoAttributeProvider] values are attributes (for example
 * `//ClassOrInterfaceDeclaration[@PUBLIC='true']`).
 *
 * Example:
 * ```kotlin
 * val nodes = XPathFacade.query(cu, "//ClassOrInterfaceDeclaration")
 * val xml = XPathFacade.printXml(cu)
 * ```
 */
object XPathFacade {
    /**
     * Serializes [n] as an indented XML representation of the adapted DOM document.
     *
     * Example:
     * ```kotlin
     * val xml = XPathFacade.printXml(cu)
     * ```
     */
    @Throws(TransformerException::class)
    fun printXml(n: CompilationUnit): String {
        val xmlDocument: Document = DocumentFactories.getDocument(n)
        val transformerFactory = TransformerFactory.newInstance()
        val transformer = transformerFactory.newTransformer()
        transformer.setOutputProperty(OutputKeys.INDENT, "yes")
        val source: Source = DOMSource(xmlDocument.documentElement)
        val sw = StringWriter()
        val result = StreamResult(sw)
        transformer.transform(source, result)
        return sw.buffer.toString()
    }

    /**
     * Evaluates [expression] as an XPath node-set against the DOM document of [node] and returns
     * the matched DOM nodes (elements, attributes, or the synthetic root) without printing them.
     *
     * Throws [XPathExpressionException] when [expression] is blank or syntactically invalid.
     *
     * Example:
     * ```kotlin
     * val classes = XPathFacade.query(cu, "//ClassOrInterfaceDeclaration")
     * val names = XPathFacade.query(cu, "//@name")
     * ```
     */
    @Throws(XPathExpressionException::class)
    fun query(node: CompilationUnit, expression: String): List<Node> {
        val document: Document = DocumentFactories.getDocument(node)
        val result = compile(expression).evaluate(document, XPathConstants.NODESET) as NodeList
        return (0 until result.length).map { index -> requireNotNull(result.item(index)) }
    }

    /**
     * Evaluates [expression] as an XPath string against the DOM document of [node].
     *
     * Throws [XPathExpressionException] when [expression] is blank or invalid.
     *
     * Example:
     * ```kotlin
     * val name = XPathFacade.queryString(cu, "//ClassOrInterfaceDeclaration/@name")
     * ```
     */
    @Throws(XPathExpressionException::class)
    fun queryString(node: CompilationUnit, expression: String): String {
        val document: Document = DocumentFactories.getDocument(node)
        return compile(expression).evaluate(document, XPathConstants.STRING) as String
    }

    /**
     * Evaluates [expression] as an XPath boolean against the DOM document of [node].
     *
     * Throws [XPathExpressionException] when [expression] is blank or invalid.
     *
     * Example:
     * ```kotlin
     * val hasClass = XPathFacade.queryBoolean(cu, "count(//ClassOrInterfaceDeclaration) > 0")
     * ```
     */
    @Throws(XPathExpressionException::class)
    fun queryBoolean(node: CompilationUnit, expression: String): Boolean {
        val document: Document = DocumentFactories.getDocument(node)
        return compile(expression).evaluate(document, XPathConstants.BOOLEAN) as Boolean
    }

    /**
     * Evaluates [expression] as an XPath number against the DOM document of [node].
     *
     * Throws [XPathExpressionException] when [expression] is blank or invalid.
     *
     * Example:
     * ```kotlin
     * val count = XPathFacade.queryNumber(cu, "count(//FieldDeclaration)")
     * ```
     */
    @Throws(XPathExpressionException::class)
    fun queryNumber(node: CompilationUnit, expression: String): Double {
        val document: Document = DocumentFactories.getDocument(node)
        return compile(expression).evaluate(document, XPathConstants.NUMBER) as Double
    }

    @Throws(XPathExpressionException::class)
    private fun compile(expression: String): XPathExpression {
        if (expression.isBlank()) {
            throw XPathExpressionException("XPath expression must not be blank")
        }
        return XPathFactory.newInstance().newXPath().compile(expression)
    }
}
