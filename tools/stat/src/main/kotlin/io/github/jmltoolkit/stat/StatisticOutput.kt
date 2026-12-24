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
import com.github.javaparser.ast.jml.body.JmlMethodDeclaration
import java.io.PrintWriter
import java.util.Locale
import kotlin.math.max

/**
 * Base class for statistic table renderers (text, JSON, CSV, or custom formats).
 *
 * Callers invoke [start], pass results via [run] with the global statistics and parsed compilation
 * units, then invoke [end]. For example:
 * ```
 * val output = StatisticsTxtOutput(PrintWriter(out), setOf("SPEC_LINES"))
 * output.start()
 * output.run(global, units)
 * output.end()
 * ```
 * A [run] resets previously collected rows, so the same output instance can be reused without
 * duplicating state.
 *
 * @author Alexander Weigl
 * @version 1 (12.08.26)
 */
abstract class StatisticOutput(protected val statSelect: Set<String>?) {
    protected var indent = 0

    /** Clears renderer-specific state before a new [run]; subclasses with buffers override this. */
    protected open fun resetState() {}

    /** Reports the aggregate [global] row followed by every compilation unit and declaration. */
    fun run(global: Statistics, cu: List<CompilationUnit>) {
        resetState()
        indent = 0
        reportLine(" ", "TOTAL", global.summary())
        cu.forEach { cu -> report(cu) }
    }

    /** Reports one compilation unit, its types, methods, constructors and nested types. */
    fun report(cu: CompilationUnit) {
        val name = cu.primaryTypeName.orElse(null)
            ?: cu.types.firstOrNull()?.nameAsString
            ?: cu.storage.orElse(null)?.fileName
            ?: "<noname>"
        reportLine("C", name, cu)
        withIndent {
            cu.types.forEach { type -> report(type) }
        }
    }

    protected fun withIndent(function: () -> Unit) {
        indent++
        try {
            function()
        } finally {
            indent--
        }
    }

    /** Reports one type and its constructors, methods (including wrapped model methods), and nested types. */
    fun report(type: TypeDeclaration<*>) {
        reportLine("T", type.nameAsString, type)

        withIndent {
            type.members().filterIsInstance<ConstructorDeclaration>()
                .sortedBy { it.nameAsString + it.signature.toString() }
                .forEach { constr -> report(constr) }

            type.members()
                .flatMap { member ->
                    when (member) {
                        is MethodDeclaration -> listOf(member)
                        is JmlMethodDeclaration -> listOf(member.methodDeclaration)
                        else -> emptyList()
                    }
                }
                .sortedBy { it.nameAsString + it.signature.toString() }
                .forEach { method -> report(method) }

            type.members().filterIsInstance<TypeDeclaration<*>>()
                .sortedBy { it.nameAsString }
                .forEach { constr -> report(constr) }
        }
    }

    private fun report(method: MethodDeclaration) {
        reportLine("c", method.signature.toString(), method)
    }

    private fun report(constr: ConstructorDeclaration) {
        reportLine("c", constr.signature.toString(), constr)
    }

    /** Starts rendering; called once before [run]. */
    abstract fun start()

    /** Finishes rendering; called once after [run]. */
    abstract fun end()

    /** Reports an AST node, using its attached statistics or an empty statistic set. */
    fun reportLine(type: String, repr: String, n: Node) {
        val stat =
            if (n.containsData(DATA_KEY_STATISTICS)) {
                n.getData(DATA_KEY_STATISTICS)
            } else {
                Statistics()
            }
        val summary = stat.summary()
        reportLine(type, repr, summary)
    }

    /** Reports one row with precomputed [summary] statistics. */
    abstract fun reportLine(type: String, repr: String, summary: Statistics)
}

/** Column name for the declaration display name (`TYPE`, `NAME` and metric columns are emitted). */
val NAME = "NAME"

/** Column name for the row kind (`C` compilation unit, `T` type, `c` constructor/method). */
val TYPE = "TYPE"

/** Derived per-row column with `(definitions - unused) * 100 / definitions` when model methods exist. */
const val MODEL_METHOD_USED_SHARE = "MODEL_METHOD_USED_SHARE"

/**
 * One rendered row: row [type] (`C`, `T`, `c`), indented display [name], and statistic [values].
 * For example, a class row may be `StatisticRow("T", " Example", mapOf("SPEC_LINES" to 1))`.
 */
data class StatisticRow(
    val type: String,
    val name: String,
    val values: Map<String, Any>,
)

