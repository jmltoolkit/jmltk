/* This file is part of jmltoolkit project - https://github.com/jmltoolkit
 * jmltk is licensed under the Lesser GNU General Public License Version 2 and Apache License
 * SPDX-License-Identifier: LGPL-3.0-or-later Apache-2.0
 */
package io.github.jmltoolkit.wd

import com.github.javaparser.JavaParser
import io.github.jmltoolkit.smt.Z3
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assumptions
import org.junit.jupiter.api.Timeout
import org.junit.jupiter.api.Timeout.ThreadMode
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.CsvFileSource

/**
 * Solver-backed CSV cases: these tests require Z3 and are skipped when the
 * solver binary is not installed. Solver-free coverage lives in
 * [WDVisitorExprTest] and [WDVisitorRegressionTest].
 */
@Timeout(value = 120, threadMode = ThreadMode.SEPARATE_THREAD)
internal class WDExpressionCsvTest {
    private val parser = JavaParser()

    @ParameterizedTest
    @CsvFileSource(resources = ["/wd-expr.csv"], delimiterString = "§")
    fun wellDefinedExpression(expr: String) {
        Assumptions.assumeTrue(Z3.z3Installed(), "z3 is not installed")
        val result = WdFacade.check(parser, expr)
        assertEquals(
            WellDefinedness.WELL_DEFINED,
            result.wellDefinedness,
            "$expr: ${result.diagnostics}"
        )
    }

    @ParameterizedTest
    @CsvFileSource(resources = ["/not-wd-expr.csv"], delimiterString = "§")
    fun notWellDefinedExpression(expr: String) {
        Assumptions.assumeTrue(Z3.z3Installed(), "z3 is not installed")
        val result = WdFacade.check(parser, expr)
        assertEquals(
            WellDefinedness.NOT_WELL_DEFINED,
            result.wellDefinedness,
            "$expr: ${result.diagnostics}"
        )
    }
}
