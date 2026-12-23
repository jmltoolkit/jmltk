/* This file is part of jmltoolkit project - https://github.com/jmltoolkit
 * jmltk is licensed under the Lesser GNU General Public License Version 2 and Apache License
 * SPDX-License-Identifier: LGPL-3.0-or-later Apache-2.0
 */
package io.github.jmltoolkit.vcg

import com.github.javaparser.ast.ArrayCreationLevel
import com.github.javaparser.ast.Node
import com.github.javaparser.ast.NodeList
import com.github.javaparser.ast.body.VariableDeclarator
import com.github.javaparser.ast.expr.ArrayAccessExpr
import com.github.javaparser.ast.expr.ArrayCreationExpr
import com.github.javaparser.ast.expr.ArrayInitializerExpr
import com.github.javaparser.ast.expr.AssignExpr
import com.github.javaparser.ast.expr.BinaryExpr
import com.github.javaparser.ast.expr.BooleanLiteralExpr
import com.github.javaparser.ast.expr.EnclosedExpr
import com.github.javaparser.ast.expr.Expression
import com.github.javaparser.ast.expr.InstanceOfExpr
import com.github.javaparser.ast.expr.PatternExpr
import com.github.javaparser.ast.expr.FieldAccessExpr
import com.github.javaparser.ast.expr.IntegerLiteralExpr
import com.github.javaparser.ast.expr.MethodCallExpr
import com.github.javaparser.ast.expr.NameExpr
import com.github.javaparser.ast.expr.ObjectCreationExpr
import com.github.javaparser.ast.expr.ThisExpr
import com.github.javaparser.ast.expr.TypePatternExpr
import com.github.javaparser.ast.expr.UnaryExpr
import com.github.javaparser.ast.expr.VariableDeclarationExpr
import com.github.javaparser.ast.jml.clauses.JmlClauseKeyword
import com.github.javaparser.ast.jml.clauses.JmlLabeledClause
import com.github.javaparser.ast.jml.clauses.JmlMultiExprClause
import com.github.javaparser.ast.jml.clauses.JmlSimpleExprClause
import com.github.javaparser.ast.jml.stmt.JmlExpressionStmt
import com.github.javaparser.ast.jml.stmt.JmlRefiningStmt
import com.github.javaparser.ast.stmt.AssertStmt
import com.github.javaparser.ast.stmt.BlockStmt
import com.github.javaparser.ast.stmt.BreakStmt
import com.github.javaparser.ast.stmt.ContinueStmt
import com.github.javaparser.ast.stmt.DoStmt
import com.github.javaparser.ast.stmt.EmptyStmt
import com.github.javaparser.ast.stmt.ExpressionStmt
import com.github.javaparser.ast.stmt.ForEachStmt
import com.github.javaparser.ast.stmt.ForStmt
import com.github.javaparser.ast.stmt.IfStmt
import com.github.javaparser.ast.stmt.LabeledStmt
import com.github.javaparser.ast.stmt.ReturnStmt
import com.github.javaparser.ast.stmt.Statement
import com.github.javaparser.ast.stmt.SwitchEntry
import com.github.javaparser.ast.stmt.SwitchStmt
import com.github.javaparser.ast.stmt.ThrowStmt
import com.github.javaparser.ast.stmt.TryStmt
import com.github.javaparser.ast.stmt.WhileStmt
import com.github.javaparser.ast.type.ArrayType
import io.github.jmltoolkit.vcg.ir.NfArray
import io.github.jmltoolkit.vcg.ir.NfAssign
import io.github.jmltoolkit.vcg.ir.NfAssert
import io.github.jmltoolkit.vcg.ir.NfAssume
import io.github.jmltoolkit.vcg.ir.NfBreak
import io.github.jmltoolkit.vcg.ir.NfCall
import io.github.jmltoolkit.vcg.ir.NfContinue
import io.github.jmltoolkit.vcg.ir.NfField
import io.github.jmltoolkit.vcg.ir.NfHavoc
import io.github.jmltoolkit.vcg.ir.NfIf
import io.github.jmltoolkit.vcg.ir.NfLocal
import io.github.jmltoolkit.vcg.ir.NfLoop
import io.github.jmltoolkit.vcg.ir.NfLocation
import io.github.jmltoolkit.vcg.ir.NfReturn
import io.github.jmltoolkit.vcg.ir.NfScope
import io.github.jmltoolkit.vcg.ir.NfStmt
import io.github.jmltoolkit.vcg.ir.NfThrow
import io.github.jmltoolkit.vcg.ir.NfTryCatch
import io.github.jmltoolkit.vcg.ir.NfCatchClause
import io.github.jmltoolkit.vcg.ir.NfSwitch
import io.github.jmltoolkit.vcg.ir.NfSwitchCase
import io.github.jmltoolkit.vcg.ir.withOrigin

private val REFINING_REQUIRES =
    setOf(JmlClauseKeyword.REQUIRES, JmlClauseKeyword.REQUIRES_FREE, JmlClauseKeyword.PRE)

private val REFINING_ENSURES =
    setOf(JmlClauseKeyword.ENSURES, JmlClauseKeyword.ENSURES_FREE, JmlClauseKeyword.POST)

/**
 * Transforms a Java statement block into the normal form IR (see [io.github.jmltoolkit.vcg.ir]).
 *
 * The transformation preserves the original semantics:
 *  * compound assignments and increments are rewritten to simple assignments,
 *  * `for` loops are desugared into initialization + `while` shape (contracts stay
 *    attached to the original loop node),
 *  * `do-while` loops are unrolled once,
 *  * `foreach` loops over an array operand are desugared into an index loop over
 *    the once-evaluated array reference,
 *  * `switch` statements are lowered with Java fall-through and arrow/pattern
 *    labels (pattern selectors are atomized once), and `switch` expressions are
 *    translated through guarded arm evaluation in the expression translator,
 *  * JML `assert`/`assume` statements are mapped to [NfAssert]/[NfAssume].
 *
 * Original variable names are preserved; the engine only adds version suffixes
 * and keeps a mapping back to the original names.
 */
class Normalizer {
    private var tmpCounter = 0

    /**
     * Deterministic source of loop and switch ids. Ids must not be derived from
     * `Node.hashCode()` (identity-based in javaparser, hence different on every JVM
     * run): a sequential counter over the statement traversal yields the same id for
     * the same input in every run, so the generated SMT text is reproducible.
     */
    private var idCounter = 0

    private fun nextId(): Int = ++idCounter

