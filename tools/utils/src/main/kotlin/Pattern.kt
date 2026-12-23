/* This file is part of jmltoolkit project - https://github.com/jmltoolkit
 * jmltk is licensed under the Lesser GNU General Public License Version 2 and Apache License
 * SPDX-License-Identifier: LGPL-3.0-or-later Apache-2.0
 */
package io.github.jmltoolkit.utils

import com.github.javaparser.ast.Node
import com.github.javaparser.ast.NodeList
import com.github.javaparser.ast.visitor.NoCommentEqualsVisitor
import java.util.*

/**
 * Structural AST pattern matcher with named placeholder nodes.
 *
 * Comments on candidate nodes are ignored, and repeated placeholder labels are compared structurally without
 * comments. Example:
 * ```kotlin
 * val condition = NameExpr("condition")
 * val pattern = Pattern(IfStmt(condition, Statement(), Statement()))
 * pattern.addPlaceholder(condition, "cond")
 * val bindings = pattern.match(StaticJavaParser.parseStatement("if (a > 0) return 1; else return 2;"))
 * // bindings?.get("cond")?.toString() == "a > 0"
 * ```
 *
 * @author Alexander Weigl
 * @version 1 (11.10.22)
 */
class Pattern<T : Node?>(private val pattern: T) {
    private val placeholders: MutableMap<Node, String> = IdentityHashMap()

    /** Matches [tree] against the pattern, returning placeholder bindings or `null` when it does not match. */
    fun match(tree: Node?): Map<String, Node>? = match(pattern, tree, HashMap<String, Node>())

    private fun match(pattern: Node?, tree: Node?, map: MutableMap<String, Node>): MutableMap<String, Node>? {
        if (pattern == null && tree == null) {
            return map
        }

        if ((pattern != null) xor (tree != null)) {
            return null
        }

        require(pattern != null)
        require(tree != null)

        var rmap: MutableMap<String, Node>? = map

        if (placeholders.containsKey(pattern)) {
            val key = placeholders.getValue(pattern)
            if (map.containsKey(key) && !NoCommentEqualsVisitor.equals(map.getValue(key), tree)) {
                return null
            } else {
                map[key] = tree
            }
            return map
        }

        if (pattern.javaClass !== tree.javaClass) return null

        for (prop in pattern.metaModel.allPropertyMetaModels) {
            if (prop.name == "comment") continue
            val childPattern = prop.getValue(pattern)
            val childTree = prop.getValue(tree)

            if (prop.isNodeList) {
                val a = childPattern as NodeList<out Node?>
                val b = childTree as NodeList<out Node?>
                if (a.size != b.size) return null

                for (i in 0 until a.size) {
                    rmap = match(a[i], b[i], map)
                    if (rmap == null) {
                        return null
                    }
                }
            } else if (prop.isNode) {
                rmap = match(childPattern as Node?, childTree as Node?, map)
                if (rmap == null) {
                    return null
                }
            } else {
                if (!childPattern.equals(childTree)) return null
            }
        }

        return rmap
    }

    /** Finds the first descendant of [n] (including [n] itself) matching the pattern. */
    fun find(n: Node): Map<String, Node>? {
        val queue: ArrayDeque<Node> = ArrayDeque<Node>()
        queue.add(n)
        while (!queue.isEmpty()) {
            val e: Node = queue.pop()
            val r = match(e)
            if (r != null) {
                return r
            }
            queue.addAll(e.childNodes)
        }
        return null
    }

    /** Marks [placeholder] (a node inside the pattern) to bind under [label]. */
    fun addPlaceholder(placeholder: Node, label: String) {
        placeholders[placeholder] = label
    }
}
