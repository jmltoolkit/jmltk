/* This file is part of jmltoolkit project - https://github.com/jmltoolkit
 * jmltk is licensed under the Lesser GNU General Public License Version 2 and Apache License
 * SPDX-License-Identifier: LGPL-3.0-or-later Apache-2.0
 */
package io.github.jmltoolkit.xpath

import com.github.javaparser.ast.Node
import org.w3c.dom.Element

/**
 * Convenience base class for [PseudoAttributeProvider]s matching an AST node class or any of its
 * subclasses.
 *
 * [clazz] is tested with [Class.isInstance], so registering a base class such as `Node` or
 * `TypeDeclaration` covers all derived AST nodes as well. The non-null owning [Element] is passed
 * through to [attributes].
 *
 * Example:
 * ```kotlin
 * object PublicNames : PseudoAttributeHelper<Node>(Node::class.java) {
 *     override fun attributes(node: Node, owner: Element) =
 *         listOf(JPAttrPseudo("tag", { node.metaModel.typeName }, owner))
 * }
 * ```
 */
abstract class PseudoAttributeHelper<T : Node?> protected constructor(private val clazz: Class<T>) : PseudoAttributeProvider {
    /**
     * Delegates to [attributes] when [node] is an instance of [clazz] (including subclasses), and
     * returns an empty collection otherwise.
     *
     * Example:
     * ```kotlin
     * val attributes = provider.attributeForNode(node, element)
     * ```
     */
    @Suppress("UNCHECKED_CAST")
    override fun attributeForNode(node: Node, owner: Element): Collection<JPAttrPseudo> {
        if (clazz.isInstance(node)) {
            return attributes(node as T, owner)
        }
        return listOf()
    }

    /**
     * Computes the pseudo-attributes of [node] owned by [owner].
     *
     * Example:
     * ```kotlin
     * override fun attributes(node: Node, owner: Element) = emptyList<JPAttrPseudo>()
     * ```
     */
    protected abstract fun attributes(node: T, owner: Element): Collection<JPAttrPseudo>
}
