/* This file is part of jmltoolkit project - https://github.com/jmltoolkit
 * jmltk is licensed under the Lesser GNU General Public License Version 2 and Apache License
 * SPDX-License-Identifier: LGPL-3.0-or-later Apache-2.0
 */
package io.github.jmltoolkit.wd

import com.github.javaparser.ast.expr.*
import com.github.javaparser.ast.jml.body.JmlClassExprDeclaration
import com.github.javaparser.ast.jml.body.JmlLemmaDeclaration
import com.github.javaparser.ast.jml.clauses.JmlMultiExprClause
import com.github.javaparser.ast.jml.expr.JmlLabelExpr
import com.github.javaparser.ast.jml.expr.JmlLetExpr
import com.github.javaparser.ast.jml.expr.JmlQuantifiedExpr
import com.github.javaparser.ast.jml.expr.JmlQuantifiedVariable
import com.github.javaparser.ast.jml.expr.JmlTypeExpr
import com.github.javaparser.ast.jml.stmt.JmlExpressionStmt
import com.github.javaparser.ast.type.ArrayType
import com.github.javaparser.ast.type.PrimitiveType
import com.github.javaparser.ast.type.Type
import com.github.javaparser.ast.visitor.GenericVisitorAdapter
import com.github.javaparser.ast.visitor.VoidVisitorAdapter
import com.github.javaparser.jml.JmlQuantifierDesugarer
import com.github.javaparser.resolution.types.ResolvedPrimitiveType
import io.github.jmltoolkit.smt.ArithmeticTranslator
import io.github.jmltoolkit.smt.JmlExpr2Smt
import io.github.jmltoolkit.smt.SmtQuery
import io.github.jmltoolkit.smt.SmtTermFactory
import io.github.jmltoolkit.smt.model.SExpr
import io.github.jmltoolkit.smt.model.SmtType
import java.math.BigInteger

/**
 *
 * @author Alexander Weigl
 * @version 1 (14.06.22)
 */
class WDVisitor : VoidVisitorAdapter<Any?>() {
    override fun visit(n: JmlExpressionStmt, arg: Any?) {
        n.expression.accept<Any>(this, arg)
    }
}

class WDVisitorExpr(smtLog: SmtQuery, private val translator: ArithmeticTranslator) : GenericVisitorAdapter<SExpr, Any?>() {
    private val smtFormula: JmlExpr2Smt = JmlExpr2Smt(smtLog, translator)

    override fun visit(n: NameExpr, arg: Any?): SExpr {
        val name = n.nameAsString
        return when (name) {
            "\\result", "\\exception" -> term.makeTrue()
            else -> term.makeTrue()
        }
    }

    override fun visit(n: ArrayAccessExpr, arg: Any?): SExpr = term.and(
            n.name.accept(this, arg),
            n.index.accept(this, arg)
        )

    override fun visit(n: ArrayCreationExpr, arg: Any?): SExpr {
        // TODO
        return n.initializer.get().accept(this, arg)
    }

    override fun visit(n: ArrayInitializerExpr, arg: Any?): SExpr {
        val seq = n.values.map { it.accept(this, arg) }
        return term.and(seq)
    }

    override fun visit(n: AssignExpr, arg: Any?): SExpr = term.makeFalse()

    override fun visit(n: BinaryExpr, arg: Any?): SExpr {
        when (n.operator) {
            BinaryExpr.Operator.IMPLICATION -> {
                val be = BinaryExpr(
                    UnaryExpr(n.left, UnaryExpr.Operator.LOGICAL_COMPLEMENT),
                    n.right, BinaryExpr.Operator.OR
                )
                return be.accept(this, arg)
            }

            BinaryExpr.Operator.DIVIDE, BinaryExpr.Operator.REMAINDER -> {
                val fml = n.right.accept(smtFormula, arg)
                return term.and(
                    n.right.accept(this, arg),
                    n.left.accept(this, arg),
                    term.not(
                        translator.binary(
                            BinaryExpr.Operator.EQUALS,
                            fml, smtFormula.translator.makeInt(BigInteger.ZERO)
                        )
                    )
                )
            }

            else -> return term.and(
                n.right.accept(this, arg),
                n.left.accept(this, arg)
            )
        }
    }

    override fun visit(n: BooleanLiteralExpr, arg: Any?): SExpr = term.makeTrue()

    override fun visit(n: CastExpr, arg: Any?): SExpr {
        // TODO Type-check?
        return n.expression.accept(this, arg)
    }

    override fun visit(n: CharLiteralExpr, arg: Any?): SExpr = term.makeTrue()

    override fun visit(n: ClassExpr, arg: Any?): SExpr = term.makeFalse()

    override fun visit(n: DoubleLiteralExpr, arg: Any?): SExpr = term.makeTrue()

    override fun visit(n: EnclosedExpr, arg: Any?): SExpr = wd(n.inner)

    override fun visit(n: FieldAccessExpr, arg: Any?): SExpr = wd(n.scope)

    override fun visit(n: InstanceOfExpr, arg: Any?): SExpr = n.expression.accept(this, arg)

    override fun visit(n: IntegerLiteralExpr, arg: Any?): SExpr = term.makeTrue()

    override fun visit(n: StringLiteralExpr, arg: Any?): SExpr = term.makeTrue()

    override fun visit(n: SuperExpr, arg: Any?): SExpr = term.makeTrue()

    override fun visit(n: ThisExpr, arg: Any?): SExpr = term.makeTrue()

