/* This file is part of jmltoolkit project - https://github.com/jmltoolkit
 * jmltk is licensed under the Lesser GNU General Public License Version 2 and Apache License
 * SPDX-License-Identifier: LGPL-3.0-or-later Apache-2.0
 */
package io.github.jmltoolkit.smt

import com.github.javaparser.ast.expr.Expression
import io.github.jmltoolkit.smt.model.SExpr

/**
 * Facade for translating a resolved Java/JML [Expression] into an SMT term.
 *
 * Example:
 * ```
 * val query = SmtQuery()
 * val term = SMTFacade.toSmt(expr, query, useInt = true)
 * query.addAssert(term)
 * query.checkSat()
 * ```
 *
 * The translator uses [query] for symbol declarations and query-scoped fresh
 * names: constants (`declare-const`), field-access functions and array-length
 * functions (`declare-fun`) are declared lazily in [query] on first use, and
 * repeated translations into the same query reuse identical declarations while
 * allocating distinct fresh names. The query therefore carries the complete
 * declaration environment; callers should not declare those symbols separately.
 *
 * This legacy facade wraps [JmlExpr2Smt]; the VCG path uses its own
 * `io.github.jmltoolkit.vcg.ExprTranslator` against an explicit environment.
 * Consolidating both encoders is a tracked follow-up.
 *
 * @author Alexander Weigl
 * @version 1 (07.08.22)
 */
@Deprecated(
    "Legacy symbol-resolution SMT path; new verification code should use the VCG ExprTranslator. " +
        "Consolidation of the two SMT encoders is tracked as follow-up."
)
object SMTFacade {
    /**
     * Translates [expr] into an SMT term, declaring required symbols in [smtLog].
     *
     * @param useInt `true` for the mathematical-integer (`Int`) encoding,
     *   `false` for the bounded bit-vector encoding
     */
    fun toSmt(expr: Expression, smtLog: SmtQuery, useInt: Boolean): SExpr {
        val visitor = JmlExpr2Smt(
            smtLog,
            if (useInt) {
                IntArithmeticTranslator(smtLog)
            } else {
                BitVectorArithmeticTranslator(smtLog)
            }
        )
        val term: SExpr? = expr.accept(visitor, null)
        return term ?: throw UnsupportedFeatureException(
            "Unsupported expression in SMT translation: $expr",
            expr.range.orElse(null)
        )
    }
}
