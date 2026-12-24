/* This file is part of jmltoolkit project - https://github.com/jmltoolkit
 * jmltk is licensed under the Lesser GNU General Public License Version 2 and Apache License
 * SPDX-License-Identifier: LGPL-3.0-or-later Apache-2.0
 */
package io.github.jmltoolkit.stat

import com.github.javaparser.JavaToken
import com.github.javaparser.ast.CompilationUnit
import com.github.javaparser.ast.Node
import com.github.javaparser.ast.body.ConstructorDeclaration
import com.github.javaparser.ast.body.FieldDeclaration
import com.github.javaparser.ast.body.MethodDeclaration
import com.github.javaparser.ast.body.TypeDeclaration
import com.github.javaparser.ast.jml.body.JmlClassLevelDeclaration
import com.github.javaparser.ast.jml.body.JmlMethodDeclaration
import com.github.javaparser.ast.jml.clauses.JmlContract
import com.github.javaparser.ast.jml.doc.JmlDoc
import com.github.javaparser.ast.jml.doc.JmlDocType
import com.github.javaparser.ast.jml.stmt.JmlStatement

/**
 * Counts source lines covered by JML comments and attributes every line to a single owner.
 *
 * Comment extents are read from the lexer's JML comment tokens, so the result is independent of
 * `ParserConfiguration.keepJmlDocs`; both line (`//@`) and block JML comments are supported.
 * For example, a block comment containing a class invariant and a method `requires` clause spans
 * three source lines and contributes exactly three lines, attributed to the invariant's type for
 * the invariant line and to the method for the clause and closing delimiter lines.
 * Every line is assigned once using the nearest-owner rule: a line covered by parsed JML nodes is
 * attributed to the owner of the most deeply nested such node, while lines covered only by comment
 * delimiters inherit the owner of the nearest parsed JML node in the same comment (or the nearest
 * declaration for standalone modifier comments). Overlapping comments are merged globally so a
 * source line never counts twice. Owners are the nearest `MethodDeclaration`, constructor,
 * `JmlMethodDeclaration`'s inner method, `TypeDeclaration`, or the `CompilationUnit` for comments
 * outside any declaration.
 */
internal object SpecLinesAnalyzer {
    private val JML_COMMENT_KINDS =
        setOf(
            JavaToken.Kind.JML_LINE_COMMENT.kind,
            JavaToken.Kind.JML_BLOCK_COMMENT.kind,
            JavaToken.Kind.JML_MULTI_LINE_COMMENT.kind,
        )

    private data class Root(
        val node: Node,
        val range: IntRange,
        val owner: Node,
    )

    fun analyze(cu: CompilationUnit): Map<Node, Int> {
        val roots = mutableListOf<Root>()

        fun collect(node: Node) {
            val range = rangeOf(node) ?: return
            val owner = ownerOf(node) ?: return
            roots.add(Root(node, range, owner))
        }

        cu.findAll(JmlContract::class.java).forEach(::collect)
        cu.findAll(JmlClassLevelDeclaration::class.java)
            .filter { it !is JmlMethodDeclaration }
            .forEach(::collect)
        cu.findAll(JmlStatement::class.java)
            .filter { it.findAncestor(JmlStatement::class.java).isEmpty }
            .forEach(::collect)

        val lineOwners = LinkedHashMap<Int, Node>()
        for (commentRange in jmlCommentRanges(cu)) {
            val candidates = roots.filter { overlaps(it.range, commentRange) }
            if (candidates.isNotEmpty()) {
                for (line in commentRange) {
                    val containing = candidates.filter { line in it.range }
                    val chosen =
                        if (containing.isNotEmpty()) {
                            containing.minWith(
                                compareBy<Root>(
                                    { depth(it.owner) },
                                    { it.range.last - it.range.first }
                                )
                            )
                        } else {
                            candidates.minWith(
                                compareBy<Root>(
                                    { distance(line, it.range) },
                                    { depth(it.owner) },
                                    { it.range.last - it.range.first }
                                )
                            )
                        }
                    lineOwners.putIfAbsent(line, chosen.owner)
                }
            } else {
                val owner = docOwner(cu, commentRange) ?: nearestDeclarationOwner(cu, commentRange) ?: cu
                for (line in commentRange) {
                    lineOwners.putIfAbsent(line, owner)
                }
            }
        }

        val result = java.util.IdentityHashMap<Node, Int>()
        lineOwners.values.forEach { owner ->
            result[owner] = (result[owner] ?: 0) + 1
        }
        return result.filterValues { it > 0 }
    }

