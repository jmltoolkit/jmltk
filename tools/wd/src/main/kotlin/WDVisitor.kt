/* This file is part of jmltoolkit project - https://github.com/jmltoolkit
 * jmltk is licensed under the Lesser GNU General Public License Version 2 and Apache License
 * SPDX-License-Identifier: LGPL-3.0-or-later Apache-2.0
 */
package io.github.jmltoolkit.wd

import com.github.javaparser.ast.ArrayCreationLevel
import com.github.javaparser.ast.NodeList
import com.github.javaparser.ast.body.VariableDeclarator
import com.github.javaparser.ast.expr.*
import com.github.javaparser.ast.jml.body.JmlClassExprDeclaration
import com.github.javaparser.ast.jml.body.JmlLemmaDeclaration
import com.github.javaparser.ast.jml.body.JmlPredicateDeclaration
import com.github.javaparser.ast.jml.clauses.JmlMultiExprClause
import com.github.javaparser.ast.jml.expr.*
import com.github.javaparser.ast.jml.stmt.JmlExpressionStmt
import com.github.javaparser.ast.key.KeyEscapeExpression
import com.github.javaparser.ast.key.KeyPassiveExpression
import com.github.javaparser.ast.key.sv.KeyExpressionSV
import com.github.javaparser.ast.key.sv.KeyProgramVariableSV
import com.github.javaparser.ast.stmt.BlockStmt
import com.github.javaparser.ast.stmt.ExpressionStmt
import com.github.javaparser.ast.stmt.ReturnStmt
import com.github.javaparser.ast.stmt.Statement
import com.github.javaparser.ast.stmt.SwitchEntry
import com.github.javaparser.ast.stmt.YieldStmt
import com.github.javaparser.ast.type.PrimitiveType
import com.github.javaparser.ast.visitor.GenericVisitorAdapter
import com.github.javaparser.ast.visitor.VoidVisitorAdapter
import com.github.javaparser.jml.JmlQuantifierDesugarer
import com.github.javaparser.resolution.types.ResolvedPrimitiveType
import com.github.javaparser.resolution.types.ResolvedType
import io.github.jmltoolkit.smt.ArithmeticTranslator
import io.github.jmltoolkit.smt.JmlExpr2Smt
import io.github.jmltoolkit.smt.SmtQuery
import io.github.jmltoolkit.smt.SmtTermFactory
import io.github.jmltoolkit.smt.UnsupportedFeatureException
import io.github.jmltoolkit.smt.model.SExpr
import io.github.jmltoolkit.smt.model.SmtType
import java.math.BigInteger

/**
 * Legacy void-visitor entry point for JML expression statements.
 *
 * Example:
 * ```
 * statement.accept(WDVisitor(), null)
 * ```
 *
 * Prefer [WDVisitorExpr], which computes the well-definedness formula as an SMT
 * term; this adapter only walks [JmlExpressionStmt] nodes and is kept for
 * backwards compatibility.
 *
 * @author Alexander Weigl
 * @version 1 (14.06.22)
 */
class WDVisitor : VoidVisitorAdapter<Any?>() {
    override fun visit(n: JmlExpressionStmt, arg: Any?) {
        n.expression.accept<Any>(this, arg)
    }
}

/**
 * Computes the well-definedness (WD) obligation of a JML/Java expression as an
 * SMT-LIB Boolean term.
 *
 * Example:
 * ```
 * val query = SmtQuery()
 * val visitor = WDVisitorExpr(query, BitVectorArithmeticTranslator(query))
 * val wd: SExpr = expression.accept(visitor, null)
 * query.addAssert(SmtTermFactory.not(wd))
 * ```
 *
 * Every `Expression` node kind has an explicit visitor: the formula never relies
 * on [GenericVisitorAdapter]'s nullable instance traversal. The returned term is
 * a conjunction of side-condition obligations (for example non-zero divisors,
 * dereference non-nullness, and quantified body obligations); `true` means no
 * obligation remains. Value translations that the SMT backend cannot encode are
 * recorded in [unsupportedFeatures] instead of escaping as exceptions.
 *
 * @author Alexander Weigl
 * @version 1 (14.06.22)
 */