    /**
     * Break targets: enclosing loop ids and the enclosing switch id. `break` inside
     * a switch case targets the switch, `break` inside a loop targets the loop.
     */
    private val breakStack = ArrayDeque<Int>()

    /** Continue targets: enclosing loop ids only (a `continue` inside a switch case
     * still targets the enclosing loop, not the switch). */
    private val continueStack = ArrayDeque<Int>()

    fun normalize(block: BlockStmt): List<NfStmt> = block.statements.flatMap { normalizeStmt(it) }.withOrigin(block)

    /** Normalizes the body of a structural construct whose own scope the engine
     *  already manages (`if` branch, loop body, `try`/`catch`/`finally`), flattening
     *  its outer block; a nested standalone block still becomes an [io.github.jmltoolkit.vcg.ir.NfScope]. */
    private fun normalizeBody(stmt: Statement?): List<NfStmt> = when (stmt) {
        null -> emptyList()
        is BlockStmt -> stmt.statements.flatMap { normalizeStmt(it) }.withOrigin(stmt)
        else -> normalizeStmt(stmt)
    }

    fun normalizeStmt(stmt: Statement): List<NfStmt> = when (stmt) {
        is BlockStmt -> {
            val body = stmt.statements.flatMap { normalizeStmt(it) }
            if (body.isEmpty()) emptyList() else listOf(NfScope(body)).withOrigin(stmt)
        }

        is EmptyStmt -> emptyList()

        is ExpressionStmt -> normalizeExprStmt(stmt)

        is IfStmt -> normalizeIf(stmt)

        is WhileStmt -> normalizeWhile(stmt)

        is ForStmt -> normalizeFor(stmt)

        is DoStmt -> normalizeDo(stmt)

        is ForEachStmt -> normalizeForEach(stmt)

        is ReturnStmt -> listOf(NfReturn(stmt.expression.orElse(null))).withOrigin(stmt)

        is AssertStmt -> listOf(NfAssert(stmt.check)).withOrigin(stmt)

        is ThrowStmt -> listOf(NfThrow(stmt.expression)).withOrigin(stmt)

        is TryStmt -> normalizeTry(stmt)

        is BreakStmt -> listOf(NfBreak(breakStack.lastOrNull() ?: -1)).withOrigin(stmt)

        is ContinueStmt -> listOf(NfContinue(continueStack.lastOrNull() ?: -1)).withOrigin(stmt)

        is SwitchStmt -> normalizeSwitch(stmt)

        is JmlExpressionStmt -> normalizeJmlStmt(stmt)

        is JmlRefiningStmt -> normalizeRefining(stmt)

        is LabeledStmt -> throw UnsupportedFeatureException(
            "labeled statements (`label: ...`) are not supported by the normal form",
            stmt.range.orElse(null)
        )

        else -> throw UnsupportedFeatureException(
            "Statement kind not supported by the normal form: ${stmt.javaClass.simpleName}",
            stmt.range.orElse(null)
        )
    }

    private fun normalizeIf(stmt: IfStmt): List<NfStmt> {
        val elseStmts = if (stmt.elseStmt.isPresent) normalizeBody(stmt.elseStmt.get()) else emptyList()
        val direct = instancePattern(stmt.condition)
        if (direct != null) {
            val (instanceOf, pattern) = direct
            val (prefix, scope) = atomizePatternScope(instanceOf.expression, stmt)
            val bindings = PatternSupport.bindings(pattern, scope)
            val condition = PatternSupport.condition(pattern, scope)
            return (
                prefix + listOf(
                NfIf(
                    condition,
                    normalizeBranch(stmt.thenStmt, bindings, scope),
                    elseStmts
                )
            )
            ).withOrigin(stmt)
        }
        val negated = stmt.condition as? UnaryExpr
        if (negated != null && negated.operator == UnaryExpr.Operator.LOGICAL_COMPLEMENT) {
            val inner = instancePattern(negated.expression)
            if (inner != null) {
                val (instanceOf, pattern) = inner
                val (prefix, scope) = atomizePatternScope(instanceOf.expression, stmt)
                val bindings = PatternSupport.bindings(pattern, scope)
                val condition = UnaryExpr(
                    PatternSupport.condition(pattern, scope),
                    UnaryExpr.Operator.LOGICAL_COMPLEMENT
                )
                    val result = prefix + listOf(
                    NfIf(
                        condition,
                        normalizeBody(stmt.thenStmt),
                        normalizeBranch(stmt.elseStmt.orElse(null), bindings, scope)
                    )
                )
                // `if (!(x instanceof T v)) return;` — when the then-branch cannot
                // complete normally, `v` is in scope for the statements after the `if`
                // (JLS 6.3.2.2): declare it as a local after the if (no subtree rewrite)
                if (!cannotCompleteNormally(stmt.thenStmt)) return result.withOrigin(stmt)
                return (
                    result + patternBindingDeclarations(bindings) +
                    patternAssumptions(bindings, scope)
                ).withOrigin(stmt)
            }
        }
        val conjunction = stmt.condition as? BinaryExpr
        if (conjunction != null && conjunction.operator == BinaryExpr.Operator.AND) {
            val inner = instancePattern(conjunction.left)
            if (inner != null) {
                val (instanceOf, pattern) = inner
                val (prefix, scope) = atomizePatternScope(instanceOf.expression, stmt)
                val bindings = PatternSupport.bindings(pattern, scope)
                val patternCondition = PatternSupport.condition(pattern, scope)
                val guard = conjunction.right
                val thenNorm = normalizeBody(stmt.thenStmt)
                // evaluate the guard only after the pattern bindings are installed
                val thenWithGuard = patternBindingDeclarations(bindings) +
                    bindings.flatMap { b -> b.assumptions.map { NfAssume(it) } } +
                    listOf(NfAssume(PatternSupport.nonNull(scope))) +
                    listOf(NfIf(guard, thenNorm, elseStmts)).withOrigin(stmt)
                return (prefix + listOf(NfIf(patternCondition, thenWithGuard, elseStmts))).withOrigin(stmt)
            }
        }
        return listOf(NfIf(stmt.condition, normalizeBody(stmt.thenStmt), elseStmts)).withOrigin(stmt)
    }

