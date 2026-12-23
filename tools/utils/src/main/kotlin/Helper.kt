/* This file is part of jmltoolkit project - https://github.com/jmltoolkit
 * jmltk is licensed under the Lesser GNU General Public License Version 2 and Apache License
 * SPDX-License-Identifier: LGPL-3.0-or-later Apache-2.0
 */
package io.github.jmltoolkit.utils

import com.github.javaparser.Range
import com.github.javaparser.ast.CompilationUnit
import com.github.javaparser.ast.Jmlish
import com.github.javaparser.ast.Node
import java.util.*
import java.util.function.Function
import kotlin.jvm.optionals.getOrNull

/**
 * Shared AST traversal and range helpers.
 *
 * @author Alexander Weigl
 * @version 1 (11.02.23)
 */
object Helper {
    inline fun <reified T : Node> CompilationUnit.findAll(noinline pred: (T) -> Boolean): List<T> = this.findAll<T>(T::class.java, pred)

    fun Range.contains(n: Node): Boolean = n.range.getOrNull()?.let { contains(it) } ?: false

    /**
     * Visits [node] and all its descendants breadth-first, applying [fn] to every node assignable to [clazz].
     *
     * The traversal is snapshot-safe: children are queued, so [fn] may freely modify the tree. For a matched node,
     * [fn] is called exactly once. It must return either the same node or a detached replacement; it must not call
     * `replace` on the visited node itself. When the replacement is a different node, [node]'s parent replaces the
     * visited node once (or, for a detached root, the replacement becomes the returned root) and the walk continues
     * into the replacement's children. A replacement that contains the visited node is rejected to avoid creating
     * a cycle; in that case the original subtree is left in place and only its children are visited.
     *
     * Example:
     * ```kotlin
     * val cu = StaticJavaParser.parse("class A { void m() { int old = 1; } }")
     * Helper.findAndApply(NameExpr::class.java, cu) { n ->
     *     if (n.nameAsString == "old") NameExpr("renamed") else n
     * }
     * ```
     *
     * @return the original [node], or the replacement when the root itself was replaced.
     */
    fun <T : Node?> findAndApply(clazz: Class<T>, node: Node, fn: Function<T, Node>): Node {
        val queue: Queue<Node> = ArrayDeque()
        queue.add(node)
        val visited: MutableSet<Node> = Collections.newSetFromMap(IdentityHashMap())
        var result: Node = node

        while (queue.isNotEmpty()) {
            val n = queue.poll()
            if (!visited.add(n)) continue

            if (!clazz.isAssignableFrom(n.javaClass)) {
                queue.addAll(n.childNodes)
                continue
            }

            val replacement = fn.apply(clazz.cast(n))
            if (replacement === n) {
                queue.addAll(n.childNodes)
                continue
            }

            if (isAncestor(replacement, n)) {
                // The callback reparented the visited node into the replacement. Installing it would create a cycle.
                queue.addAll(n.childNodes)
                continue
            }

            val parent = n.parentNode.orElse(null)
            val replaced = if (parent != null) n.replace(replacement) else false
            if (parent == null || replaced) {
                if (n === node) result = replacement
                queue.addAll(replacement.childNodes.filter { it !== n })
            } else {
                // The parent refused the replacement; keep the original subtree and visit only its children.
                queue.addAll(n.childNodes)
            }
        }

        return result
    }

    private fun isAncestor(ancestor: Node, node: Node): Boolean {
        var current = node.parentNode.orElse(null)
        while (current != null) {
            if (current === ancestor) return true
            current = current.parentNode.orElse(null)
        }
        return false
    }

    fun findAllJmlContainers(cu: Node): List<Node> {
        val queue: LinkedList<Node> = LinkedList<Node>()
        queue.add(cu)
        val res: MutableList<Node> = ArrayList<Node>(128)
        while (!queue.isEmpty()) {
            val n: Node = queue.pollLast()
            if (n is Jmlish) {
                res.add(n)
            } else {
                queue.addAll(n.childNodes)
            }
        }
        return res
    }
}
