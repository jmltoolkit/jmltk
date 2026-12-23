/* This file is part of jmltoolkit project - https://github.com/jmltoolkit
 * jmltk is licensed under the Lesser GNU General Public License Version 2 and Apache License
 * SPDX-License-Identifier: LGPL-3.0-or-later Apache-2.0
 */
package io.github.jmltoolkit.xpath

import com.github.javaparser.ast.CompilationUnit
import com.github.javaparser.ast.Node
import com.github.javaparser.metamodel.PropertyMetaModel
import org.w3c.dom.*
import java.util.ServiceLoader

/**
 * Factory and adapter helpers creating the read-only W3C DOM view of the JavaParser/JML AST.
 *
 * [attributeProviders] is discovered once through [ServiceLoader] from
 * `META-INF/services/io.github.jmltoolkit.xpath.PseudoAttributeProvider`, so external jars can add
 * pseudo-attributes without changing [JPElement].
 *
 * Example:
 * ```kotlin
 * val document = DocumentFactories.getDocument(cu)
 * val element = DocumentFactories.getElement(cu, document.documentElement)
 * val providers = DocumentFactories.attributeProviders // includes AttribNodeWithName, AttribModifier
 * ```
 */
object DocumentFactories {
    /**
     * Pseudo-attribute providers discovered through [ServiceLoader].
     */
    val attributeProviders by lazy {
        ServiceLoader.load(PseudoAttributeProvider::class.java).toList()
    }

    /**
     * Returns whether [mm] represents a child AST node or node list (mapped to child elements)
     * rather than a scalar attribute.
     *
     * Example:
     * ```kotlin
     * DocumentFactories.isNodeProperty(property) // false for scalar metamodel properties
     * ```
     */
    fun isNodeProperty(mm: PropertyMetaModel): Boolean = mm.isNode || mm.isNodeList

    /**
     * Creates the read-only DOM document wrapping [node] with the synthetic `<project>` root.
     *
     * Example:
     * ```kotlin
     * val document = DocumentFactories.getDocument(cu)
     * ```
     */
    fun getDocument(node: CompilationUnit): Document = JPDocument(node)

    /**
     * Creates a DOM element adapting [it] as a child of [parent].
     *
     * Example:
     * ```kotlin
     * val element = DocumentFactories.getElement(astNode, root)
     * ```
     */
    fun getElement(it: Node, parent: Element): JPElement = JPElement(it, parent)

    /**
     * Wraps [list] as a read-only [NodeList] whose out-of-range [NodeList.item] lookups return
     * `null` instead of throwing.
     *
     * Example:
     * ```kotlin
     * val nodes = DocumentFactories.wrap(listOf(element))
     * val missing = nodes.item(1) // null
     * ```
     */
    fun <T : org.w3c.dom.Node> wrap(list: List<T>): NodeList = object : NodeList {
            override fun item(index: Int): org.w3c.dom.Node? = list.getOrNull(index)

            override fun getLength(): Int = list.size
        }

    /**
     * Wraps the given elements as a read-only [NodeList].
     *
     * Example:
     * ```kotlin
     * val nodes = DocumentFactories.wrap(child)
     * ```
     */
    fun wrap(vararg seq: Element): NodeList = wrap(listOf(*seq))

    /**
     * Returns an empty read-only [NamedNodeMap] representing an element without attributes.
     *
     * Example:
     * ```kotlin
     * val attributes = DocumentFactories.emptyNodeMap()
     * attributes.length // 0
     * ```
     */
    fun emptyNodeMap(): NamedNodeMap = object : NamedNodeMap {
            override fun getNamedItem(name: String): org.w3c.dom.Node? = null

            @Throws(DOMException::class)
            override fun setNamedItem(arg: org.w3c.dom.Node): org.w3c.dom.Node? = readOnlyDom()

            @Throws(DOMException::class)
            override fun removeNamedItem(name: String): org.w3c.dom.Node? = readOnlyDom()

            override fun item(index: Int): org.w3c.dom.Node? = null

            override fun getLength(): Int = 0

            @Throws(DOMException::class)
            override fun getNamedItemNS(namespaceURI: String, localName: String): org.w3c.dom.Node? = null

            @Throws(DOMException::class)
            override fun setNamedItemNS(arg: org.w3c.dom.Node): org.w3c.dom.Node? = readOnlyDom()

            @Throws(DOMException::class)
            override fun removeNamedItemNS(namespaceURI: String, localName: String): org.w3c.dom.Node? = readOnlyDom()
        }

    /**
     * Creates a real read-only attribute backed by [it] on [jpElement].
     *
     * Example:
     * ```kotlin
     * val attr = DocumentFactories.getAttribute(element, propertyMetaModel)
     * ```
     */
    fun getAttribute(jpElement: JPElement, it: PropertyMetaModel): Attr = JPAttr(jpElement, it)

    /**
     * Returns the read-only [NamedNodeMap] of [jpElement]'s real and pseudo-attributes.
     *
     * Out-of-range [NamedNodeMap.item] lookups return `null`; all mutation methods throw a
     * read-only [DOMException].
     *
     * Example:
     * ```kotlin
     * val attributes = DocumentFactories.nodeMap(element)
     * val name = attributes.getNamedItem("name")
     * ```
     */
    fun nodeMap(jpElement: JPElement): NamedNodeMap = object : NamedNodeMap {
            override fun getNamedItem(name: String) =
                jpElement.attributes.firstOrNull { it.name.equals(name) }

            @Throws(DOMException::class)
            override fun setNamedItem(arg: org.w3c.dom.Node): org.w3c.dom.Node? = readOnlyDom()

            @Throws(DOMException::class)
            override fun removeNamedItem(name: String): org.w3c.dom.Node? = readOnlyDom()

            override fun item(index: Int): org.w3c.dom.Node? = jpElement.attributes.getOrNull(index)

            override fun getLength(): Int = jpElement.attributes.size

            @Throws(DOMException::class)
            override fun getNamedItemNS(namespaceURI: String, localName: String): org.w3c.dom.Node? = null

            @Throws(DOMException::class)
            override fun setNamedItemNS(arg: org.w3c.dom.Node): org.w3c.dom.Node? = readOnlyDom()

            @Throws(DOMException::class)
            override fun removeNamedItemNS(namespaceURI: String, localName: String): org.w3c.dom.Node? = readOnlyDom()
        }
}

/**
 * Throws the uniform read-only [DOMException] used by every DOM adapter mutation method.
 */
internal fun readOnlyDom(): Nothing =
    throw DOMException(DOMException.NO_MODIFICATION_ALLOWED_ERR, "read-only")