    private fun normalizeWhile(stmt: WhileStmt): List<NfStmt> {
        val direct = instancePattern(stmt.condition)
        val negated = stmt.condition as? UnaryExpr
        val negatedPattern =
            if (negated != null && negated.operator == UnaryExpr.Operator.LOGICAL_COMPLEMENT) {
                instancePattern(negated.expression)
            } else {
                null
            }
        val pattern = direct ?: negatedPattern
        if (pattern == null) {
            val id = nextId()
            breakStack.addLast(id)
            continueStack.addLast(id)
            val body = normalizeBody(stmt.body)
            continueStack.removeLast()
            breakStack.removeLast()
            return listOf(NfLoop(stmt, stmt.condition, body, id)).withOrigin(stmt)
        }

        val (instanceOf, patternExpr) = pattern
        // An impure pattern scope (`while (next() instanceof T v)`) must be
        // evaluated once per condition check: capture it into a fresh temp in the
        // loop's condition prefix, never hoist it out of the loop or splice the
        // call into the body bindings / post-loop assumptions.
        val (condPrefix, scope) = loopPatternScope(instanceOf.expression, stmt)
        val bindings = PatternSupport.bindings(patternExpr, scope)
        val conditionExpr =
            if (direct != null) {
                PatternSupport.condition(patternExpr, scope)
            } else {
                UnaryExpr(PatternSupport.condition(patternExpr, scope), UnaryExpr.Operator.LOGICAL_COMPLEMENT)
            }
        val id = nextId()
        breakStack.addLast(id)
        continueStack.addLast(id)
        val body =
            if (direct != null) {
                normalizeBranch(stmt.body, bindings, scope)
            } else {
                normalizeBody(stmt.body)
            }
        continueStack.removeLast()
        breakStack.removeLast()
        val loop = listOf(NfLoop(stmt, conditionExpr, body, id, condPrefix = condPrefix)).withOrigin(stmt)
        // In `while (!(x instanceof T v))`, a normal loop exit proves the pattern;
        // bind the pattern variable for the statements that follow the loop. A
        // `break` inside the loop does not establish the pattern, so the post-loop
        // assumptions (and bindings) are only valid when the loop cannot break, or
        // are guarded by `not $break`-style assumptions when it can.
        return if (direct == null && negatedPattern != null) {
            val mayBreak = bodyContainsBreak(body, id)
            val guardId = if (mayBreak) id else null
            val bindingsAfter =
                if (mayBreak) {
                    emptyList()
                } else {
                    patternBindingDeclarations(bindings)
                }
            val assumptions =
                bindings.flatMap { binding -> binding.assumptions.map { NfAssume(it, guardId) } } +
                    listOf(NfAssume(PatternSupport.nonNull(scope), guardId))
            (loop + bindingsAfter + assumptions).withOrigin(stmt)
        } else {
            loop
        }
    }

    private fun bodyContainsBreak(stmts: List<NfStmt>, loopId: Int): Boolean = stmts.any { s ->
        when (s) {
            is NfBreak -> s.loopId == loopId

            is NfIf -> bodyContainsBreak(s.thenStmts, loopId) || bodyContainsBreak(s.elseStmts, loopId)

            is NfScope -> bodyContainsBreak(s.body, loopId)

            is NfLoop -> bodyContainsBreak(s.prologue, loopId) || bodyContainsBreak(s.body, loopId)

            is NfTryCatch ->
                bodyContainsBreak(s.tryBody, loopId) ||
                    s.catches.any { bodyContainsBreak(it.body, loopId) } ||
                    bodyContainsBreak(s.finallyBody, loopId)

            is NfSwitch -> s.cases.any { bodyContainsBreak(it.body, loopId) }

            else -> false
        }
    }

    private fun instancePattern(expression: Expression): Pair<InstanceOfExpr, PatternExpr>? {
        val inner = if (expression is EnclosedExpr) expression.inner else expression
        val instanceOf = inner as? InstanceOfExpr ?: return null
        val pattern = instanceOf.pattern.orElse(null) ?: return null
        return instanceOf to pattern
    }

    /** Whether evaluating [e] twice is guaranteed side-effect free (a plain name or a
     *  field chain rooted at one). Everything else (calls, allocations, array/index
     *  expressions) is atomized into a fresh local before a pattern test so the
     *  condition and its bindings share one evaluation. */
    private fun isPurePatternScope(e: Expression): Boolean = when (e) {
        is NameExpr, is ThisExpr -> true
        is EnclosedExpr -> isPurePatternScope(e.inner)
        is FieldAccessExpr -> isPurePatternScope(e.scope)
        else -> false
    }

    private fun atomizePatternScope(
        scope: Expression,
        origin: Node?,
    ): Pair<List<NfStmt>, Expression> {
        if (isPurePatternScope(scope)) return emptyList<NfStmt>() to scope
        val (name, capture) = capturePatternScope(scope, origin)
        return listOf(capture) to NameExpr(name)
    }

    private fun capturePatternScope(scope: Expression, origin: Node?): Pair<String, NfAssign> {
        val name = "\$pat${tmpCounter++}"
        val inferred = try {
            scope.calculateResolvedType()
        } catch (e: Exception) {
            null
        }
        val capture = NfAssign(NfLocal(name, null, inferred), scope)
        capture.origin = origin
        return name to capture
    }

    /** Captures an impure loop pattern scope into a fresh temp as a condition-prefix
     *  statement (evaluated on every loop-condition check). */
    private fun loopPatternScope(
        scope: Expression,
        origin: Node?,
    ): Pair<List<NfStmt>, Expression> {
        if (isPurePatternScope(scope)) return emptyList<NfStmt>() to scope
        val (name, capture) = capturePatternScope(scope, origin)
        return listOf(capture) to NameExpr(name)
    }

    private fun patternBindingDeclarations(bindings: List<PatternSupport.Binding>): List<NfStmt> =
        bindings.map {
            val resolved = PatternSupport.resolvedCastType(it.type)
            NfAssign(NfLocal(it.name, it.type, resolved), it.value)
        }

    private fun patternAssumptions(
        bindings: List<PatternSupport.Binding>,
        scope: Expression,
    ): List<NfStmt> =
        bindings.flatMap { binding -> binding.assumptions.map { NfAssume(it) } } +
            listOf(NfAssume(PatternSupport.nonNull(scope)))

    private fun normalizeBranch(
        body: Statement?,
        bindings: List<PatternSupport.Binding>,
        scope: Expression,
    ): List<NfStmt> {
        if (body == null) return emptyList()
        return patternBindingDeclarations(bindings) +
            patternAssumptions(bindings, scope) +
            normalizeBody(body)
    }

    /** Conservative syntactic check: [stmt] always completes abruptly (JLS 14.22). */
    private fun cannotCompleteNormally(stmt: Statement?): Boolean = when (stmt) {
        is ReturnStmt, is ThrowStmt, is BreakStmt, is ContinueStmt -> true

        is BlockStmt -> stmt.statements.isNotEmpty() && cannotCompleteNormally(stmt.statements.last())

        is IfStmt ->
            stmt.elseStmt.isPresent &&
            cannotCompleteNormally(stmt.thenStmt) && cannotCompleteNormally(stmt.elseStmt.get())

        else -> false
    }