class WDVisitorExpr(
    private val smtLog: SmtQuery,
    private val translator: ArithmeticTranslator
) : GenericVisitorAdapter<SExpr, Any?>() {
    @Suppress("DEPRECATION")
    private val smtFormula: JmlExpr2Smt = JmlExpr2Smt(smtLog, translator)

    private val unsupported: MutableList<String> = ArrayList()
    private val nullConstants: MutableMap<SmtType, SExpr> = HashMap()

    init {
        // U must precede every declaration/term that mentions the object sort.
        ensureObjectSort()
    }

    /**
     * Diagnostics for values the SMT backend could not translate (for example
     * unsupported method calls or unresolved constructs). An empty list means the
     * returned WD formula is complete for the visited expression.
     */
    val unsupportedFeatures: List<String>
        get() = unsupported.toList()

    override fun visit(n: ArrayAccessExpr, arg: Any?): SExpr {
        val arrayWd = wd(n.name, arg)
        val indexWd = wd(n.index, arg)
        val arrayValue = translateValue(n.name, arg) ?: return conj(listOf(arrayWd, indexWd))
        val arrayNonNull = nonNullTerm(arrayValue)
        val indexValue = translateValue(n.index, arg)
            ?: return conj(listOf(arrayWd, indexWd, arrayNonNull))
        val indexSort = (arrayValue.smtType as? SmtType.Array)?.from
            ?: translator.getType(ResolvedPrimitiveType.INT)
        val index = translator.convert(indexValue, indexSort)
        val zero = translator.convert(translator.makeInt(BigInteger.ZERO), indexSort)
        val length = translator.arrayLength(arrayValue)
        val lowerBound = translator.binary(BinaryExpr.Operator.LESS_EQUALS, zero, index)
        val upperBound = translator.binary(BinaryExpr.Operator.LESS, index, length)
        return conj(listOf(arrayWd, indexWd, arrayNonNull, lowerBound, upperBound))
    }

    override fun visit(n: ArrayCreationExpr, arg: Any?): SExpr {
        val dimensionObligations = n.levels
            .mapNotNull { level: ArrayCreationLevel -> level.dimension.orElse(null) }
            .map { dimension -> wd(dimension, arg) }
        val initializerObligation = n.initializer
            .map { initializer -> wd(initializer, arg) }
            .orElse(term.makeTrue())
        return conj(dimensionObligations + initializerObligation)
    }

    override fun visit(n: ArrayInitializerExpr, arg: Any?): SExpr =
        conj(n.values.map { wd(it, arg) })

    override fun visit(n: AssignExpr, arg: Any?): SExpr = term.makeFalse()

    override fun visit(n: BinaryExpr, arg: Any?): SExpr {
        when (n.operator) {
            // Short-circuit operators: the right operand is only evaluated when the
            // left operand's value reaches it.
            BinaryExpr.Operator.AND, BinaryExpr.Operator.IMPLICATION -> {
                val leftWd = wd(n.left, arg)
                val rightWd = wd(n.right, arg)
                return guardedObligation(n.left, leftWd, rightWd, negateGuard = false, arg = arg)
            }

            BinaryExpr.Operator.OR -> {
                val leftWd = wd(n.left, arg)
                val rightWd = wd(n.right, arg)
                return guardedObligation(n.left, leftWd, rightWd, negateGuard = true, arg = arg)
            }

            BinaryExpr.Operator.DIVIDE, BinaryExpr.Operator.REMAINDER -> {
                val rightWd = wd(n.right, arg)
                val leftWd = wd(n.left, arg)
                val divisor: SExpr? = translateValue(n.right, arg)
                val nonZero = if (divisor == null) {
                    term.makeTrue()
                } else {
                    term.not(
                        translator.binary(
                            BinaryExpr.Operator.EQUALS,
                            divisor,
                            translator.makeInt(BigInteger.ZERO)
                        )
                    )
                }
                return conj(listOf(rightWd, leftWd, nonZero))
            }

            else -> return conj(listOf(wd(n.right, arg), wd(n.left, arg)))
        }
    }

    /**
     * `WD(l && r) = WD(l) && (l ==> WD(r))`, with `l` negated for `||`.
     * Falls back to the conservative unguarded conjunction when the guard value cannot
     * be encoded as a Boolean SMT term.
     */
    private fun guardedObligation(
        guardExpr: Expression,
        leftWd: SExpr,
        rightWd: SExpr,
        negateGuard: Boolean,
        arg: Any?
    ): SExpr {
        val guard = guardValue(guardExpr, arg) ?: return conj(listOf(leftWd, rightWd))
        val effectiveGuard = if (negateGuard) term.not(guard) else guard
        return conj(listOf(leftWd, term.impl(effectiveGuard, rightWd)))
    }

    override fun visit(n: BooleanLiteralExpr, arg: Any?): SExpr = term.makeTrue()

    override fun visit(n: CastExpr, arg: Any?): SExpr = wd(n.expression, arg)

    override fun visit(n: CharLiteralExpr, arg: Any?): SExpr = term.makeTrue()

    override fun visit(n: ClassExpr, arg: Any?): SExpr = term.makeTrue()

    override fun visit(n: ConditionalExpr, arg: Any?): SExpr {
        val conditionWd = wd(n.condition, arg)
        val thenWd = wd(n.thenExpr, arg)
        val elseWd = wd(n.elseExpr, arg)
        val condition = guardValue(n.condition, arg)
            ?: return conj(listOf(conditionWd, thenWd, elseWd))
        return conj(
            listOf(
                conditionWd,
                term.impl(condition, thenWd),
                term.impl(term.not(condition), elseWd)
            )
        )
    }

    override fun visit(n: DoubleLiteralExpr, arg: Any?): SExpr = term.makeTrue()

    override fun visit(n: EnclosedExpr, arg: Any?): SExpr = wd(n.inner, arg)

    override fun visit(n: FieldAccessExpr, arg: Any?): SExpr = conj(
        listOf(wd(n.scope, arg), receiverNonNull(n.scope, arg))
    )

    override fun visit(n: InstanceOfExpr, arg: Any?): SExpr = wd(n.expression, arg)

    override fun visit(n: IntegerLiteralExpr, arg: Any?): SExpr = term.makeTrue()

    override fun visit(n: LambdaExpr, arg: Any?): SExpr = term.makeTrue()

    override fun visit(n: LongLiteralExpr, arg: Any?): SExpr = term.makeTrue()

    override fun visit(n: MarkerAnnotationExpr, arg: Any?): SExpr = term.makeTrue()

    override fun visit(n: MatchAllPatternExpr, arg: Any?): SExpr = term.makeTrue()

    override fun visit(n: MethodCallExpr, arg: Any?): SExpr {
        val scopeWd = n.scope.map { scope -> wd(scope, arg) }
        val name = n.nameAsString
        when (name) {
            "\\old", "\\pre", "\\past" -> {
                if (!hasValidCallShape(n)) return term.makeFalse()
                return withScope(scopeWd, wd(n.arguments[0], arg))
            }

            "\\fresh" -> {
                if (!hasValidCallShape(n)) return term.makeFalse()
                val argumentWd = wd(n.arguments[0], arg)
                val argumentNonNull = nonNullObligation(n.arguments[0], arg)
                return withScope(scopeWd, conj(listOf(argumentWd, argumentNonNull)))
            }
        }
        val scopeNonNull = n.scope
            .map { scope -> receiverNonNull(scope, arg) }
            .orElse(term.makeTrue())
        val argumentObligations = n.arguments.map { argument -> wd(argument, arg) }
        val terms = ArrayList<SExpr>()
        terms.add(scopeNonNull)
        if (scopeWd.isPresent) terms.add(scopeWd.get())
        terms.addAll(argumentObligations)
        return conj(terms)
    }

    private fun receiverNonNull(scope: Expression, arg: Any?): SExpr = when {
        scope is ThisExpr ||
            scope is SuperExpr ||
            scope is ClassExpr ||
            scope is TypeExpr ||
            scope is ObjectCreationExpr ||
            scope is ArrayCreationExpr -> term.makeTrue()

        isStaticReceiver(scope) -> term.makeTrue()

        else -> nonNullObligation(scope, arg)
    }

    private fun isStaticReceiver(scope: Expression): Boolean = when (scope) {
        is NameExpr -> isTypeLikeName(scope)
        is FieldAccessExpr -> isStaticReceiver(scope.scope)
        else -> false
    }

    private fun isTypeLikeName(scope: NameExpr): Boolean {
        val name = scope.nameAsString
        if (smtFormula.isBound(name)) return false
        val resolved = try {
            scope.resolve()
        } catch (e: Exception) {
            null
        }
        if (resolved != null) return false
        // Without a symbol resolver, a resolved value receiver is unavailable;
        // Java's type-name convention distinguishes Math/Integer/... from values.
        return name.isNotEmpty() && name[0].isUpperCase()
    }

    private fun hasValidCallShape(call: MethodCallExpr): Boolean =
        call.arguments.size in 1..2 && (call.arguments.size < 2 || isValidLabel(call.arguments[1]))

    private fun isValidLabel(expression: Expression): Boolean = when (expression) {
        is NameExpr -> expression.nameAsString.isNotBlank()
        is StringLiteralExpr -> expression.asString().isNotBlank()
        else -> false
    }

    override fun visit(n: MethodReferenceExpr, arg: Any?): SExpr = wd(n.scope, arg)

    override fun visit(n: NameExpr, arg: Any?): SExpr = term.makeTrue()

    override fun visit(n: NormalAnnotationExpr, arg: Any?): SExpr =
        conj(n.pairs.map { pair -> wd(pair.value, arg) })

    override fun visit(n: NullLiteralExpr, arg: Any?): SExpr = term.makeTrue()

    override fun visit(n: ObjectCreationExpr, arg: Any?): SExpr {
        val scope = n.scope.map { scope -> wd(scope, arg) }
        val arguments = n.arguments.map { argument -> wd(argument, arg) }
        return conj((if (scope.isPresent) listOf(scope.get()) else emptyList()) + arguments)
    }

    override fun visit(n: RecordPatternExpr, arg: Any?): SExpr = term.makeTrue()

    override fun visit(n: SingleMemberAnnotationExpr, arg: Any?): SExpr = wd(n.memberValue, arg)

    override fun visit(n: StringLiteralExpr, arg: Any?): SExpr = term.makeTrue()

    override fun visit(n: SuperExpr, arg: Any?): SExpr = term.makeTrue()

    override fun visit(n: SwitchExpr, arg: Any?): SExpr = conj(
        listOf(wd(n.selector, arg)) + n.entries.map { entry -> visit(entry, arg) }
    )

    override fun visit(n: SwitchEntry, arg: Any?): SExpr {
        val labels = n.labels.map { label -> wd(label, arg) }
        val guard = if (n.guard.isPresent) listOf(wd(n.guard.get(), arg)) else emptyList()
        val statements = n.statements.map { statement -> statementWd(statement, arg) }
        return conj(labels + guard + statements)
    }

    override fun visit(n: TextBlockLiteralExpr, arg: Any?): SExpr = term.makeTrue()

    override fun visit(n: ThisExpr, arg: Any?): SExpr = term.makeTrue()

    override fun visit(n: TypeExpr, arg: Any?): SExpr = term.makeTrue()

    override fun visit(n: TypePatternExpr, arg: Any?): SExpr = term.makeTrue()

    override fun visit(n: UnaryExpr, arg: Any?): SExpr = wd(n.expression, arg)

    override fun visit(n: VariableDeclarationExpr, arg: Any?): SExpr =
        conj(n.variables.mapNotNull { variable -> variable.initializer.orElse(null) }.map { wd(it, arg) })

    override fun visit(n: JmlQuantifiedExpr, arg: Any?): SExpr {
        if (JmlQuantifierDesugarer.isElementQuantifier(n)) {
            return visitElementQuantifier(n, arg)
        }
        // A classic generalized quantifier `(\binder T x; F1; ...; Fn)` treats
        // F1..Fn-1 as conjunctive filters and Fn as the body/value.
        val args: List<SExpr> = n.variables.map { variable -> binderTerm(variable) }
        val body: Expression = n.expressions.last()
        val filters: List<Expression> = n.expressions.dropLast(1)
        return smtFormula.withBoundVariables(n.variables) {
            val bodyWd: SExpr = wd(body, arg)
            val bodyValue: SExpr by lazy { valueOf(body, arg) }

            if (filters.isEmpty()) {
                val wd = term.forall(args, bodyWd)
                return@withBoundVariables if (JmlQuantifiedExpr.JmlDefaultBinder.CHOOSE == n.binder) {
                    conj(listOf(wd, term.exists(args, bodyValue)))
                } else {
                    wd
                }
            }

            val filterWd: SExpr = conj(filters.map { filter -> wd(filter, arg) })
            val filterValue: SExpr = conj(filters.map { filter -> valueOf(filter, arg) })
            val wd: SExpr = conj(
                listOf(
                    term.forall(args, filterWd),
                    term.forall(args, term.impl(filterValue, bodyWd))
                )
            )
            if (JmlQuantifiedExpr.JmlDefaultBinder.CHOOSE == n.binder) {
                conj(listOf(wd, term.exists(args, term.and(filterValue, bodyValue))))
            } else {
                wd
            }
        }
    }

    private fun visitElementQuantifier(n: JmlQuantifiedExpr, arg: Any?): SExpr {
        // Element-domain quantifier: the domain is evaluated once outside the
        // element binder, must be well-defined/pure and (for arrays/Iterables)
        // non-null; expressions range over elements satisfying domain membership.
        val binding = n.variables[0] as JmlQuantifiedVariable
        require(binding.iterable.isPresent) {
            "element-domain quantified variable must carry an iterable domain"
        }
        val iterable = binding.iterable.get()
        val domainWd = wd(iterable, arg)
        val elementSort = smtFormula.sortOf(binding.type)
        val elementJavaType = try {
            binding.type.resolve()
        } catch (e: Exception) {
            null
        }
        val elementValue = term.variable(elementSort, elementJavaType, binding.nameAsString)
        val args = listOf(binderTerm(binding))
        val (domainNonNull, membershipGuard) = if (isRange(iterable)) {
            term.makeTrue() to rangeMembershipGuard(
                iterable as BinaryExpr,
                elementValue,
                arg
            )
        } else {
            arrayDomainObligationsAndGuard(iterable, elementValue, elementSort, arg)
        }
        val expressionsWd = elementQuantifierWd(
            n,
            binding,
            args,
            membershipGuard,
            arg
        )
        return conj(listOf(domainWd, domainNonNull, expressionsWd))
    }

    private fun rangeMembershipGuard(
        range: BinaryExpr,
        elementValue: SExpr,
        arg: Any?
    ): SExpr {
        val lower = translateValue(range.left, arg) ?: return term.makeTrue()
        val upper = translateValue(range.right, arg) ?: return term.makeTrue()
        return conj(
            listOf(
                translator.binary(BinaryExpr.Operator.LESS_EQUALS, lower, elementValue),
                translator.binary(BinaryExpr.Operator.LESS, elementValue, upper)
            )
        )
    }

    private fun arrayDomainObligationsAndGuard(
        iterable: Expression,
        elementValue: SExpr,
        elementSort: SmtType,
        arg: Any?
    ): Pair<SExpr, SExpr> {
        val resolved: ResolvedType? = try {
            iterable.calculateResolvedType()
        } catch (e: Exception) {
            null
        }
        val arraySort: SmtType? = when {
            resolved != null && resolved.isArray -> try {
                translator.getType(resolved) as? SmtType.Array
            } catch (e: Exception) {
                null
            }

            resolved != null -> null

            iterable is NameExpr -> {
                val indexSort = translator.getType(ResolvedPrimitiveType.INT)
                val assumed = SmtType.Array(indexSort, elementSort)
                try {
                    smtFormula.declareVariable(iterable.nameAsString, assumed)
                    assumed
                } catch (e: RuntimeException) {
                    unsupported.add("Cannot declare element-domain array '${iterable.nameAsString}': ${e.message}")
                    null
                }
            }

            else -> null
        }
        val arrayValue = translateValue(iterable, arg) ?: return term.makeTrue() to term.makeTrue()
        val nonNull = nonNullTerm(arrayValue)
        val actualArraySort = arrayValue.smtType as? SmtType.Array
        if (actualArraySort == null) {
            if (resolved != null || arraySort != null) {
                unsupported.add(
                    "Element-domain quantifier membership over non-array domain is not supported: $iterable"
                )
            }
            return nonNull to term.makeTrue()
        }
        val indexSort = actualArraySort.from
        val indexName = smtLog.freshName("_idx_")
        val indexValue = term.variable(indexSort, ResolvedPrimitiveType.INT, indexName)
        val indexBinder = term.binder(indexSort, indexName)
        val zero = translator.convert(translator.makeInt(BigInteger.ZERO), indexSort)
        val lowerBound = translator.binary(BinaryExpr.Operator.LESS_EQUALS, zero, indexValue)
        val length = translator.arrayLength(arrayValue)
        val upperBound = translator.binary(BinaryExpr.Operator.LESS, indexValue, length)
        val selected = translator.convert(
            term.select(actualArraySort.to, null, arrayValue, indexValue),
            elementSort
        )
        val membership = conj(
            listOf(
                lowerBound,
                upperBound,
                term.equality(elementValue, selected)
            )
        )
        val guard = term.exists(listOf(indexBinder), membership)
        return nonNull to guard
    }

    private fun elementQuantifierWd(
        n: JmlQuantifiedExpr,
        binding: JmlQuantifiedVariable,
        args: List<SExpr>,
        membershipGuard: SExpr,
        arg: Any?
    ): SExpr = smtFormula.withBoundVariables(NodeList(binding)) {
        val body: Expression = n.expressions.last()
        val filters: List<Expression> = n.expressions.dropLast(1)
        val bodyWd: SExpr = wd(body, arg)
        val bodyValue: SExpr by lazy { valueOf(body, arg) }
        val userFilterWds = filters.map { filter -> wd(filter, arg) }
        val userFilterValues = filters.map { filter -> valueOf(filter, arg) }
        val effectiveFilter = conj(listOf(membershipGuard) + userFilterValues)
        val wd = conj(
            listOf(
                term.forall(args, term.impl(membershipGuard, conj(userFilterWds))),
                term.forall(args, term.impl(effectiveFilter, bodyWd))
            )
        )
        if (JmlQuantifiedExpr.JmlDefaultBinder.CHOOSE == n.binder) {
            conj(listOf(wd, term.exists(args, term.and(effectiveFilter, bodyValue))))
        } else {
            wd
        }
    }

    override fun visit(n: JmlExpressionStmt, arg: Any?): SExpr = wd(n.expression, arg)

    override fun visit(n: JmlLabelExpr, arg: Any?): SExpr = wd(n.expression, arg)

    override fun visit(n: JmlLetExpr, arg: Any?): SExpr {
        val variables = n.variables.variables
        val initializerObligations = variables.mapNotNull { variable ->
            variable.initializer.orElse(null)
        }.map { initializer -> wd(initializer, arg) }
        val bindings = ArrayList<SExpr>()
        var completeBindings = true
        for (variable in variables) {
            val initializer = variable.initializer.orElse(null)
            if (initializer == null) {
                unsupported.add("Unsupported \\let variable without initializer: $variable")
                completeBindings = false
                continue
            }
            val value = translateValue(initializer, arg)
            if (value == null) {
                completeBindings = false
                continue
            }
            val sort = smtFormula.sortOf(variable.type)
            val converted = translator.convert(value, sort)
            bindings.add(
                term.list(null, SmtType.BOOL, variable.nameAsString, converted)
            )
        }
        val bodyWd = smtFormula.withBoundVariables(n.variables) { wd(n.body, arg) }
        val wrappedBody = if (completeBindings && bindings.size == variables.size) {
            term.let(bindings, bodyWd)
        } else {
            bodyWd
        }
        return conj(initializerObligations + wrappedBody)
    }

    override fun visit(n: JmlClassExprDeclaration, arg: Any?): SExpr = term.makeTrue()

    // A lemma is a spec-only declaration, not an assertion to be checked: the
    // well-definedness of the lemma body is validated by the `\by` script, not
    // by the verification-condition generator.
    override fun visit(n: JmlLemmaDeclaration, arg: Any?): SExpr = term.makeTrue()

    override fun visit(n: JmlPredicateDeclaration, arg: Any?): SExpr = wd(n.body, arg)

    override fun visit(n: JmlTypeExpr, arg: Any?): SExpr = term.makeTrue()

    override fun visit(n: JmlMultiExprClause, arg: Any?): SExpr =
        conj(n.expressions.map { expression -> wd(expression, arg) })

    override fun visit(n: JmlMultiCompareExpr, arg: Any?): SExpr =
        conj(n.expressions.map { expression -> wd(expression, arg) })

    override fun visit(n: JmlBinaryInfixExpr, arg: Any?): SExpr =
        conj(listOf(wd(n.left, arg), wd(n.right, arg)))

    override fun visit(n: JmlMatchExpr, arg: Any?): SExpr {
        val armWds = n.arms.map { arm ->
            val bindings = patternBindings(arm.pattern)
            if (bindings.isEmpty()) {
                wd(arm.body, arg)
            } else {
                val binders = bindings.map { binding -> binderTerm(binding) }
                val armWd = smtFormula.withBoundVariables(NodeList(bindings)) {
                    wd(arm.body, arg)
                }
                term.forall(binders, armWd)
            }
        }
        return conj(listOf(wd(n.selector, arg)) + armWds)
    }

    private fun patternBindings(pattern: JmlPattern): List<VariableDeclarator> = when (pattern) {
        is JmlVariablePattern -> listOf(
            VariableDeclarator(PrimitiveType.intType(), pattern.nameAsString)
        )

        is JmlConstructorPattern -> pattern.arguments.flatMap { argument ->
            patternBindings(argument)
        }

        else -> emptyList()
    }

    override fun visit(n: JmlSetComprehensionExpr, arg: Any?): SExpr {
        val binding = n.binding
        val initializer = binding.initializer.map { wd(it, arg) }.orElse(term.makeTrue())
        val predicateWd = smtFormula.withBoundVariables(NodeList(binding)) {
            wd(n.predicate, arg)
        }
        return conj(listOf(initializer, term.forall(listOf(binderTerm(binding)), predicateWd)))
    }

    override fun visit(n: KeyEscapeExpression, arg: Any?): SExpr {
        val arguments = n.arguments.map { args -> args.map { argument -> wd(argument, arg) } }
            .orElse(emptyList())
        return conj(arguments)
    }

    override fun visit(n: KeyExpressionSV, arg: Any?): SExpr = term.makeTrue()

    override fun visit(n: KeyPassiveExpression, arg: Any?): SExpr = wd(n.expr, arg)

    override fun visit(n: KeyProgramVariableSV, arg: Any?): SExpr = term.makeTrue()

    private fun statementWd(statement: Statement, arg: Any?): SExpr = when (statement) {
        is ExpressionStmt -> wd(statement.expression, arg)
        is YieldStmt -> wd(statement.expression, arg)
        is JmlExpressionStmt -> wd(statement.expression, arg)
        is BlockStmt -> conj(statement.statements.map { child -> statementWd(child, arg) })
        is ReturnStmt -> statement.expression.map { value -> wd(value, arg) }.orElse(term.makeTrue())
        else -> term.makeTrue()
    }

    @Suppress("DEPRECATION")
    private fun valueOf(e: Expression, arg: Any?): SExpr = translateValue(e, arg) ?: term.makeTrue()

    @Suppress("DEPRECATION")
    private fun translateValue(e: Expression, arg: Any?): SExpr? = try {
            val translated: SExpr? = e.accept(smtFormula, arg)
            if (translated == null) {
                unsupported.add("Unsupported expression in SMT translation: $e")
            }
            translated
        } catch (ex: UnsupportedFeatureException) {
            unsupported.add(ex.message ?: ex.toString())
            null
        } catch (ex: RuntimeException) {
            unsupported.add(ex.message ?: ex.toString())
            null
        }

    /**
     * Translates a short-circuit/conditional guard without reporting a diagnostic:
     * when the value cannot be encoded, the caller falls back to the conservative
     * unguarded obligations instead of turning the whole check into UNKNOWN.
     */
    @Suppress("DEPRECATION")
    private fun guardValue(e: Expression, arg: Any?): SExpr? = try {
        e.accept(smtFormula, arg)?.takeIf { it.smtType == SmtType.BOOL }
    } catch (ex: UnsupportedFeatureException) {
        null
    } catch (ex: RuntimeException) {
        null
    }

    private fun wd(e: Expression, arg: Any?): SExpr = e.accept(this, arg)

    private fun conj(terms: List<SExpr>): SExpr {
        val effective = terms.filter { it != term.makeTrue() }
        return when {
            effective.any { it == term.makeFalse() } -> term.makeFalse()
            effective.isEmpty() -> term.makeTrue()
            effective.size == 1 -> effective[0]
            else -> term.and(effective)
        }
    }

    private fun withScope(scopeWd: java.util.Optional<SExpr>, callWd: SExpr): SExpr =
        if (scopeWd.isPresent) conj(listOf(scopeWd.get(), callWd)) else callWd

    private fun isRange(e: Expression): Boolean =
        e is BinaryExpr && e.operator == BinaryExpr.Operator.RANGE

    private fun nonNullObligation(e: Expression, arg: Any?): SExpr {
        val value = translateValue(e, arg) ?: return term.makeTrue()
        return nonNullTerm(value)
    }

    private fun nonNullTerm(value: SExpr): SExpr {
        val sort = value.smtType ?: return term.makeTrue()
        val nullValue = nullConstants.getOrPut(sort) { declareNullConstant(sort, value.javaType) }
        return term.not(term.equality(value, nullValue))
    }

    private fun declareNullConstant(sort: SmtType, javaType: ResolvedType?): SExpr {
        if (sort == SmtType.JAVA_OBJECT) {
            ensureObjectSort()
            smtLog.declareConst("null", sort)
            return term.variable(sort, null, "null")
        }
        val name = smtLog.freshName("null_")
        smtLog.declareConst(name, sort)
        return term.variable(sort, javaType, name)
    }

    private fun ensureObjectSort() {
        smtLog.addCommand(term.command("declare-sort", term.symbol("U"), term.intValue(0L)))
    }

    private fun binderTerm(variable: com.github.javaparser.ast.body.VariableDeclarator): SExpr {
        val sort = smtFormula.sortOf(variable.type)
        if (sort == SmtType.JAVA_OBJECT) ensureObjectSort()
        return term.binder(sort, variable.nameAsString)
    }

    companion object {
        private val term: SmtTermFactory = SmtTermFactory
    }
}
