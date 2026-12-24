/* This file is part of jmltoolkit project - https://github.com/jmltoolkit
 * jmltk is licensed under the Lesser GNU General Public License Version 2 and Apache License
 * SPDX-License-Identifier: LGPL-3.0-or-later Apache-2.0
 */
package io.github.jmltoolkit.smt

import io.github.jmltoolkit.smt.model.SAtom
import io.github.jmltoolkit.smt.model.SExpr
import io.github.jmltoolkit.smt.model.SList
import io.github.jmltoolkit.smt.model.SmtType
import io.github.jmltoolkit.smt.solver.AppendableTo
import java.io.PrintWriter
import java.io.StringWriter
import java.util.function.Consumer

/**
 * An SMT-LIB 2 command script with scoped declarations and query-local fresh
 * name allocation.
 *
 * Example:
 * ```
 * val query = SmtQuery()
 * query.declareConst("x", SmtType.INT)
 * query.addAssert(SmtTermFactory.equality(SmtTermFactory.variable(SmtType.INT, null, "x"), SmtTermFactory.makeInt("0")))
 * query.checkSat()
 * ```
 *
 * Declarations and fresh-name counters belong to the query instance, so
 * translating several expressions into the same [SmtQuery] keeps their names
 * distinct and their declarations deduplicated.
 *
 * @author Alexander Weigl
 * @version 1 (07.08.22)
 */
class SmtQuery : AppendableTo {
    private val commands: MutableList<SExpr> = ArrayList(1024)

    /**
     * Active declaration frames, mirroring the SMT-LIB `push`/`pop` stack.
     * Each frame maps a declared symbol name to the canonical declaration
     * command text (used for duplicate/conflict detection). The initial frame
     * is the root scope and is never popped.
     */
    private val variableStack: MutableList<MutableMap<String, String>> = ArrayList()

    private val freshCounters: MutableMap<String, Int> = HashMap()

    init {
        variableStack.add(HashMap())
    }

    /**
     * Declares a constant [name] of sort [type].
     *
     * @return `true` if the declaration was emitted, `false` if an identical
     *   declaration is already active in this query
     * @throws IllegalArgumentException if [name] is already declared with a
     *   different signature in an active frame
     */
    fun declareConst(name: String, type: SmtType): Boolean {
        val declaration = term.list(
            null, SmtType.COMMAND,
            "declare-const", name, term.type(type)
        )
        return declare(name, declaration)
    }

    /**
     * Declares an uninterpreted function [name] with the given argument sorts
     * and [returnType], e.g. `(declare-fun f (U) Int)`.
     *
     * Example:
     * ```
     * query.declareFun("bv\$length", listOf(SmtType.Array(SmtType.BV32, SmtType.BV32)), SmtType.BV32)
     * ```
     *
     * @return `true` if the declaration was emitted, `false` if an identical
     *   declaration is already active in this query
     * @throws IllegalArgumentException if [name] is already declared with a
     *   different signature in an active frame
     */
    fun declareFun(
        name: String,
        argumentTypes: List<SmtType>,
        returnType: SmtType
    ): Boolean {
        val declaration = term.command(
            "declare-fun",
            term.symbol(name),
            term.list(argumentTypes.map { term.type(it) }),
            term.type(returnType)
        )
        return declare(name, declaration)
    }

    /**
     * Returns whether [name] has an active declaration (constant, function or
     * sort) in this query's current `push`/`pop` scope.
     */
    fun isDeclared(name: String): Boolean = findActiveDeclaration(name) != null

    /**
     * Allocates a fresh symbol name `[prefix]1`, `[prefix]2`, … that is unique
     * for this query.
     */
    fun freshName(prefix: String): String {
        val next = (freshCounters[prefix] ?: 0) + 1
        freshCounters[prefix] = next
        return prefix + next
    }

    private fun declare(name: String, declaration: SExpr): Boolean {
        val canonical = declaration.toString()
        val existing = findActiveDeclaration(name)
        if (existing != null) {
            if (existing == canonical) return false
            throw IllegalArgumentException(
                "Conflicting declaration of '$name': already declared as $existing, attempted $canonical"
            )
        }
        commands.add(declaration)
        currentFrame[name] = canonical
        return true
    }

    private fun findActiveDeclaration(name: String): String? {
        for (i in variableStack.indices.reversed()) {
            variableStack[i][name]?.let { return it }
        }
        return null
    }

    /**
     * Pushes a new declaration frame (`(push)`). Declarations made after this
     * call are removed from the active scope by the matching [pop].
     */
    fun push() {
        variableStack.add(HashMap())
        commands.add(term.command("push"))
    }

    /**
     * Pops the innermost declaration frame (`(pop)`).
     *
     * @throws IllegalStateException when there is no matching [push]
     */
    fun pop() {
        if (variableStack.size <= 1) {
            throw IllegalStateException("pop() without a matching push()")
        }
        variableStack.removeAt(variableStack.size - 1)
        commands.add(term.command("pop"))
    }

    private val currentFrame
        get() = variableStack[variableStack.size - 1]

    override fun appendTo(writer: PrintWriter) {
        for (command in commands) {
            command.appendTo(writer)
            // Bare '\n' (not PrintWriter.println, which writes the platform line
            // separator): serialization must be byte-stable across OSes so that
            // committed `.smt2` goldens match on Windows too (CRLF would drift).
            writer.append('\n')
        }
    }

    fun defineThis() {
        if (declareConst("this", SmtType.JAVA_OBJECT)) {
            addAssert(term.nonNull(term.variable(SmtType.JAVA_OBJECT, null, "this")))
        }
    }

    fun addAssert(nonNull: SExpr) {
        commands.add(term.command("assert", nonNull))
    }

    /**
     * Adds a raw SMT-LIB command, e.g. `set-logic` or `declare-sort`.
     *
     * Declaration commands (`declare-const`, `declare-fun`, `declare-sort`,
     * `define-fun`) are registered in the active frame: an identical repeated
     * declaration is ignored (so lazy declaration helpers do not duplicate
     * declarations emitted by callers through this method), while a
     * conflicting signature is rejected with [IllegalArgumentException].
     */
    fun addCommand(cmd: SExpr) {
        val name = declarationName(cmd)
        if (name != null) {
            val canonical = cmd.toString()
            val existing = findActiveDeclaration(name)
            if (existing != null) {
                if (existing == canonical) return
                throw IllegalArgumentException(
                    "Conflicting declaration of '$name': already declared as $existing, attempted $canonical"
                )
            }
            currentFrame[name] = canonical
        }
        commands.add(cmd)
    }

    private fun declarationName(cmd: SExpr): String? {
        val list = cmd as? SList ?: return null
        if (list.size < 2) return null
        val head = (list.get(0) as? SAtom)?.value ?: return null
        if (head !in DECLARATION_COMMANDS) return null
        return (list.get(1) as? SAtom)?.value
    }

    fun checkSat() {
        commands.add(term.command("check-sat"))
    }

    override fun toString(): String {
        val sw = StringWriter()
        val pw = PrintWriter(sw)
        commands.forEach(
            Consumer { a: SExpr ->
                a.appendTo(pw)
                // see appendTo: '\n' keeps toString() stable on every OS
                pw.append('\n')
            }
        )
        return sw.toString()
    }

    companion object {
        private val term: SmtTermFactory = SmtTermFactory

        private val DECLARATION_COMMANDS =
            setOf("declare-const", "declare-fun", "declare-sort", "define-fun")
    }
}
