/* This file is part of jmltoolkit project - https://github.com/jmltoolkit
 * jmltk is licensed under the Lesser GNU General Public License Version 2 and Apache License
 * SPDX-License-Identifier: LGPL-3.0-or-later Apache-2.0
 */
package io.github.jmltoolkit.stat

import com.github.javaparser.ast.CompilationUnit
import com.github.javaparser.ast.Node
import com.github.javaparser.ast.body.ConstructorDeclaration
import com.github.javaparser.ast.body.MethodDeclaration
import com.github.javaparser.ast.body.TypeDeclaration
import com.github.javaparser.ast.jml.body.JmlClassLevelDeclaration
import com.github.javaparser.ast.jml.body.JmlMethodDeclaration
import com.github.javaparser.ast.jml.clauses.JmlContract
import com.github.javaparser.ast.jml.doc.JmlDoc
import com.github.javaparser.ast.jml.stmt.JmlStatement

/** Counts source lines covered by top-level JML regions and attributes them to owners. */
internal object SpecLinesAnalyzer {
    fun analyze(cu: CompilationUnit): Map<Node, Int> {
        val roots = mutableListOf<Pair<Node, IntRange>>()

        fun collect(node: Node) {
            rangeOf(node)?.let { roots.add(node to it) }
        }

        cu.findAll(JmlContract::class.java).forEach(::collect)
        cu.findAll(JmlClassLevelDeclaration::class.java)
            .filter { it !is JmlMethodDeclaration }
            .forEach(::collect)
        cu.findAll(JmlStatement::class.java)
            .filter { it.findAncestor(JmlStatement::class.java).isEmpty }
            .forEach(::collect)

        // A JmlDoc and a JmlContract often describe the same comment. Extend the
        // overlapping region to cover the full doc comment; standalone docs count too.
        cu.findAll(JmlDoc::class.java).forEach { doc ->
            val range = rangeOf(doc) ?: return@forEach
            val adjusted =
                roots.map { (node, rootRange) ->
                    if (overlaps(range, rootRange)) {
                        node to (minOf(range.first, rootRange.first)..maxOf(range.last, rootRange.last))
                    } else {
                        node to rootRange
                    }
                }
            val hasOverlap = roots.any { overlaps(range, it.second) }
            if (hasOverlap) {
                roots.clear()
                roots.addAll(adjusted)
            } else {
                roots.add(doc to range)
            }
        }

        val ranges = java.util.IdentityHashMap<Node, MutableList<IntRange>>()
        roots.forEach { (node, range) ->
            ownerOf(node)?.let { owner -> ranges.getOrPut(owner) { mutableListOf() }.add(range) }
        }
        val result = java.util.IdentityHashMap<Node, Int>()
        ranges.forEach { (owner, ownerRanges) ->
            result[owner] = merge(ownerRanges).sumOf { it.last - it.first + 1 }
        }
        return result.filterValues { it > 0 }
    }

    private fun overlaps(a: IntRange, b: IntRange): Boolean = a.first <= b.last && b.first <= a.last

    private fun rangeOf(node: Node): IntRange? =
        node.range.map { it.begin.line..it.end.line }.orElse(null)

    private fun ownerOf(node: Node): Node? {
        var current = node.parentNode.orElse(null)
        while (current != null) {
            when (current) {
                is MethodDeclaration -> return current
                is ConstructorDeclaration -> return current
                is JmlMethodDeclaration -> return current.methodDeclaration
                is TypeDeclaration<*> -> return current
                is CompilationUnit -> return current
            }
            current = current.parentNode.orElse(null)
        }
        return null
    }

    private fun merge(ranges: List<IntRange>): List<IntRange> {
        if (ranges.isEmpty()) return emptyList()
        val sorted = ranges.sortedBy { it.first }
        val result = mutableListOf<IntRange>()
        var current = sorted.first()
        for (range in sorted.drop(1)) {
            if (range.first <= current.last + 1) {
                current = current.first..maxOf(current.last, range.last)
            } else {
                result.add(current)
                current = range
            }
        }
        result.add(current)
        return result
    }
}
