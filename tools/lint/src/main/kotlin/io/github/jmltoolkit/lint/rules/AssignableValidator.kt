/* This file is part of jmltoolkit project - https://github.com/jmltoolkit
 * jmltk is licensed under the Lesser GNU General Public License Version 2 and Apache License
 * SPDX-License-Identifier: LGPL-3.0-or-later Apache-2.0
 */
package io.github.jmltoolkit.lint.rules

import com.github.javaparser.ast.body.FieldDeclaration
import com.github.javaparser.ast.expr.ArrayAccessExpr
import com.github.javaparser.ast.expr.Expression
import com.github.javaparser.ast.expr.FieldAccessExpr
import com.github.javaparser.ast.expr.NameExpr
import com.github.javaparser.ast.expr.ThisExpr
import com.github.javaparser.ast.jml.clauses.JmlClauseKeyword
import com.github.javaparser.ast.jml.clauses.JmlMultiExprClause
import com.github.javaparser.ast.jml.expr.JmlLabelExpr
import com.github.javaparser.ast.visitor.VoidVisitorAdapter
import com.github.javaparser.resolution.declarations.ResolvedValueDeclaration
import io.github.jmltoolkit.lint.LintProblemReporter
import io.github.jmltoolkit.lint.LintRuleVisitor
import org.slf4j.Logger
import org.slf4j.LoggerFactory
import kotlin.jvm.optionals.getOrNull

/**
 * ## Rule: store-ref expressions in an `assignable` clause must denote
 * assignable locations
 *
 * An `assignable` clause defines the frame of a method: the set of locations
 * that the method (and everything it calls) is permitted to assign
 * (JML Reference Manual, chapter on assignable clauses and datagroups). Every
 * location listed there must be assignable according to Java's rules &mdash;
 * a location that Java would never allow to be assigned makes the frame
 * unsatisfiable and the specification meaningless.
 *
 * ### Checked cases
 *
 * For each expression of an `assignable` (or `assignable_redundantly`)
 * clause:
 *
 *  - **Frame literals** &mdash; `\nothing`, `\strictly_nothing` and
 *    `\everything` are accepted as valid store-ref expressions.
 *
 *  - **`this`** &mdash; the reference itself can not be reassigned; only its
 *    fields may be listed (e.g. `this.x` is allowed).
 *
 *  - **Enum constants** &mdash; enum members are final and can never be
 *    assigned.
 *
 *  - **Final fields** &mdash; a `final` field can be assigned exactly once, in
 *    a constructor or initializer, never in the scope of a contract for
 *    arbitrary method executions. Both simple names and qualified field
 *    accesses are checked.
 *
 *  - **Array access to a non-array** &mdash; an indexed store-ref like `a[i]`
 *    (and the wildcard/range forms `a[*]`, `a[0..n]`) is only meaningful if
 *    the named expression has an array type.
 *
 *  - **Other expressions** &mdash; any expression of an unsupported form is
 *    reported; an `assignable` clause expects store-ref expressions (names,
 *    field accesses, array accesses, `\nothing`, `\everything`, `.*` and
 *    `[*]` patterns), not arbitrary value expressions.
 *
 * Resolution failures are caught per expression: an unresolved name is
 * reported as a diagnostic without aborting the remaining clauses or
 * expressions. Unresolvable qualified field accesses are skipped to avoid
 * false positives on valid frames using types the symbol solver does not know.
 *
 * ### Known limitations
 *
 *  - Only `assignable` and `assignable_redundantly` clauses are inspected;
 *    the related frame clauses `modifiable`, `modifies` and `accessible` are
 *    not checked by this rule.
 *  - Ghost locset variables are not tracked; a simple ghost name is treated
 *    as a single location.
 *
 * ### Examples
 *
 * Good:
 * ```java
 * //@ assignable count, cache[*];
 * public void increment() { ... }
 * ```
 *
 * Bad &mdash; locations that can never be assigned:
 * ```java
 * //@ assignable this;          // error: this reference is not re-assignable
 * //@ assignable RED, GREEN;    // error: enum constants are not re-assignable
 * //@ assignable MAX_SIZE;      // error: this variable is final
 * public void touch() { ... }
 * ```
 *
 * Bad &mdash; array access to a non-array:
 * ```java
 * //@ assignable size[i];       // error: 'size' is not an array
 * public void touch(int i) { ... }
 * ```
 *
 * @author Alexander Weigl
 * @version 1 (12/29/21)
 */
