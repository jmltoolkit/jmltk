/* This file is part of jmltoolkit project - https://github.com/jmltoolkit
 * jmltk is licensed under the Lesser GNU General Public License Version 2 and Apache License
 * SPDX-License-Identifier: LGPL-3.0-or-later Apache-2.0
 */
package io.github.jmltoolkit.xpath

import com.github.javaparser.ast.Node
import com.github.javaparser.ast.nodeTypes.NodeWithName
import org.w3c.dom.Element

/**
 * Pseudo-attribute provider exposing the name of AST nodes implementing [NodeWithName].
 *
 * For example, an `ImportDeclaration`, `ClassOrInterfaceDeclaration`, `MethodDeclaration` or
 * `VariableDeclarator` gets a `name` pseudo-attribute whose value is [NodeWithName.nameAsString].
 * Nodes without a name receive no `name` attribute.
 *
 * Example:
 * ```kotlin
 * val named = XPathFacade.query(cu, "//ClassOrInterfaceDeclaration[@name='A']")
 * ```
 */
class AttribNodeWithName : PseudoAttributeProvider {
    /**
     * Returns the `name` pseudo-attribute when [node] implements [NodeWithName], and an empty
     * collection otherwise.
     *
     * Example:
     * ```kotlin
     * val attributes = AttribNodeWithName().attributeForNode(importNode, element)
     * ```
     */
    override fun attributeForNode(node: Node, owner: Element): Collection<JPAttrPseudo> {
        if (node is NodeWithName<*>) {
            return setOf(JPAttrPseudo("name", { node.nameAsString }, owner))
        }
        return emptyList()
    }
}
