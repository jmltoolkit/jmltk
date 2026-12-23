/* This file is part of jmltoolkit project - https://github.com/jmltoolkit
 * jmltk is licensed under the Lesser GNU General Public License Version 2 and Apache License
 * SPDX-License-Identifier: LGPL-3.0-or-later Apache-2.0
 */
package io.github.jmltoolkit.xpath

import com.github.javaparser.metamodel.PropertyMetaModel
import org.w3c.dom.*

/**
 * Read-only DOM attribute backed by a JavaParser [PropertyMetaModel] of an AST node.
 *
 * The attribute's name is the metamodel property name and its value is the property's value on the
 * owning element's AST node. Per the DOM specification it is an [Node.ATTRIBUTE_NODE] with a null
 * parent, the owning element as `ownerElement`, and the owning element's document as
 * `ownerDocument`.
 *
 * Example:
 * ```kotlin
 * val attr = element.getAttributeNode("isInterface") // value "false" or "true"
 * ```
 */
internal class JPAttr(element: JPElement, metaModel: PropertyMetaModel) : Attr {
    private val attr: PropertyMetaModel = metaModel
    private val parent: JPElement = element

    override fun getName(): String = attr.name

    override fun getSpecified(): Boolean = true

    override fun getValue(): String = attr.getValue(parent.astNode).toString()

    @Throws(DOMException::class)
    override fun setValue(value: String): Unit = throw DOMException(0.toShort(), "read-only")

    override fun getOwnerElement(): Element = parent

    override fun getSchemaTypeInfo(): TypeInfo? = null

    override fun isId(): Boolean = false

    override fun getNodeName(): String = name

    @Throws(DOMException::class)
    override fun getNodeValue(): String = attr.getValue(parent.astNode).toString()

    @Throws(DOMException::class)
    override fun setNodeValue(nodeValue: String): Unit = throw DOMException(DOMException.NOT_SUPPORTED_ERR, "")

    override fun getNodeType(): Short = Node.ATTRIBUTE_NODE

    override fun getParentNode(): Node? = null

    override fun getChildNodes(): NodeList = DocumentFactories.wrap()

    override fun getFirstChild(): Node? = null

    override fun getLastChild(): Node? = null

    override fun getPreviousSibling(): Node? = null

    override fun getNextSibling(): Node? = null

    override fun getAttributes(): NamedNodeMap? = null

    override fun getOwnerDocument(): Document? = parent.ownerDocument

    @Throws(DOMException::class)
    override fun insertBefore(newChild: Node, refChild: Node): Node? = null

    @Throws(DOMException::class)
    override fun replaceChild(newChild: Node, oldChild: Node): Node? = null

    @Throws(DOMException::class)
    override fun removeChild(oldChild: Node): Node? = null

    @Throws(DOMException::class)
    override fun appendChild(newChild: Node): Node? = null

    override fun hasChildNodes(): Boolean = false

    override fun cloneNode(deep: Boolean): Node? = null

    override fun normalize() {
    }

    override fun isSupported(feature: String, version: String): Boolean = false

    override fun getNamespaceURI(): String? = null

    override fun getPrefix(): String? = null

    @Throws(DOMException::class)
    override fun setPrefix(prefix: String) {
    }

    override fun getLocalName(): String? = null

    override fun hasAttributes(): Boolean = false

    override fun getBaseURI(): String? = null

    @Throws(DOMException::class)
    override fun compareDocumentPosition(other: Node): Short = 0

    @Throws(DOMException::class)
    override fun getTextContent(): String = value

    @Throws(DOMException::class)
    override fun setTextContent(textContent: String): Unit = throw DOMException(DOMException.NOT_SUPPORTED_ERR, "")

    override fun isSameNode(other: Node): Boolean = this === other

    override fun lookupPrefix(namespaceURI: String): String? = null

    override fun isDefaultNamespace(namespaceURI: String): Boolean = false

    override fun lookupNamespaceURI(prefix: String): String? = null

    override fun isEqualNode(arg: Node): Boolean = false

    override fun getFeature(feature: String, version: String): Any? = null

    override fun setUserData(key: String, data: Any, handler: UserDataHandler): Any? = null

    override fun getUserData(key: String): Any? = null
}
