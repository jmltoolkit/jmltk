/* This file is part of jmltoolkit project - https://github.com/jmltoolkit
 * jmltk is licensed under the Lesser GNU General Public License Version 2 and Apache License
 * SPDX-License-Identifier: LGPL-3.0-or-later Apache-2.0
 */
package io.github.jmltoolkit.xpath

import com.github.javaparser.ast.Modifier.DefaultKeyword
import com.github.javaparser.ast.Node
import com.github.javaparser.ast.nodeTypes.NodeWithModifiers
import org.w3c.dom.Element

/**
 * Pseudo-attribute provider exposing JavaParser [Modifier.DefaultKeyword] modifiers.
 *
 * Every default keyword is exposed as a separate pseudo-attribute whose value is the lowercase
 * string `"true"` or `"false"`, so an attribute is *always present* on nodes implementing
 * [NodeWithModifiers]. XPath queries must therefore use value predicates such as
 * `//ClassOrInterfaceDeclaration[@PUBLIC='true']`; a pure presence test like `[@PUBLIC]` matches
 * every node with modifiers regardless of whether the keyword is actually set.
 *
 * Example:
 * ```kotlin
 * val publicClasses = XPathFacade.query(cu, "//ClassOrInterfaceDeclaration[@PUBLIC='true']")
 * ```
 */
class AttribModifier : PseudoAttributeProvider {
    /**
     * Returns one pseudo-attribute per [DefaultKeyword] value (`"true"`/`"false"`) when [node]
     * implements [NodeWithModifiers], and an empty collection otherwise.
     *
     * Example:
     * ```kotlin
     * val attributes = AttribModifier().attributeForNode(classNode, element)
     * ```
     */
    override fun attributeForNode(node: Node, owner: Element): Collection<JPAttrPseudo> {
        if (node is NodeWithModifiers<*>) {
            return DefaultKeyword.entries
                .map { JPAttrPseudo(it.name, { node.hasModifier(it).toString() }, owner) }
        }
        return emptyList()
    }
}