class AssignableValidator : LintRuleVisitor() {
    override val visitor: VoidVisitorAdapter<LintProblemReporter>
        get() = object : VoidVisitorAdapter<LintProblemReporter>() {
            override fun visit(n: JmlMultiExprClause, arg: LintProblemReporter) {
                if (n.kind.value === JmlClauseKeyword.ASSIGNABLE ||
                    n.kind.value === JmlClauseKeyword.ASSIGNABLE_REDUNDANTLY
                ) {
                    checkFinalFieldsInAssignableClause(n, arg)
                }
                super.visit(n, arg)
            }
        }

    private fun checkFinalFieldsInAssignableClause(n: JmlMultiExprClause, arg: LintProblemReporter) {
        for (e in n.expression) {
            checkExpression(e, arg)
        }
    }

    private fun checkExpression(e: Expression, arg: LintProblemReporter) {
        when (e) {
            is JmlLabelExpr -> checkExpression(e.expression, arg)
            is ThisExpr -> arg.error(e, "", "", "This reference is not re-assignable!")
            is NameExpr -> checkName(e, arg)
            is FieldAccessExpr -> checkFieldAccess(e, arg)
            is ArrayAccessExpr -> checkArrayAccess(e, arg)
            else -> arg.error(e, "", "", "Strange expression type found: %s", e.metaModel.typeName)
        }
    }

    private fun checkName(e: NameExpr, arg: LintProblemReporter) {
        val name = e.nameAsString
        if (name == "this") {
            arg.error(e, "", "", "This reference is not re-assignable!")
            return
        }
        if (name in FRAME_LITERALS) return

        val value = try {
            e.symbolResolver.resolveDeclaration(e, ResolvedValueDeclaration::class.java)
        } catch (ex: Exception) {
            arg.error(
                e, "", "",
                "The name '%s' in this assignable clause could not be resolved.", name,
            )
            return
        }
        checkResolvedDeclaration(value, e, arg)
    }

    private fun checkFieldAccess(e: FieldAccessExpr, arg: LintProblemReporter) {
        // `o.*` is the wildcard pattern denoting all fields of `o`.
        if (e.nameAsString == "*") return

        val value = try {
            e.symbolResolver.resolveDeclaration(e, ResolvedValueDeclaration::class.java)
        } catch (ex: Exception) {
            LOGGER.debug("Could not resolve field access '{}' in assignable clause", e, ex)
            return
        }
        checkResolvedDeclaration(value, e, arg)
    }

    private fun checkResolvedDeclaration(
        value: ResolvedValueDeclaration,
        at: Expression,
        arg: LintProblemReporter,
    ) {
        if (value.isEnumConstant) {
            arg.error(at, "", "", "Enum constants are not re-assignable!")
        } else if (value.isField) {
            val ast = value.asField().toAst().getOrNull()
            if (ast is FieldDeclaration && ast.isFinal) {
                arg.error(at, "", "", "This variable is final, so cannot be assigned")
            }
        }
    }

    private fun checkArrayAccess(e: ArrayAccessExpr, arg: LintProblemReporter) {
        val rtype = try {
            e.name.calculateResolvedType()
        } catch (ex: Exception) {
            arg.error(
                e, "", "",
                "The array expression '%s' in this assignable clause could not be resolved.",
                e.name.toString(),
            )
            return
        }
        if (!rtype.isArray) {
            arg.error(
                e, "", "",
                "Array access to non-array. Calculated type is %s", rtype.describe(),
            )
        }
    }

    companion object {
        private val LOGGER: Logger = LoggerFactory.getLogger(AssignableValidator::class.java)

        /** JML frame literals that are valid stand-alone store-ref expressions. */
        private val FRAME_LITERALS = setOf("\\nothing", "\\strictly_nothing", "\\everything")
    }
}
