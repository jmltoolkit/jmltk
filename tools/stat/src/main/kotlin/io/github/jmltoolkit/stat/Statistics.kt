/* This file is part of jmltoolkit project - https://github.com/jmltoolkit
 * jmltk is licensed under the Lesser GNU General Public License Version 2 and Apache License
 * SPDX-License-Identifier: LGPL-3.0-or-later Apache-2.0
 */
package io.github.jmltoolkit.stat

import com.github.javaparser.ast.Node
import com.github.javaparser.ast.jml.body.JmlClassAccessibleDeclaration
import com.github.javaparser.ast.jml.body.JmlClassExprDeclaration
import com.github.javaparser.ast.jml.clauses.JmlClause
import com.github.javaparser.ast.jml.clauses.JmlClauseKeyword
import com.github.javaparser.ast.jml.clauses.JmlContractBehavior
import com.github.javaparser.ast.jml.expr.JmlQuantifiedExpr
import java.util.IdentityHashMap

/**
 * Collection of statistic key/value pairs for one AST node, plus hierarchical children.
 *
 * Lookups accept either a typed [StatisticKey] or a normalized name:
 * ```
 * val stats = Statistics()
 * stats[StatisticKey.TOTAL_METHODS] = 2
 * val methods: Int = stats[StatisticKey.TOTAL_METHODS]
 * val byName: Any? = stats["total_methods"]
 * ```
 * Missing keys return their key's default value (e.g. `0`), including on a fresh JVM.
 */
data class Statistics(
    private val data: MutableMap<StatisticKey<*>, Any> = IdentityHashMap(),
    val children: MutableList<Statistics> = mutableListOf()
) {
    operator fun get(key: JmlClauseKeyword): Int = get(StatisticKeys.jmlClause(key))

    operator fun get(key: String): Any? {
        val statisticKey = StatisticKeys.find(key) ?: return null
        return raw(statisticKey)
    }

    operator fun <T : Any> get(key: StatisticKey<T>): T {
        @Suppress("UNCHECKED_CAST")
        return raw(key) as T
    }

    operator fun <T : Any> set(key: StatisticKey<T>, value: T) {
        data[key] = value
    }

    private fun raw(key: StatisticKey<*>): Any = data[key] ?: key.defValue

    /** Aggregates two statistic maps, touching only keys present in either operand. */
    operator fun plus(x: Statistics): Statistics {
        val newStat = Statistics()
        val keys = LinkedHashSet<StatisticKey<*>>()
        keys.addAll(data.keys)
        keys.addAll(x.data.keys)
        for (key in keys) {
            val inThis = data.containsKey(key)
            val inOther = x.data.containsKey(key)
            val value =
                when {
                    inThis && inOther -> key.aggregateUnchecked(data[key]!!, x.data[key]!!)
                    inThis -> data[key]!!
                    else -> x.data[key]!!
                }
            newStat.data[key] = value
        }
        return newStat
    }

    /** Creates a child statistic, attaches it to [n] under [DATA_KEY_STATISTICS], and returns it. */
    fun subStat(n: Node): Statistics = Statistics().also {
        this.children.add(it)
        n.setData(DATA_KEY_STATISTICS, it)
    }

    /** Returns an immutable view of the keys explicitly stored on this node. */
    fun data(): Map<StatisticKey<*>, Any> = data.toMap()

    fun inc(key: StatisticKey<*>) {
        data[key] = key.incUnchecked(raw(key))
    }

    fun inc(key: JmlClause) {
        inc(StatisticKeys.jmlClause(key.kind.value))
        inc(StatisticKey.JML_CLAUSE)
    }

    fun inc(n: com.github.javaparser.ast.Modifier) {
        inc(StatisticKeys.modifier(n.keyword))
    }

    /** Returns this node's statistics combined with the summaries of all children. */
    fun summary(): Statistics {
        var copy = this
        for (c in children) {
            copy += c.summary()
        }
        return copy
    }

    fun inc(n: JmlClassExprDeclaration) {
        inc(StatisticKey.JML_BODY_DECLARATION)
        inc(StatisticKeys.classExpr(n.kind.value.jmlSymbol))
    }

    fun inc(n: JmlClassAccessibleDeclaration) {
        inc(StatisticKey.JML_BODY_DECLARATION)
        inc(StatisticKey.BODY_ACCESSIBLE)
    }

    fun inc(binder: JmlQuantifiedExpr.JmlBinder) {
        inc(StatisticKey.totalQuantifiers)
        inc(StatisticKeys.binder(binder.jmlSymbol()))
    }

    fun inc(behavior: JmlContractBehavior) {
        inc(StatisticKeys.behavior(behavior.value.jmlSymbol()))
    }
}