    private fun normalizeTry(stmt: TryStmt): List<NfStmt> {
        val tryBody = normalizeBody(stmt.tryBlock)
        val catches = stmt.catchClauses.map { c ->
            val param = c.parameter
            // the catch type may be a union `A | B`; the engine handles each via a
            // fresh sort but for v2 we pass the first (or the union) type text.
            NfCatchClause(param.type, param.nameAsString, normalizeBody(c.body))
        }
        val finallyBody = stmt.finallyBlock.map { normalizeBody(it) }.orElse(emptyList())
        return listOf(NfTryCatch(tryBody, catches, finallyBody)).withOrigin(stmt)
    }

    /**
     * Lowers the JML statements the engine models (`assert*`/`assume*`, and `set`
     * as a ghost assignment, see [normalizeSet]) and rejects the remaining kinds.
     *
     * `hence_by` is a proof obligation the engine has no model for. Returning an
     * empty list for it would silently drop the statement, so it is rejected with
     * the statement's own source range instead.
     */
    private fun normalizeJmlStmt(stmt: JmlExpressionStmt): List<NfStmt> =
        when (stmt.kind) {
            JmlExpressionStmt.JmlStmtKind.ASSERT,
            JmlExpressionStmt.JmlStmtKind.ASSERT_REDUNDANTLY,
            -> listOf(NfAssert(stmt.expression))

            JmlExpressionStmt.JmlStmtKind.ASSUME,
            JmlExpressionStmt.JmlStmtKind.ASSUME_REDUNDANTLY,
            -> listOf(NfAssume(stmt.expression))

            JmlExpressionStmt.JmlStmtKind.SET -> normalizeSet(stmt)

            JmlExpressionStmt.JmlStmtKind.HENCE_BY,
            JmlExpressionStmt.JmlStmtKind.HENCE_BY_REDUNDANTLY,
            -> throw UnsupportedFeatureException(
                "unsupported: JML `hence_by` statements (`//@ hence_by e;`) are not " +
                    "modeled; the engine verifies pre/postconditions, not proof obligations",
                stmt.range.orElse(null)
            )

            null -> throw UnsupportedFeatureException(
                "unsupported: JML statement without a recognized keyword",
                stmt.range.orElse(null)
            )
        }.withOrigin(stmt)

    /**
     * `//@ set x = e;` assigns a ghost variable. Only a plain assignment to a name
     * (a ghost field of `this` or a local) is supported; the right-hand side is a
     * specification expression and is translated as one ([NfAssign.ghost]).
     */
    private fun normalizeSet(stmt: JmlExpressionStmt): List<NfStmt> {
        val assign = stmt.expression as? AssignExpr
        val target = assign?.target
        if (assign == null || assign.operator != AssignExpr.Operator.ASSIGN ||
            !(target is NameExpr || (target is FieldAccessExpr && target.scope is ThisExpr))
        ) {
            throw UnsupportedFeatureException(
                "unsupported: JML `set` statement other than `set x = e;` or `set this.x = e;`",
                stmt.range.orElse(null)
            )
        }
        val name = if (target is NameExpr) target.nameAsString else (target as FieldAccessExpr).nameAsString
        // `set` may only assign ghost variables (JML reference manual, 12.2): a Java
        // field or local would get a value the code never stores
        val type = stmt.findAncestor(com.github.javaparser.ast.body.TypeDeclaration::class.java).orElse(null)
        val ghostNames = type?.members
            ?.filterIsInstance<com.github.javaparser.ast.jml.body.JmlFieldDeclaration>()
            ?.filter { f -> f.decl.modifiers.any { it.keyword.asString() == "ghost" } }
            ?.flatMap { f -> f.decl.variables.map { it.nameAsString } }
        if (ghostNames != null && name !in ghostNames) {
            throw UnsupportedFeatureException(
                "unsupported: JML `set` on `$name`, which is not a ghost field of the enclosing " +
                    "type (`set` may only assign ghost variables; ghost locals are not modeled)",
                stmt.range.orElse(null)
            )
        }
        val location = if (target is NameExpr) NfLocal(name, null) else NfField("this", "this.$name", ThisExpr())
        return listOf(NfAssign(location, assign.value, ghost = true))
    }

    /**
     * Encodes a refining region as a Hoare triple at the region's program point:
     * `requires` clauses are assumed on entry, the region's statements are executed,
     * and the `ensures` clauses are asserted on exit. Other clause kinds are rejected
     * by [io.github.jmltoolkit.vcg.Vcg.validateSupported].
     */
    private fun normalizeRefining(region: JmlRefiningStmt): List<NfStmt> {
        val result = mutableListOf<NfStmt>()
        for (contract in region.contracts) {
            result += refiningClauseExpressions(contract, REFINING_REQUIRES).map {
                NfAssume(it).also { s -> s.origin = region }
            }
        }
        result += region.statements.flatMap { normalizeStmt(it) }
        for (contract in region.contracts) {
            result += refiningClauseExpressions(contract, REFINING_ENSURES).map {
                NfAssert(it).also { s -> s.origin = region }
            }
        }
        return result
    }

    private fun refiningClauseExpressions(
        contract: com.github.javaparser.ast.jml.clauses.JmlContract,
        kinds: Set<JmlClauseKeyword>
    ): List<Expression> {
        val result = mutableListOf<Expression>()
        for (clause in contract.clauses) {
            when (clause) {
                is JmlSimpleExprClause -> if (clause.kind.value in kinds) result += clause.expression
                is JmlMultiExprClause -> if (clause.kind.value in kinds) result += clause.expressions
                is JmlLabeledClause -> if (clause.kind.value in kinds) result += clause.expression
            }
        }
        return result
    }

    private fun normalizeExprStmt(stmt: ExpressionStmt): List<NfStmt> =
        normalizeExpression(stmt.expression).withOrigin(stmt)