/**
 * Base class for outputs that buffer [StatisticRow] values (TEXT, JSON, CSV) and apply the optional
 * `--column` selection. Example:
 * ```
 * val out = StatisticsCsvOutput(PrintWriter(writer), setOf("SPEC_LINES"))
 * out.start(); out.run(global, units); out.end()
 * ```
 */
abstract class CollectingStatisticOutput(statSelect: Set<String>?) : StatisticOutput(statSelect) {
    protected val rows = mutableListOf<StatisticRow>()
    protected val allKeys = mutableMapOf<String, Int>()

    override fun resetState() {
        rows.clear()
        allKeys.clear()
    }

    override fun reportLine(type: String, repr: String, summary: Statistics) {
        val values = linkedMapOf<String, Any>()
        summary.data().forEach { (key, value) -> values[key.name] = value }
        val definitions = summary[StatisticKey.totalModelMethods]
        val unused = summary[StatisticKey.UNUSED_MODEL_METHODS]
        if (definitions > 0) {
            values[MODEL_METHOD_USED_SHARE] = (definitions - unused) * 100 / definitions
        }

        rows.add(StatisticRow(type, (" " * indent) + repr, values))
        allKeys[TYPE] = max(allKeys[TYPE] ?: 0, type.length)
        allKeys[NAME] = max(allKeys[NAME] ?: 0, ((" " * indent) + repr).length)
        values.forEach { (key, value) -> allKeys[key] = max(allKeys[key] ?: 0, textValue(key, value).length) }
    }

    protected fun columns(): List<String> {
        val selected =
            allKeys.keys
                .filter { it != NAME && it != TYPE }
                .filter(::selected)
                .sorted()
        return listOf(TYPE, NAME) + selected
    }

    protected fun selected(name: String): Boolean =
        statSelect == null || statSelect.isEmpty() || statSelect.any { it.equals(name, ignoreCase = true) }

    protected fun textValue(key: String, value: Any): String =
        StatisticKeys.find(key)?.format(value) ?: value.toString()

    protected fun jsonValue(value: Any?): String =
        when (value) {
            null -> "null"
            is Number, is Boolean -> value.toString()
            else -> "\"${jsonEscape(value.toString())}\""
        }

    protected fun csvValue(value: Any?): String =
        when (value) {
            null -> ""
            is Number, is Boolean -> value.toString()
            else -> "\"${value.toString().replace("\"", "\"\"")}\""
        }

    protected fun csvHeaderValue(key: String): String =
        if (key.any { it == ',' || it == '"' || it == '\n' || it == '\r' }) {
            "\"" + key.replace("\"", "\"\"") + "\""
        } else {
            key
        }

    private fun jsonEscape(text: String): String =
        buildString {
            for (c in text) {
                when (c) {
                    '"' -> append("\\\"")

                    '\\' -> append("\\\\")

                    '\n' -> append("\\n")

                    '\r' -> append("\\r")

                    '\t' -> append("\\t")

                    else ->
                        if (c < ' ') {
                            append(String.format(Locale.ROOT, "\\u%04x", c.code))
                        } else {
                            append(c)
                        }
                }
            }
        }
}

/**
 * Renders statistics as an aligned plain-text table with one row per declaration. Example:
 * ```
 * val output = StatisticsTxtOutput(PrintWriter(System.out), setOf("SPEC_LINES"))
 * output.start(); output.run(global, units); output.end()
 * ```
 */
class StatisticsTxtOutput(val out: PrintWriter, statSelect: Set<String>?) : CollectingStatisticOutput(statSelect) {
    override fun start() {}

    override fun end() {
        val keys = columns()
        val colSize = keys.map { max(allKeys[it] ?: 0, it.length) + 2 }

        fun renderRow(cells: List<String>): String =
            cells
                .mapIndexed { index, cell ->
                    val width = colSize[index]
                    if (index <= 1) cell.padEnd(width) else cell.padStart(width)
                }
                .joinToString(" | ", prefix = "| ", postfix = " |")

        val sepLine = { c: String ->
            val values =
                colSize.map { it + 2 }.map { c * it }.joinToString("|", prefix = "|", postfix = "|\n") { it }
            out.print(values)
        }

        out.print(renderRow(keys))
        out.print("\n")
        sepLine("=")

        rows.forEach { row ->
            val cells =
                keys.map { key ->
                    when (key) {
                        TYPE -> row.type
                        NAME -> row.name
                        else -> row.values[key]?.let { textValue(key, it) } ?: " "
                    }
                }
            out.print(renderRow(cells))
            out.print("\n")
        }
    }
}

private operator fun String.times(count: Int): String {
    if (count <= 0) return ""
    return buildString { repeat(count) { append(this@times) } }
}
