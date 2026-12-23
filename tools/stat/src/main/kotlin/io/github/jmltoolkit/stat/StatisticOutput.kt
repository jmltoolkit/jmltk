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
import kotlin.math.max

/**
 * @author Alexander Weigl
 * @version 1 (12.08.26)
 */
abstract class StatisticOutput(protected val statSelect: Set<String>?) {
    protected var indent = 0

    fun run(global: Statistics, cu: List<CompilationUnit>) {
        indent = 0
        reportLine(" ", "TOTAL", global.summary())
        cu.forEach { cu -> report(cu) }
    }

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
        function()
        indent--
    }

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

    abstract fun start()
    abstract fun end()
    fun reportLine(type: String, repr: String, n: Node) {
        val stat = try {
            n.getData(DATA_KEY_STATISTICS)
        } catch (_: IllegalStateException) {
            Statistics()
        }
        val summary = stat.summary()
        reportLine(type, repr, summary)
    }

    abstract fun reportLine(type: String, repr: String, summary: Statistics)
}

val NAME = "NAME"
val TYPE = "TYPE"
const val MODEL_METHOD_USED_SHARE = "MODEL_METHOD_USED_SHARE"

data class StatisticRow(
    val type: String,
    val name: String,
    val values: Map<String, Any>,
)

abstract class CollectingStatisticOutput(statSelect: Set<String>?) : StatisticOutput(statSelect) {
    protected val rows = mutableListOf<StatisticRow>()
    protected val allKeys = mutableMapOf<String, Int>()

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
        StatisticKeys.keys[key]?.toString(value) ?: value.toString()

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

    private fun jsonEscape(text: String): String =
        buildString {
            for (c in text) {
                when (c) {
                    '"' -> append("\\\"")
                    '\\' -> append("\\\\")
                    '\n' -> append("\\n")
                    '\r' -> append("\\r")
                    '\t' -> append("\\t")
                    else -> if (c < ' ') append("\\u%04x".format(c.code)) else append(c)
                }
            }
        }
}

class StatisticsTxtOutput(val out: PrintWriter, statSelect: Set<String>?) : CollectingStatisticOutput(statSelect) {
    override fun start() {}

    override fun end() {
        val keys = columns()
        val colSize = keys.map { max(allKeys[it] ?: 0, it.length) + 2 }
        val format = colSize.mapIndexed { index, i -> if (index <= 1) "%-${i}s" else "%${i}s" }
            .joinToString(" | ", prefix = "| ", postfix = " |\n")

        val sepLine = { c: String ->
            val values =
                colSize.map { it + 2 }.map { c * it }.joinToString("|", prefix = "|", postfix = "|\n") { it }
            out.print(values)
        }

        val values = keys.toTypedArray()
        out.printf(format, *values)
        sepLine("=")

        rows.forEach { row ->
            val cells = keys.map { key ->
                when (key) {
                    TYPE -> row.type
                    NAME -> row.name
                    else -> row.values[key]?.let { textValue(key, it) } ?: " "
                }
            }.toTypedArray()
            out.printf(format, *cells)
        }
    }
}

private operator fun String.times(count: Int): String {
    if (count <= 0) return ""
    return buildString { repeat(count) { append(this@times) } }
}

enum class LineType {
    CU,
    TYPE,
    METHOD,
    CONSTR
}