    private fun normalizeExpression(e: Expression): List<NfStmt> = when {
            e is AssignExpr -> normalizeAssign(e)

            e is UnaryExpr && e.operator == UnaryExpr.Operator.POSTFIX_INCREMENT -> normalizeIncDec(e, +1)

            e is UnaryExpr && e.operator == UnaryExpr.Operator.POSTFIX_DECREMENT -> normalizeIncDec(e, -1)

            e is UnaryExpr && e.operator == UnaryExpr.Operator.PREFIX_INCREMENT -> normalizeIncDec(e, +1)

            e is UnaryExpr && e.operator == UnaryExpr.Operator.PREFIX_DECREMENT -> normalizeIncDec(e, -1)

            e is VariableDeclarationExpr -> e.variables.flatMap { normalizeDeclarator(it) }

            e is MethodCallExpr -> listOf(NfCall(e))

            else -> throw UnsupportedFeatureException(
                "Expression statement not supported: ${e.javaClass.simpleName}",
                e.range.orElse(null)
            )
        }

    private fun isIncDec(e: Expression): Boolean =
        e is UnaryExpr && (
            e.operator == UnaryExpr.Operator.POSTFIX_INCREMENT ||
            e.operator == UnaryExpr.Operator.POSTFIX_DECREMENT ||
            e.operator == UnaryExpr.Operator.PREFIX_INCREMENT ||
            e.operator == UnaryExpr.Operator.PREFIX_DECREMENT
        )

    /** Java evaluates the assignment target (array reference/receiver, then array
     *  index) before the right-hand side. Impure target parts are hoisted into
     *  fresh locals so the read in a compound assignment and the store share one
     *  evaluation (JLS 15.26.1/15.26.2). */
    private fun normalizeAssign(e: AssignExpr): List<NfStmt> {
        val pre = mutableListOf<NfStmt>()
        val tgt = hoistTargetForRead(e.target, pre)
        if (e.operator == AssignExpr.Operator.ASSIGN) {
            pre += NfAssign(target(tgt), e.value)
            return pre
        }
        val value = e.value.clone()
        val op = when (e.operator) {
            AssignExpr.Operator.PLUS -> BinaryExpr.Operator.PLUS
            AssignExpr.Operator.MINUS -> BinaryExpr.Operator.MINUS
            AssignExpr.Operator.MULTIPLY -> BinaryExpr.Operator.MULTIPLY
            AssignExpr.Operator.DIVIDE -> BinaryExpr.Operator.DIVIDE
            AssignExpr.Operator.REMAINDER -> BinaryExpr.Operator.REMAINDER
            AssignExpr.Operator.BINARY_AND -> BinaryExpr.Operator.BINARY_AND
            AssignExpr.Operator.BINARY_OR -> BinaryExpr.Operator.BINARY_OR
            AssignExpr.Operator.XOR -> BinaryExpr.Operator.XOR
            AssignExpr.Operator.LEFT_SHIFT -> BinaryExpr.Operator.LEFT_SHIFT
            AssignExpr.Operator.SIGNED_RIGHT_SHIFT -> BinaryExpr.Operator.SIGNED_RIGHT_SHIFT
            AssignExpr.Operator.UNSIGNED_RIGHT_SHIFT -> BinaryExpr.Operator.UNSIGNED_RIGHT_SHIFT
            else -> throw UnsupportedFeatureException("${e.operator}", e.range.orElse(null))
        }
        pre += NfAssign(target(tgt), BinaryExpr(tgt, value, op))
        return pre
    }

    private fun normalizeIncDec(e: UnaryExpr, delta: Int): List<NfStmt> {
        val pre = mutableListOf<NfStmt>()
        val tgt = hoistTargetForRead(e.expression, pre)
        pre += incDec(tgt, delta)
        return pre
    }

    private fun isSimpleTargetExpr(e: Expression): Boolean = when (e) {
        is NameExpr, is ThisExpr -> true
        is EnclosedExpr -> isSimpleTargetExpr(e.inner)
        is FieldAccessExpr -> isSimpleTargetExpr(e.scope)
        is ArrayAccessExpr -> isSimpleTargetExpr(e.name) && !isImpureExpr(e.index)
        else -> false
    }

    private fun isImpureExpr(e: Expression?): Boolean {
        if (e == null) return false
        if (e is MethodCallExpr || e is ObjectCreationExpr || e is AssignExpr ||
            (e is UnaryExpr && isIncDec(e))
        ) {
            return true
        }
        return e.findAll(Expression::class.java).any {
            it is MethodCallExpr || it is ObjectCreationExpr || it is AssignExpr ||
                (it is UnaryExpr && isIncDec(it))
        }
    }

    private fun hoistTemp(
        expr: Expression,
        out: MutableList<NfStmt>,
        kind: String,
        intType: Boolean = false,
    ): Expression {
        val name = "\$$kind${tmpCounter++}"
        val declared = if (intType) com.github.javaparser.ast.type.PrimitiveType.intType() else null
        if (isIncDec(expr)) {
            val u = expr as UnaryExpr
            val prefix = u.operator == UnaryExpr.Operator.PREFIX_INCREMENT ||
                u.operator == UnaryExpr.Operator.PREFIX_DECREMENT
            val delta = if (
                u.operator == UnaryExpr.Operator.POSTFIX_INCREMENT ||
                u.operator == UnaryExpr.Operator.PREFIX_INCREMENT
            ) {
                1
            } else {
                -1
            }
            if (prefix) {
                out.addAll(incDec(u.expression, delta))
                val inferred = try { expr.calculateResolvedType() } catch (ex: Exception) { null }
                out.add(NfAssign(NfLocal(name, declared, inferred), attachedClone(u.expression, u)))
            } else {
                val inferred = try { expr.calculateResolvedType() } catch (ex: Exception) { null }
                out.add(NfAssign(NfLocal(name, declared, inferred), attachedClone(u.expression, u)))
                out.addAll(incDec(u.expression, delta))
            }
            return NameExpr(name)
        }
        val inferred = try {
            expr.calculateResolvedType()
        } catch (ex: Exception) {
            null
        }
        out.add(NfAssign(NfLocal(name, declared, inferred), expr))
        return NameExpr(name)
    }

    private fun hoistTargetForRead(t: Expression, out: MutableList<NfStmt>): Expression =
        when (t) {
            is ArrayAccessExpr -> {
                val base =
                    if (isSimpleTargetExpr(t.name)) {
                        t.name
                    } else {
                        hoistTemp(t.name, out, "arr")
                    }
                val index =
                    if (isImpureExpr(t.index)) {
                        hoistTemp(t.index, out, "ix", intType = true)
                    } else {
                        t.index
                    }
                val access = ArrayAccessExpr(attachedClone(base, t), attachedClone(index, t))
                access.setParentNode(t.parentNode.orElse(t))
                access
            }

            is FieldAccessExpr -> {
                val recv =
                    if (isSimpleTargetExpr(t.scope)) {
                        t.scope
                    } else {
                        hoistTemp(t.scope, out, "obj")
                    }
                val access = FieldAccessExpr(attachedClone(recv, t), t.nameAsString)
                access.setParentNode(t.parentNode.orElse(t))
                access
            }

            else -> attachedClone(t, t)
        }