    override fun visit(n: UnaryExpr, arg: Any?): SExpr = n.expression.accept(this, arg)

    override fun visit(n: LambdaExpr, arg: Any?): SExpr = super.visit(n, arg)

    override fun visit(n: MethodReferenceExpr, arg: Any?): SExpr = super.visit(n, arg)

    override fun visit(n: TypeExpr, arg: Any?): SExpr = super.visit(n, arg)

    override fun visit(n: SwitchExpr, arg: Any?): SExpr = term.and(wd(n.selector))

    override fun visit(n: TextBlockLiteralExpr, arg: Any?): SExpr = term.makeTrue()

    override fun visit(n: RecordPatternExpr, arg: Any?): SExpr = term.makeTrue()

    override fun visit(n: TypePatternExpr, arg: Any?): SExpr = term.makeTrue()

    override fun visit(n: JmlQuantifiedExpr, arg: Any?): SExpr {
        if (JmlQuantifierDesugarer.isElementQuantifier(n)) {
            // Element-domain quantifier: the iterable domain must itself be
            // well-defined (non-null, free of NPEs/division by zero, i.e. pure
            // and evaluated once), and every bound expression (filters and
            // body) must be well-defined.
            val binding = n.variables[0] as JmlQuantifiedVariable
            val domainWd: SExpr = binding.iterable.map { it.accept(this, arg) }.orElse(term.makeTrue())
            return term.and(domainWd, term.and(n.expressions.map { it.accept(this, arg) }))
        }
        // A classic generalized quantifier `(\binder T x; F1; ...; Fn)` treats
        // F1..Fn-1 as conjunctive filters and Fn as the body/value.
        val args: List<SExpr> = n.variables.map { term.binder(binderType(it.type), it.nameAsString) }
        val body: Expression = n.expressions.last()
        val filters: List<Expression> = n.expressions.dropLast(1)
        val bodyWd: SExpr = body.accept(this, arg)
        val bodyValue: SExpr = valueOf(body)

        if (filters.isEmpty()) {
            val wd = term.forall(args, bodyWd)
            return if (JmlQuantifiedExpr.JmlDefaultBinder.CHOOSE == n.binder) {
                term.and(wd, term.exists(args, bodyValue))
            } else {
                wd
            }
        }

        val filterWd: SExpr = term.and(filters.map { it.accept(this, arg) })
        val filterValue: SExpr = term.and(filters.map { valueOf(it) })
        val wd: SExpr = term.and(
            term.forall(args, filterWd),
            term.forall(args, term.impl(filterValue, bodyWd))
        )
        if (JmlQuantifiedExpr.JmlDefaultBinder.CHOOSE == n.binder) {
            return term.and(
                wd,
                term.exists(args, term.and(filterValue, bodyValue))
            )
        }
        return wd
    }

    private fun valueOf(e: Expression): SExpr = e.accept(smtFormula, null)

    private fun wd(e: Expression): SExpr = e.accept(this, null)

    private fun binderType(t: Type): SmtType = try {
        when (t) {
            is PrimitiveType -> translator.getType(ResolvedPrimitiveType.byName(t.type.name))
            is ArrayType -> SmtType.Array(SmtType.INT, binderType(t.elementType))
            else -> SmtType.INT
        }
    } catch (e: Exception) {
        SmtType.INT
    }

    override fun visit(n: JmlExpressionStmt, arg: Any?): SExpr = wd(n.expression)

    override fun visit(n: JmlLabelExpr, arg: Any?): SExpr = wd(n.expression)

    override fun visit(n: JmlLetExpr, arg: Any?): SExpr = term.and(wd(n.body),  /* TODO  arguments */term.makeTrue())

    override fun visit(n: JmlClassExprDeclaration, arg: Any?): SExpr = term.makeTrue()

    // A lemma is a spec-only declaration, not an assertion to be checked: the
    // well-definedness of the lemma body is validated by the `\by` script, not
    // by the verification-condition generator.
    override fun visit(n: JmlLemmaDeclaration, arg: Any?): SExpr = term.makeTrue()

    override fun visit(n: JmlTypeExpr, arg: Any?): SExpr = term.makeTrue()

    override fun visit(n: JmlMultiExprClause, arg: Any?) =
        term.and(n.expressions.map { e: Expression -> this.wd(e) })

    override fun visit(n: MethodCallExpr, arg: Any?): SExpr {
        val scopeWd = n.scope.map { it.accept(this, arg) }
        val name = n.nameAsString
        when (name) {
            "\\old", "\\pre", "\\past" ->                 /* Well-definedness: The expression is well-defined if the first argument is well-defined
                   and any label argument names either a built-in label (§11.611.6) or an in-scope Java or
                   JML ghost label (S11.511.5).*/
                return withScope(scopeWd, n.arguments[0].accept(this, arg))

            "\\fresh" ->                 /* Well-definedness: The argument must be well-defined and non-null. The second argument,
                   if present, must be the identifier corresponding to an in-scope label or a built-in label. */
                return withScope(scopeWd, n.arguments[0].accept(this, arg))
        }
        val seq = n.arguments.map { it: Expression -> it.accept(this, arg) }
        val terms = if (scopeWd.isPresent) listOf(scopeWd.get()) + seq else seq
        return term.and(terms)
    }

    private fun withScope(scopeWd: java.util.Optional<SExpr>, callWd: SExpr): SExpr =
        if (scopeWd.isPresent) term.and(scopeWd.get(), callWd) else callWd

    companion object {
        private val term: SmtTermFactory = SmtTermFactory
    }
}
