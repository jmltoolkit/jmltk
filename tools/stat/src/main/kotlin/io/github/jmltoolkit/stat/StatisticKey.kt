/* This file is part of jmltoolkit project - https://github.com/jmltoolkit
 * jmltk is licensed under the Lesser GNU General Public License Version 2 and Apache License
 * SPDX-License-Identifier: LGPL-3.0-or-later Apache-2.0
 */
package io.github.jmltoolkit.stat

import com.github.javaparser.ast.Modifier
import com.github.javaparser.ast.expr.SimpleName
import com.github.javaparser.ast.jml.clauses.JmlClauseKeyword
import java.util.Collections
import java.util.Locale
import java.util.TreeMap
import kotlin.math.max

/**
 * Registry of all statistic keys, including parameterized keys such as `LEMMA_<name>` and
 * `MODIFIER_<name>`.
 *
 * Built-in keys are registered eagerly when this object is initialized, so a fresh
 * `Statistics()["TOTAL_METHODS"]` returns the key's default value even before the corresponding
 * `StatisticKey` object has been referenced. Lookups normalize case and JML backslashes via
 * [normalize], e.g. `Statistics()["spec_lines"]` and `Statistics()["\\requires"]` resolve to their
 * built-in keys. The registry is synchronized and [keys] exposes an immutable snapshot.
 */
object StatisticKeys {
    private val lock = Any()
    private val registry = TreeMap<String, StatisticKey<*>>()

    private val builtInKeys: List<StatisticKey<*>> =
        listOf(
            StatisticKey.TOTALCLASSES,
            StatisticKey.TOTAL_METHODS,
            StatisticKey.TOTAL_FIELDS,
            StatisticKey.SPECIFIED_METHODS,
            StatisticKey.REQUIRES,
            StatisticKey.ASSIGNABLES,
            StatisticKey.INVARIANTS,
            StatisticKey.GHOST_FIELDS,
            StatisticKey.totalModelMethods,
            StatisticKey.pureMethods,
            StatisticKey.helperMethods,
            StatisticKey.totalLemmas,
            StatisticKey.useLemmaCommands,
            StatisticKey.totalQuantifiers,
            StatisticKey.totalElementQuantifiers,
            StatisticKey.CONTRACT_METHOD,
            StatisticKey.CONTRACT_LAMBDA,
            StatisticKey.CONTRACT_STATEMENT,
            StatisticKey.CONTRACT_BLOCK,
            StatisticKey.CONTRACT_LOOP,
            StatisticKey.CONTRACT_LOOPINV,
            StatisticKey.JML_CLAUSE,
            StatisticKey.JML_BODY_DECLARATION,
            StatisticKey.BODY_ACCESSIBLE,
            StatisticKey.LET,
            StatisticKey.SPEC_LINES,
            StatisticKey.SPEC_NODES,
            StatisticKey.SPEC_COMPLEXITY,
            StatisticKey.QUANTIFIER_MAX_DEPTH,
            StatisticKey.QUANTIFIER_ALTERNATIONS,
            StatisticKey.QUANTIFIER_REBINDINGS,
            StatisticKey.POLARITY_FLIPS,
            StatisticKey.REQUIRES_DISJUNCTS,
            StatisticKey.ENSURES_DISJUNCTS,
            StatisticKey.MAX_REQUIRES_DISJUNCTS,
            StatisticKey.MAX_ENSURES_DISJUNCTS,
            StatisticKey.MODEL_METHOD_USAGES,
            StatisticKey.UNUSED_MODEL_METHODS,
        )

    init {
        builtInKeys.forEach(::register)
    }

    /** Immutable snapshot of the currently registered keys by normalized name. */
    val keys: Map<String, StatisticKey<*>>
        get() =
            synchronized(lock) {
                Collections.unmodifiableMap(TreeMap(registry))
            }

    /** Registers [key] under its normalized [StatisticKey.name] once that name has been initialized. */
    fun register(key: StatisticKey<*>) {
        val name = key.name
        if (name.isNullOrEmpty()) return
        synchronized(lock) {
            registry[normalize(name)] = key
        }
    }

    /** Normalizes a statistic name for lookup: removes JML backslashes and uppercases in `Locale.ROOT`. */
    fun normalize(s: String): String = s.replace("\\", "").uppercase(Locale.ROOT)

    /** Finds a registered key by name, applying [normalize]. */
    fun find(s: String): StatisticKey<*>? =
        synchronized(lock) {
            registry[normalize(s)]
        }

    private fun getOrCreate(n: String): StatisticKey<Int> =
        synchronized(lock) {
            val normalized = normalize(n)
            val existing = registry[normalized]
            if (existing is StatisticKey<*>) {
                @Suppress("UNCHECKED_CAST")
                existing as StatisticKey<Int>
            } else {
                val key = StatisticKey.ArbitraryIntSumKey(normalized)
                registry[normalized] = key
                key
            }
        }