    private fun incDecOperator(e: UnaryExpr): BinaryExpr.Operator =
        if (e.operator == UnaryExpr.Operator.POSTFIX_INCREMENT || e.operator == UnaryExpr.Operator.PREFIX_INCREMENT) {
            BinaryExpr.Operator.PLUS
        } else {
            BinaryExpr.Operator.MINUS
        }

    /** An array element target whose index expression has side effects (a call, an
     *  assignment, an increment, an allocation). */
    private fun hasImpureIndex(t: Expression): Boolean {
        val access = t as? ArrayAccessExpr ?: return false
        val index = access.index
        return index.findAll(Expression::class.java).any {
            it is MethodCallExpr || it is AssignExpr || it is ObjectCreationExpr ||
                (it is UnaryExpr && isIncDec(it))
        }
    }

    /**
     * `a[f()] op= e` / `a[f()]++`: Java evaluates the index once (JLS 15.26.2), so it
     * is captured in a fresh `int` local first; the read and the store then use it.
     * The [value] lambda builds the stored value from the element read through the temp.
     */
    private fun hoistedIndexUpdate(target: ArrayAccessExpr, value: (ArrayAccessExpr) -> Expression): List<NfStmt> {
        val tmp = "\$ix${tmpCounter++}"
        val capture = NfAssign(NfLocal(tmp, com.github.javaparser.ast.type.PrimitiveType.intType()), target.index)
        val access = ArrayAccessExpr(attachedClone(target.name, target), NameExpr(tmp))
        access.setParentNode(target.parentNode.orElse(target))
        return listOf(capture, NfAssign(NfArray(key(target.name), NameExpr(tmp)), value(access)))
    }

    /** A clone kept attached to [anchor]'s parent chain so symbol resolution keeps
     *  working on synthesized expressions. */
    private fun attachedClone(expr: Expression, anchor: Node): Expression {
        val copy = expr.clone()
        copy.setParentNode(anchor.parentNode.orElse(anchor))
        return copy
    }

    private fun incDec(target: Expression, delta: Int): List<NfStmt> {
        val one = IntegerLiteralExpr(Math.abs(delta).toString())
        val op = if (delta > 0) BinaryExpr.Operator.PLUS else BinaryExpr.Operator.MINUS
        return listOf(NfAssign(target(target), BinaryExpr(attachedClone(target, target), one, op)))
    }

    private fun normalizeDeclarator(v: VariableDeclarator): List<NfStmt> =
        if (v.initializer.isPresent) {
            // `T[] a = {e0, e1, ...}` is rewritten to the equivalent creation
            // `new T[]{e0, e1, ...}`: the initializer has no type of its own, and
            // the ArrayCreationExpr path binds the length and every element store.
            // The creation is installed on the declarator (still attached to the
            // compilation unit) so symbol resolution keeps working.
            val initializer = v.initializer.get()
            if (initializer is ArrayInitializerExpr && v.type is ArrayType) {
                val arrayType = v.type.asArrayType()
                if (arrayType.componentType is ArrayType) {
                    throw UnsupportedFeatureException(
                        "unsupported: multi-dimensional array initializer ${v.nameAsString}: $initializer",
                        v.range.orElse(null)
                    )
                }
                val creation = ArrayCreationExpr(
                    arrayType.componentType.clone(),
                    NodeList(ArrayCreationLevel()),
                    initializer
                )
                v.setInitializer(creation)
                return listOf(NfAssign(NfLocal(v.nameAsString, v.type), creation))
            }
            // keep the original initializer: it stays attached to its compilation
            // unit, so symbol resolution (e.g. `new int[a.length]`) still works
            listOf(NfAssign(NfLocal(v.nameAsString, v.type), initializer))
        } else {
            listOf(NfHavoc(NfLocal(v.nameAsString, v.type)))
        }

    /** `x op= e` becomes `x = x op e`. The plain `=` returns the value expression
     *  itself (kept attached to its compilation unit), while a compound
     *  assignment must clone the operands, since the synthesized `x op e` tree
     *  re-parents them. */
    private fun normalizeAssignValue(e: AssignExpr, read: Expression = attachedClone(e.target, e)): Expression {
        if (e.operator == AssignExpr.Operator.ASSIGN) return e.value
        val value = e.value.clone()
        val op = when (e.operator) {
            AssignExpr.Operator.PLUS -> BinaryExpr.Operator.PLUS
            AssignExpr.Operator.MINUS -> BinaryExpr.Operator.MINUS
            AssignExpr.Operator.MULTIPLY -> BinaryExpr.Operator.MULTIPLY
            AssignExpr.Operator.DIVIDE -> BinaryExpr.Operator.DIVIDE
            AssignExpr.Operator.REMAINDER -> BinaryExpr.Operator.REMAINDER
            AssignExpr.Operator.BINARY_AND -> BinaryExpr.Operator.BINARY_AND
            AssignExpr.Operator.BINARY_OR -> BinaryExpr.Operator.BINARY_OR
            AssignExpr.Operator.XOR -> BinaryExpr.Operator.XOR
            AssignExpr.Operator.LEFT_SHIFT -> BinaryExpr.Operator.LEFT_SHIFT
            AssignExpr.Operator.SIGNED_RIGHT_SHIFT -> BinaryExpr.Operator.SIGNED_RIGHT_SHIFT
            AssignExpr.Operator.UNSIGNED_RIGHT_SHIFT -> BinaryExpr.Operator.UNSIGNED_RIGHT_SHIFT
            else -> throw UnsupportedFeatureException("${e.operator}", e.range.orElse(null))
        }
        return BinaryExpr(read, value, op)
    }

    private fun target(t: Expression): NfLocation = when (t) {
        is NameExpr -> NfLocal(t.nameAsString, null)

        is FieldAccessExpr -> NfField(t.scope.toString(), key(t), t.scope)

        is ArrayAccessExpr -> NfArray(key(t.name), t.index)

        else -> throw UnsupportedFeatureException(
            "Assignment target: ${t.javaClass.simpleName}",
            t.range.orElse(null)
        )
    }

    /** Stable key for a location, used to identify heap locations across versions. */
    fun key(e: Expression): String = when (e) {
        is NameExpr -> e.nameAsString

        is FieldAccessExpr ->
            if (e.scope is ThisExpr || e.scope.toString() == "this") {
                "this." + e.nameAsString
            } else {
                e.toString()
            }

        is ThisExpr -> "this"

        else -> e.toString()
    }

