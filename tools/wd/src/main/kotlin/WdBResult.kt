/* This file is part of jmltoolkit project - https://github.com/jmltoolkit
 * jmltk is licensed under the Lesser GNU General Public License Version 2 and Apache License
 * SPDX-License-Identifier: LGPL-3.0-or-later Apache-2.0
 */
package io.github.jmltoolkit.wd

/**
 * Three-state classification of a well-definedness check:
 * [WELL_DEFINED], [NOT_WELL_DEFINED], or [UNKNOWN] when the solver could not
 * decide (timeout, error, missing solver, unsupported construct or parse
 * failure).
 *
 * Example:
 * ```
 * val result = WdFacade.check("x / 2")
 * when (result.wellDefinedness) {
 *     WellDefinedness.WELL_DEFINED -> println("ok")
 *     WellDefinedness.NOT_WELL_DEFINED -> println("counterexample")
 *     WellDefinedness.UNKNOWN -> println(result.diagnostics)
 * }
 * ```
 */
enum class WellDefinedness {
    WELL_DEFINED,
    NOT_WELL_DEFINED,
    UNKNOWN
}

/**
 * Structured result of [WdFacade.check].
 *
 * Example:
 * ```
 * val result = WdFacade.check("x / 0")
 * val status: WellDefinedness = result.wellDefinedness
 * val errors: List<String> = result.diagnostics
 * ```
 *
 * @property wellDefinedness the three-state classification
 * @property diagnostics human-readable reasons when the answer is [WellDefinedness.UNKNOWN]
 */
data class WdResult(
    val wellDefinedness: WellDefinedness,
    val diagnostics: List<String> = emptyList()
) {
    /** Alias of [wellDefinedness] for callers using "status" terminology. */
    val status: WellDefinedness
        get() = wellDefinedness

    /** `true` only when the solver proved the expression well-defined. */
    val isWellDefined: Boolean
        get() = wellDefinedness == WellDefinedness.WELL_DEFINED

    /** `true` when the solver found a counterexample to well-definedness. */
    val isNotWellDefined: Boolean
        get() = wellDefinedness == WellDefinedness.NOT_WELL_DEFINED

    /** `true` when the check could not be decided. */
    val isUnknown: Boolean
        get() = wellDefinedness == WellDefinedness.UNKNOWN

    companion object {
        /** A proven well-defined result without diagnostics. */
        fun wellDefined(): WdResult = WdResult(WellDefinedness.WELL_DEFINED)

        /** A proven counterexample result without diagnostics. */
        fun notWellDefined(): WdResult = WdResult(WellDefinedness.NOT_WELL_DEFINED)

        /** An undecided result carrying [diagnostics]. */
        fun unknown(vararg diagnostics: String): WdResult =
            WdResult(WellDefinedness.UNKNOWN, diagnostics.toList())

        /** An undecided result carrying [diagnostics]. */
        fun unknown(diagnostics: List<String>): WdResult =
            WdResult(WellDefinedness.UNKNOWN, diagnostics.toList())
    }
}

/**
 * Thrown by the boolean convenience methods ([WdFacade.isWellDefined]) when the
 * check is [WellDefinedness.UNKNOWN] (solver error, timeout, missing Z3,
 * parse failure or unsupported construct).
 *
 * Example:
 * ```
 * try {
 *     WdFacade.isWellDefined("x / 2")
 * } catch (e: WdCheckException) {
 *     println(e.result.diagnostics)
 * }
 * ```
 *
 * @property result the structured undecided result with diagnostics
 */
class WdCheckException(message: String, val result: WdResult) : IllegalStateException(message)