    fun jmlClause(kind: JmlClauseKeyword): StatisticKey<Int> = getOrCreate("CLAUSE_$kind")
    fun modifier(keyword: Modifier.Keyword): StatisticKey<Int> = getOrCreate("MODIFIER_$keyword")
    fun classExpr(keyword: SimpleName): StatisticKey<Int> = getOrCreate("CLASS_$keyword")
    fun classExpr(keyword: String): StatisticKey<Int> = getOrCreate("CLASS_$keyword")
    fun lemma(name: String): StatisticKey<Int> = getOrCreate("LEMMA_$name")
    fun behavior(keyword: Any): StatisticKey<Int> = getOrCreate("BEHAVIOR_$keyword")
    fun binder(keyword: Any): StatisticKey<Int> = getOrCreate("BINDER_$keyword")
}

/**
 * A named statistic key with a default value and an aggregation rule.
 *
 * Keys are typed: storing a value through [Statistics.set] must match `T`, e.g.
 * `stats[StatisticKey.SPEC_LINES] = 3` compiles while assigning a `String` is rejected.
 */
sealed class StatisticKey<T : Any>(val defValue: T) {
    open val name: String
        get() = javaClass.simpleName

    override fun toString(): String = name

    /** Combines two present values of this key. */
    abstract fun aggregate(a: T, b: T): T

    /** Formats a value for text/CSV/JSON row cells. */
    abstract fun toString(a: T): String

    /** Returns the value after incrementing it by one. */
    abstract fun inc(any: T): T

    /** Formats an untyped output value (used when rendering a `StatisticKey<*>` lookup). */
    @Suppress("UNCHECKED_CAST")
    fun format(a: Any): String = toString(a as T)

    @Suppress("UNCHECKED_CAST")
    internal fun aggregateUnchecked(a: Any, b: Any): Any = aggregate(a as T, b as T)

    @Suppress("UNCHECKED_CAST")
    internal fun incUnchecked(a: Any): Any = inc(a as T)

    /** Sum statistic with default `0`. */
    open class IntSumKey : StatisticKey<Int>(0) {
        override fun aggregate(a: Int, b: Int): Int = a + b
        override fun toString(a: Int): String = String.format(Locale.ROOT, "%d", a)
        override fun inc(any: Int): Int = any + 1
    }

    /** Parameterized sum statistic whose name is supplied at creation; registers after its name is set. */
    data class ArbitraryIntSumKey(override val name: String) : IntSumKey() {
        init {
            StatisticKeys.register(this)
        }
    }

    /** Maximum statistic with default `0`. */
    open class IntMaxKey : StatisticKey<Int>(0) {
        override fun aggregate(a: Int, b: Int): Int = max(a, b)
        override fun toString(a: Int): String = String.format(Locale.ROOT, "%d", a)
        override fun inc(any: Int): Int = any + 1
    }

    data object TOTALCLASSES : IntSumKey()
    data object TOTAL_METHODS : IntSumKey()
    data object TOTAL_FIELDS : IntSumKey()
    data object SPECIFIED_METHODS : IntSumKey()
    data object REQUIRES : IntSumKey()
    data object ASSIGNABLES : IntSumKey()
    data object INVARIANTS : IntSumKey()
    data object GHOST_FIELDS : IntSumKey()
    data object totalModelMethods : IntSumKey()
    data object totalPredicates : IntSumKey()
    data object pureMethods : IntSumKey()
    data object helperMethods : IntSumKey()
    data object totalLemmas : IntSumKey()
    data object useLemmaCommands : IntSumKey()
    data object totalQuantifiers : IntSumKey()
    data object totalElementQuantifiers : IntSumKey()
    data object CONTRACT_METHOD : IntSumKey()
    data object CONTRACT_LAMBDA : IntSumKey()
    data object CONTRACT_STATEMENT : IntSumKey()
    data object CONTRACT_BLOCK : IntSumKey()
    data object CONTRACT_LOOP : IntSumKey()
    data object CONTRACT_LOOPINV : IntSumKey()
    data object JML_CLAUSE : IntSumKey()
    data object JML_BODY_DECLARATION : IntSumKey()
    data object BODY_ACCESSIBLE : IntSumKey()
    data object LET : IntSumKey()
    data object SPEC_LINES : IntSumKey()
    data object SPEC_NODES : IntSumKey()
    data object SPEC_COMPLEXITY : IntSumKey()
    data object QUANTIFIER_MAX_DEPTH : IntMaxKey()
    data object QUANTIFIER_ALTERNATIONS : IntSumKey()
    data object QUANTIFIER_REBINDINGS : IntSumKey()
    data object POLARITY_FLIPS : IntSumKey()
    data object REQUIRES_DISJUNCTS : IntSumKey()
    data object ENSURES_DISJUNCTS : IntSumKey()
    data object MAX_REQUIRES_DISJUNCTS : IntMaxKey()
    data object MAX_ENSURES_DISJUNCTS : IntMaxKey()
    data object MODEL_METHOD_USAGES : IntSumKey()
    data object UNUSED_MODEL_METHODS : IntSumKey()
}
