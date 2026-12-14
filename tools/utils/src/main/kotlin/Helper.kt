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
 * @author Alexander Weigl
 * @version 1 (11.02.23)
 */
object Helper {
    inline fun <reified T : Node> CompilationUnit.findAll(noinline pred: (T) -> Boolean): List<T> = this.findAll<T>(T::class.java, pred)

    fun Range.contains(n: Node): Boolean = n.range.getOrNull()?.let { contains(it) } ?: false

    fun <T : Node?> findAndApply(clazz: Class<T>, node: Node, fn: Function<T, Node>): Node {
        if (clazz.isAssignableFrom(node.javaClass)) {
            return fn.apply(node as T)
        }

        val queue: Queue<Node> = ArrayDeque<Node>(1024)
        queue.add(node)

        while (!queue.isEmpty()) {
            val n: Node = queue.poll()
            if (clazz.isAssignableFrom(n.javaClass)) {
                val other: Node = fn.apply(n as T)
                if (other !== n) {
                    n.replace(other)
                    queue.addAll(other.childNodes)
                } else {
                    queue.addAll(n.childNodes)
                }
            } else {
                // traverse
                queue.addAll(n.childNodes)
            }
        }

        return node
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