    private fun jmlCommentRanges(cu: CompilationUnit): List<IntRange> {
        val ranges = mutableListOf<IntRange>()
        val tokenRange = cu.tokenRange.orElse(null)
        tokenRange?.forEach { token ->
            if (token.kind in JML_COMMENT_KINDS) {
                token.range.ifPresent { ranges.add(it.begin.line..it.end.line) }
            }
        }
        if (ranges.isEmpty()) {
            cu.findAll(JmlDoc::class.java).forEach { doc ->
                rangeOf(doc)?.let(ranges::add)
            }
        }
        return ranges
    }

    private fun docOwner(cu: CompilationUnit, commentRange: IntRange): Node? {
        val docs =
            cu.findAll(JmlDoc::class.java).filter { doc ->
                val range = rangeOf(doc) ?: return@filter false
                overlaps(range, commentRange)
            }
        return docs.mapNotNull(::ownerOf)
            .minWithOrNull(compareBy<Node>({ depth(it) }, { ownerRangeLength(it) }))
    }

    private fun nearestDeclarationOwner(cu: CompilationUnit, commentRange: IntRange): Node? {
        val declarations = mutableListOf<Pair<IntRange, Node>>()
        fun add(node: Node, owner: Node?) {
            val range = rangeOf(node) ?: return
            val resolved = owner ?: return
            declarations.add(range to resolved)
        }
        cu.findAll(TypeDeclaration::class.java).filter { it !is JmlDocType }.forEach { add(it, it) }
        cu.findAll(MethodDeclaration::class.java).forEach { add(it, it) }
        cu.findAll(ConstructorDeclaration::class.java).forEach { add(it, it) }
        cu.findAll(FieldDeclaration::class.java).forEach { add(it, ownerOf(it)) }
        return declarations.minWithOrNull(
            compareBy<Pair<IntRange, Node>>(
                { distance(it.first, commentRange) },
                { depth(it.second) },
                { it.first.last - it.first.first }
            )
        )?.second
    }

    private fun overlaps(a: IntRange, b: IntRange): Boolean = a.first <= b.last && b.first <= a.last

    private fun distance(line: Int, range: IntRange): Int =
        when {
            line < range.first -> range.first - line
            line > range.last -> line - range.last
            else -> 0
        }

    private fun distance(a: IntRange, b: IntRange): Int =
        when {
            a.last < b.first -> b.first - a.last
            b.last < a.first -> a.first - b.last
            else -> 0
        }

    private fun rangeOf(node: Node): IntRange? =
        node.range.map { it.begin.line..it.end.line }.orElse(null)

    private fun depth(node: Node): Int {
        var depth = 0
        var current: Node? = node
        while (current != null) {
            depth++
            current = current.parentNode.orElse(null)
        }
        return depth
    }

    private fun ownerRangeLength(owner: Node): Int {
        val range = rangeOf(owner) ?: return Int.MAX_VALUE
        return range.last - range.first
    }

    private fun ownerOf(node: Node): Node? {
        var current: Node? = node
        while (current != null) {
            when (current) {
                is MethodDeclaration -> return current
                is ConstructorDeclaration -> return current
                is JmlMethodDeclaration -> return current.methodDeclaration
                is JmlDocType -> {}
                is TypeDeclaration<*> -> return current
                is CompilationUnit -> return current
            }
            current = current.parentNode.orElse(null)
        }
        return null
    }
}
