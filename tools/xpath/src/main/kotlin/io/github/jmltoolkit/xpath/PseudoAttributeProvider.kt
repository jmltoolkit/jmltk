/* This file is part of jmltoolkit project - https://github.com/jmltoolkit
 * jmltk is licensed under the Lesser GNU General Public License Version 2 and Apache License
 * SPDX-License-Identifier: LGPL-3.0-or-later Apache-2.0
 */
package io.github.jmltoolkit.xpath

import com.github.javaparser.ast.Node
import org.w3c.dom.Element

/**
 * Extension point adding synthetic pseudo-attributes to AST-backed DOM elements.
 *
 * Implementations are discovered once via [java.util.ServiceLoader] from
 * `META-INF/services/io.github.jmltoolkit.xpath.PseudoAttributeProvider` (see
 * [DocumentFactories.attributeProviders]) and contribute [JPAttrPseudo] instances owned by the DOM
 * [Element] wrapping [Node].
 *
 * Example:
 * ```kotlin
 * object NodeKindProvider : PseudoAttributeProvider {
 *     override fun attributeForNode(node: Node, owner: Element) =
 *         listOf(JPAttrPseudo("kind", { node.metaModel.typeName }, owner))
 * }
 * ```
 */
interface PseudoAttributeProvider {
    /**
     * Returns the pseudo-attributes contributed for [node] with [owner] as their DOM element.
     *
     * Example:
     * ```kotlin
     * val attributes = provider.attributeForNode(astNode, element)
     * ```
     */
    fun attributeForNode(node: Node, owner: Element): Collection<JPAttrPseudo>
}