    private fun normalizeFor(stmt: ForStmt): List<NfStmt> {
        val id = nextId()
        val res = mutableListOf<NfStmt>()
        for (init in stmt.initialization) {
            val initStmts = when (init) {
                is VariableDeclarationExpr -> init.variables.flatMap { normalizeDeclarator(it) }
                else -> normalizeExpression(init)
            }
            res.addAll(initStmts.withOrigin(stmt))
        }
        val cond = stmt.compare.orElse(BooleanLiteralExpr(true))
        breakStack.addLast(id)
        continueStack.addLast(id)
        val body = mutableListOf<NfStmt>()
        body.addAll(normalizeBody(stmt.body))
        val bodySize = body.size
        for (update in stmt.update) {
            body.addAll(normalizeExpression(update).withOrigin(stmt))
        }
        continueStack.removeLast()
        breakStack.removeLast()
        res.add(NfLoop(stmt, cond, body, id, updateCount = body.size - bodySize))
        return res.withOrigin(stmt)
    }

    private fun normalizeDo(stmt: DoStmt): List<NfStmt> {
        // do B while (c);  ~~>  B; while (c) { B }
        // The first copy is the loop's prologue (not a sibling statement), so a
        // `break`/`continue` in it is honored by the engine as targeting this loop.
        val id = nextId()
        breakStack.addLast(id)
        continueStack.addLast(id)
        // normalize the attached body once; the same IR statements are executed as
        // the prologue and as the loop body (no detached AST clone)
        val body = normalizeBody(stmt.body)
        continueStack.removeLast()
        breakStack.removeLast()
        return listOf(NfLoop(stmt, stmt.condition, body, id, prologue = body)).withOrigin(stmt)
    }

    private fun normalizeForEach(s: ForEachStmt): List<NfStmt> {
        // Only array operands reach this point: `Vcg.checkSupported` rejects a
        // non-array (`Iterable`/collection) operand, whose iteration cannot be
        // modeled by an index loop.
        // for (T x : arr) BODY  ~~>
        //   int $i = 0; while ($i < arr.length) { T x = arr[$i]; BODY; $i = $i + 1; }
        // Java evaluates the operand once, before the first iteration (JLS 14.14.2).
        // Reading a plain local by name each iteration is only equivalent when the body
        // never reassigns it; otherwise (and for every non-name operand such as a field
        // or a call) the array reference is captured in a fresh local first.
        val res = mutableListOf<NfStmt>()
        val iterable = s.iterable
        val plainLocal =
            iterable is NameExpr &&
                !isFieldNameExpr(iterable) &&
                !assignsLocation(s.body, key(iterable))
        val iterKey =
            if (plainLocal) {
                key(iterable)
            } else {
                val captured = "\$arr${tmpCounter++}"
                val inferred = try {
                    iterable.calculateResolvedType()
                } catch (e: Exception) {
                    null
                }
                res.add(NfAssign(NfLocal(captured, null, inferred), iterable).apply { origin = s })
                captured
            }
        val i = "\$idx${tmpCounter++}"
        val v = s.variable.variables[0]
        val varName = v.nameAsString
        val id = nextId()
        breakStack.addLast(id)
        continueStack.addLast(id)
        val body = normalizeBody(s.body)
        continueStack.removeLast()
        breakStack.removeLast()
        val cond = BinaryExpr(
            NameExpr(i),
            FieldAccessExpr(NameExpr(iterKey), "length"),
            BinaryExpr.Operator.LESS
        )
        val loopBody = listOf<NfStmt>(
            NfAssign(
                NfLocal(varName, v.type),
                ArrayAccessExpr(NameExpr(iterKey), NameExpr(i))
            ).apply { origin = s }
        ) + body + listOf(
            NfAssign(
                // the desugared index variable is always an `int` (JLS 14.14.2);
                // typing it explicitly keeps its SMT sort mode-correct (BV32 in
                // BOUNDED) instead of the `Int` fallback of a typeless local
                NfLocal(i, com.github.javaparser.ast.type.PrimitiveType.intType()),
                BinaryExpr(NameExpr(i), IntegerLiteralExpr("1"), BinaryExpr.Operator.PLUS)
            ).apply { origin = s }
        )
        res.add(
            NfAssign(
                NfLocal(i, com.github.javaparser.ast.type.PrimitiveType.intType()),
                IntegerLiteralExpr("0")
            ).apply { origin = s }
        )
        res.add(NfLoop(s, cond, loopBody, id, indexVar = i, updateCount = 1).apply { origin = s })
        return res
    }

    private fun isFieldNameExpr(e: NameExpr): Boolean = try {
        e.resolve() is com.github.javaparser.resolution.declarations.ResolvedFieldDeclaration
    } catch (ex: Exception) {
        false
    }

    /** Whether [body] assigns the location [location] (a [key]); `x` and `this.x` match. */
    private fun assignsLocation(body: Statement, location: String): Boolean {
        val norm = location.removePrefix("this.")
        return body.findAll(AssignExpr::class.java).any { key(it.target).removePrefix("this.") == norm }
    }

    private fun normalizeSwitch(s: SwitchStmt): List<NfStmt> {
        if (s.entries.any { entry -> entry.labels.any { PatternSupport.isPattern(it) } || entry.guard.isPresent }) {
            return normalizePatternSwitch(s)
        }
        // Preserve Java fall-through: the engine lowers the case groups as sequential
        // guarded groups with a `started` flag; a `break` inside a case terminates the
        // whole switch and is encoded as a switch-scoped break (NfBreak(switchId)).
        // Only the *break* stack receives the switch id: a `continue` inside a case
        // still targets the enclosing loop.
        val switchId = nextId()
        val cases = mutableListOf<NfSwitchCase>()
        for (entry in s.entries) {
            breakStack.addLast(switchId) // so case `break` targets the switch
            val body = entry.statements.flatMap { normalizeStmt(it) }
            breakStack.removeLast()
            // An arrow entry (`case 1 -> stmt`, `case 1 -> { ... }`, `case 1 -> throw ...`)
            // never falls through into the next group (JLS 14.11.2): the arm completes
            // the switch. Without the implicit break the `started` flag would let every
            // later group run, so store `b` of `case 2 -> b = 2;` under `s == 1` too.
            cases.add(
                NfSwitchCase(
                    entry.labels.toList(),
                    if (entry.type == SwitchEntry.Type.STATEMENT_GROUP) {
                        body
                    } else {
                        body + NfBreak(switchId).apply { origin = entry }
                    }
                )
            )
        }
        return listOf(NfSwitch(s.selector, cases, switchId)).withOrigin(s)
    }

    /**
     * Pattern switches are lowered to an if/else chain: each case tests the selector
     * against its pattern, binds the pattern variables, optionally checks the `when`
     * guard, and runs the (break-terminated) case body. Pattern switch fall-through is
     * rejected; the corpus cases all use `break`. An arrow entry has no fall-through
     * of its own (JLS 14.11.2), so it needs no trailing `break`.
     *
     * Every label of a multi-pattern case contributes its own match condition; the
     * group matches on their disjunction. A multi-pattern label may not declare
     * pattern variables (JLS 21 §14.11.1), so such a group has no bindings; a body or
     * guard that mentions one of the syntactically declared (but definitively
     * unmatched) variables is rejected instead of being left unbound.
     *
     * The `default` group is modeled as the chain's final `else`, which is exact only
     * when it is the *last* group: Java evaluates `default` when no label matched and
     * then falls through into the groups that follow it. Any other position would
     * silently drop those groups, so it is rejected.
     */
    private fun normalizePatternSwitch(s: SwitchStmt): List<NfStmt> {
        // The if/else chain is wrapped in a switch node with a single `default`
        // group, so a `break` nested inside a case body (`if (c) break;`) targets
        // this switch — not an enclosing loop — and the engine resets its flag.
        val switchId = nextId()
        // Atomize the selector once: the switch lowering and every case condition /
        // binding refer to the same temp, never re-evaluating a selector call.
        val selName = "\$pat${tmpCounter++}"
        val inferred = try {
            s.selector.calculateResolvedType()
        } catch (e: Exception) {
            null
        }
        val selectorCapture = NfAssign(NfLocal(selName, null, inferred), s.selector).apply { origin = s }
        val selectorExpr = NameExpr(selName)
        breakStack.addLast(switchId)
        try {
            val chain = patternSwitchChain(s, selectorExpr)
            return (
                listOf(selectorCapture) +
                listOf(NfSwitch(selectorExpr, listOf(NfSwitchCase(emptyList(), chain)), switchId))
            )
                .withOrigin(s)
        } finally {
            breakStack.removeLast()
        }
    }

    private fun patternSwitchChain(s: SwitchStmt, selectorExpr: Expression): List<NfStmt> {
        val defaultEntries = s.entries.filter { it.labels.isEmpty() }
        if (defaultEntries.size > 1) {
            throw UnsupportedFeatureException(
                "unsupported: pattern switch with ${defaultEntries.size} `default` groups",
                defaultEntries[1].range.orElse(null)
            )
        }
        val defaultEntry = defaultEntries.firstOrNull()
        var otherwise = emptyList<NfStmt>()
        if (defaultEntry != null) {
            if (s.entries.last() !== defaultEntry) {
                throw UnsupportedFeatureException(
                    "unsupported: pattern switch whose `default` group is not the last group; " +
                        "the if/else lowering cannot model the fall-through out of `default` " +
                        "(move `default` to the end of the switch)",
                    defaultEntry.range.orElse(null)
                )
            }
            if (defaultEntry.guard.isPresent) {
                throw UnsupportedFeatureException(
                    "unsupported: `when` guard on a `default` group of a pattern switch",
                    defaultEntry.range.orElse(null)
                )
            }
            otherwise = defaultEntry.statements.filterNot { it is BreakStmt }.flatMap { normalizeStmt(it) }
        }
        for (entry in s.entries.reversed()) {
            if (entry.labels.isEmpty()) continue
            val arrow = entry.type != SwitchEntry.Type.STATEMENT_GROUP
            if (!arrow && entry.statements.isNotEmpty() && entry.statements.last() !is BreakStmt) {
                throw UnsupportedFeatureException(
                    "unsupported: pattern switch fall-through is not modeled",
                    entry.range.orElse(null)
                )
            }
            val patterns = entry.labels.map { label ->
                label as? PatternExpr ?: throw UnsupportedFeatureException(
                    "unsupported: pattern switch labels must be patterns: $label",
                    entry.range.orElse(null)
                )
            }
            val bindings =
                if (patterns.size == 1) {
                    PatternSupport.bindings(patterns[0], selectorExpr)
                } else {
                    rejectMultiPatternBindings(entry, patterns)
                    emptyList()
                }
            var condition = PatternSupport.condition(patterns[0], selectorExpr)
            for (pattern in patterns.drop(1)) {
                condition = BinaryExpr(condition, PatternSupport.condition(pattern, selectorExpr), BinaryExpr.Operator.OR)
            }
            val header =
                patternBindingDeclarations(bindings) +
                    bindings.flatMap { binding -> binding.assumptions.map { NfAssume(it) } } +
                    listOf<NfStmt>(NfAssume(PatternSupport.nonNull(selectorExpr)))
            val body = entry.statements
                .filterNot { it is BreakStmt }
                .flatMap { normalizeStmt(it) }
            val guard = entry.guard.orElse(null)
            if (guard != null) {
                // Bindings live in the branch environment before the guard runs; a
                // false guard falls through to the remaining cases.
                val guarded = listOf(NfIf(guard, body, otherwise)).withOrigin(entry)
                otherwise = listOf(NfIf(condition, header + guarded, otherwise)).withOrigin(entry)
            } else {
                otherwise = listOf(NfIf(condition, header + body, otherwise)).withOrigin(entry)
            }
        }
        return otherwise
    }

    /**
     * Rejects a multi-pattern case group that mentions a variable declared by one of
     * its patterns. Such a variable is not definitely matched (another alternative may
     * have matched), so Java forbids its use in the group and no single binding exists;
     * leaving the name unbound would make the engine read an unrelated location.
     */
    private fun rejectMultiPatternBindings(entry: SwitchEntry, patterns: List<PatternExpr>) {
        val names = patterns
            .flatMap { pattern -> pattern.findAll(TypePatternExpr::class.java).mapNotNull { it.name?.identifier } }
            .toSet()
        if (names.isEmpty()) return
        val nodes: List<Node> = listOfNotNull(entry.guard.orElse(null)) + entry.statements
        val mentioned = nodes.any { node -> node.findAll(NameExpr::class.java).any { it.nameAsString in names } }
        if (mentioned) {
            throw UnsupportedFeatureException(
                "unsupported: multi-pattern switch case uses the pattern variable(s) " +
                    "${names.joinToString(", ")}; a multi-pattern label does not bind its " +
                    "variables, so split the labels into separate `case` groups",
                entry.range.orElse(null)
            )
        }
    }
}
