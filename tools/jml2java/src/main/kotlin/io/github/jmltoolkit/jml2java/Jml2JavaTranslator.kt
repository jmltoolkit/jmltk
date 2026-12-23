/* This file is part of jmltoolkit project - https://github.com/jmltoolkit
 * jmltk is licensed under the Lesser GNU General Public License Version 2 and Apache License
 * SPDX-License-Identifier: LGPL-3.0-or-later Apache-2.0
 */
package io.github.jmltoolkit.jml2java

import com.github.javaparser.ast.ArrayCreationLevel
import com.github.javaparser.ast.Modifier
import com.github.javaparser.ast.NodeList
import com.github.javaparser.ast.body.VariableDeclarator
import com.github.javaparser.ast.expr.*
import com.github.javaparser.ast.jml.expr.JmlExpression
import com.github.javaparser.ast.jml.expr.JmlLetExpr
import com.github.javaparser.ast.jml.expr.JmlMultiCompareExpr
import com.github.javaparser.ast.jml.expr.JmlQuantifiedExpr
import com.github.javaparser.ast.jml.expr.JmlQuantifiedVariable
import com.github.javaparser.ast.stmt.*
import com.github.javaparser.ast.type.PrimitiveType
import com.github.javaparser.ast.type.Type
import com.github.javaparser.ast.type.VarType
import com.github.javaparser.resolution.types.ResolvedType
import io.github.jmltoolkit.utils.JMLUtils
import io.github.jmltoolkit.utils.Pattern
import java.util.concurrent.atomic.AtomicInteger

/**
 * Translates JML expressions into equivalent Java statements and an expression.
 *
 * @author Alexander Weigl
 * @version 1 (04.10.22)
 */
class Jml2JavaTranslator {
    private val counter = AtomicInteger()

    private data class Translated(val statements: List<Statement>, val expr: Expression)

    fun accept(e: Expression?, arg: BlockStmt): Expression? {
        if (Jml2JavaFacade.containsJmlExpression(e)) {
            val translated = translateExpression(e!!)
            arg.statements.addAll(translated.statements)
            return translated.expr
        }
        return e?.clone()
    }

    private fun createAssignmentAndAdd(e: Expression, arg: BlockStmt): Expression {
        arg.addAndGetStatement(createAssignmentFor(e))
        return NameExpr(targetForAssignment)
    }

    private fun createAssignmentFor(e: Expression): Statement {
        val decl = VariableDeclarationExpr(
            VariableDeclarator(
                VarType(),
                newTargetForAssignment(), e
            )
        )
        decl.addModifier(Modifier.DefaultKeyword.FINAL)
        return ExpressionStmt(decl)
    }

    private val targetForAssignment: SimpleName
        get() = SimpleName("_gen_" + counter.get())

    private fun newTargetForAssignment(): SimpleName {
        counter.getAndIncrement()
        return targetForAssignment
    }

    fun findPredicate(n: JmlQuantifiedExpr): Expression = n.expressions[n.expressions.size - 1]

    fun findUpperBound(n: JmlQuantifiedExpr, variable: String): Expression? {
        if (n.expressions.size == 3) return n.expressions[1]

        val e = findBound(n)

        if (e is JmlMultiCompareExpr) {
            if (e.expressions.size == 3 &&
                (e.expressions[1] as? NameExpr)?.nameAsString == variable
            ) {
                if (e.operators[1] == BinaryExpr.Operator.LESS) return e.expressions[2]
                if (e.operators[1] == BinaryExpr.Operator.LESS_EQUALS) {
                    return BinaryExpr(
                        e.expressions[2],
                        IntegerLiteralExpr("1"),
                        BinaryExpr.Operator.PLUS
                    )
                }
                throw IllegalStateException()
            }
        }

        val ph: Expression = NameExpr("_")
        run {
            val be = BinaryExpr(NameExpr(variable), ph, BinaryExpr.Operator.LESS)
            val pattern = Pattern(be)
            pattern.addPlaceholder(ph, "max")
            val result = pattern.find(e)
            if (result != null) return result["max"] as Expression?
        }

        run {
            val be = BinaryExpr(NameExpr(variable), ph, BinaryExpr.Operator.LESS_EQUALS)
            val pattern = Pattern(be)
            pattern.addPlaceholder(ph, "max")
            val result = pattern.find(e)
            if (result != null) {
                return BinaryExpr(
                    result["max"] as Expression?,
                    IntegerLiteralExpr("1"),
                    BinaryExpr.Operator.PLUS
                )
            }
        }

        run {
            val be = BinaryExpr(ph, NameExpr(variable), BinaryExpr.Operator.GREATER)
            val pattern = Pattern(be)
            pattern.addPlaceholder(ph, "max")
            val result = pattern.find(e)
            if (result != null) return result["max"] as Expression?
        }

        run {
            val be = BinaryExpr(ph, NameExpr(variable), BinaryExpr.Operator.GREATER_EQUALS)
            val pattern = Pattern(be)
            pattern.addPlaceholder(ph, "max")
            val result = pattern.find(e)
            if (result != null) {
                return BinaryExpr(
                    result["max"] as Expression?,
                    IntegerLiteralExpr("1"),
                    BinaryExpr.Operator.PLUS
                )
            }
        }

        return null
    }

    private fun newSymbol(prefix: String): String = prefix + counter.getAndIncrement()

    private fun translateChild(e: Expression): Pair<BlockStmt, Expression> {
        val translated = translateExpression(e)
        val block = BlockStmt()
        block.statements.addAll(translated.statements)
        return Pair(block, translated.expr)
    }

    private fun translateExpression(e: Expression): Translated {
        if (!Jml2JavaFacade.containsJmlExpression(e)) {
            return Translated(emptyList(), e.clone())
        }
        return when (e) {
            is JmlQuantifiedExpr -> translateQuantified(e)

            is JmlLetExpr -> translateLet(e)

            is JmlMultiCompareExpr -> translateExpression(JMLUtils.unroll(e))

            is BinaryExpr -> translateBinary(e)

            is UnaryExpr -> {
                val inner = translateExpression(e.expression)
                Translated(inner.statements, UnaryExpr(inner.expr, e.operator))
            }

            is EnclosedExpr -> {
                val inner = translateExpression(e.inner)
                Translated(inner.statements, EnclosedExpr(inner.expr))
            }

            is MethodCallExpr -> {
                val statements = mutableListOf<Statement>()
                val scope = e.scope.orElse(null)?.let {
                    val t = translateExpression(it)
                    statements.addAll(t.statements)
                    t.expr
                }
                val arguments = NodeList<Expression>()
                for (arg in e.arguments) {
                    val t = translateExpression(arg)
                    statements.addAll(t.statements)
                    arguments.add(t.expr)
                }
                val typeArguments = NodeList<Type>()
                e.typeArguments.orElse(null)?.forEach { typeArguments.add(it.clone()) }
                val call = MethodCallExpr(e.name.asString())
                call.setScope(scope)
                call.setArguments(arguments)
                if (typeArguments.isNotEmpty()) call.setTypeArguments(typeArguments)
                Translated(statements, call)
            }

            is FieldAccessExpr -> {
                val scope = translateExpression(e.scope)
                val access = FieldAccessExpr()
                access.setScope(scope.expr)
                access.setName(e.name.clone())
                Translated(scope.statements, access)
            }

            is CastExpr -> {
                val inner = translateExpression(e.expression)
                Translated(inner.statements, CastExpr(e.type.clone(), inner.expr))
            }

            is ConditionalExpr -> {
                val condition = translateExpression(e.condition)
                val thenExpr = translateExpression(e.thenExpr)
                val elseExpr = translateExpression(e.elseExpr)
                val statements = mutableListOf<Statement>()
                statements.addAll(condition.statements)
                statements.addAll(thenExpr.statements)
                statements.addAll(elseExpr.statements)
                Translated(statements, ConditionalExpr(condition.expr, thenExpr.expr, elseExpr.expr))
            }

            is ArrayAccessExpr -> {
                val name = translateExpression(e.name)
                val index = translateExpression(e.index)
                val statements = mutableListOf<Statement>()
                statements.addAll(name.statements)
                statements.addAll(index.statements)
                Translated(statements, ArrayAccessExpr(name.expr, index.expr))
            }

            is ArrayInitializerExpr -> {
                val statements = mutableListOf<Statement>()
                val values = NodeList<Expression>()
                for (value in e.values) {
                    val t = translateExpression(value)
                    statements.addAll(t.statements)
                    values.add(t.expr)
                }
                Translated(statements, ArrayInitializerExpr(values))
            }

            is ArrayCreationExpr -> {
                val statements = mutableListOf<Statement>()
                val levels = NodeList<ArrayCreationLevel>()
                for (level in e.levels) {
                    val dimension = level.dimension.orElse(null)
                    if (dimension != null) {
                        val t = translateExpression(dimension)
                        statements.addAll(t.statements)
                        val newLevel = ArrayCreationLevel()
                        newLevel.setDimension(t.expr)
                        newLevel.setAnnotations(NodeList(level.annotations.map { it.clone() }))
                        levels.add(newLevel)
                    } else {
                        levels.add(level.clone())
                    }
                }
                val initializer = e.initializer.orElse(null)?.let {
                    val t = translateExpression(it)
                    statements.addAll(t.statements)
                    t.expr as ArrayInitializerExpr
                }
                Translated(statements, ArrayCreationExpr(e.elementType.clone(), levels, initializer))
            }

            is ObjectCreationExpr -> {
                val statements = mutableListOf<Statement>()
                val scope = e.scope.orElse(null)?.let {
                    val t = translateExpression(it)
                    statements.addAll(t.statements)
                    t.expr
                }
                val arguments = NodeList<Expression>()
                for (arg in e.arguments) {
                    val t = translateExpression(arg)
                    statements.addAll(t.statements)
                    arguments.add(t.expr)
                }
                Translated(
                    statements,
                    ObjectCreationExpr(scope, e.type.clone(), arguments)
                )
            }

            is InstanceOfExpr -> {
                val expr = translateExpression(e.expression)
                Translated(
                    expr.statements,
                    InstanceOfExpr(expr.expr, e.type.clone(), e.pattern.orElse(null)?.clone())
                )
            }

            is AssignExpr -> {
                val target = translateExpression(e.target)
                val value = translateExpression(e.value)
                val statements = mutableListOf<Statement>()
                statements.addAll(target.statements)
                statements.addAll(value.statements)
                Translated(statements, AssignExpr(target.expr, value.expr, e.operator))
            }

            is JmlExpression -> throw IllegalArgumentException(
                "Unsupported JML expression: ${e::class.simpleName}"
            )

            is NameExpr, is LiteralExpr, is ThisExpr, is SuperExpr, is ClassExpr,
            is TypeExpr -> Translated(emptyList(), e.clone())

            else -> throw IllegalArgumentException(
                "Unsupported expression containing JML: ${e::class.simpleName}"
            )
        }
    }

    private fun translateBinary(n: BinaryExpr): Translated {
        val left = translateExpression(n.left)
        val right = translateExpression(n.right)
        val statements = mutableListOf<Statement>()
        statements.addAll(left.statements)
        statements.addAll(right.statements)
        return when (n.operator) {
            BinaryExpr.Operator.IMPLICATION -> Translated(
                statements,
                BinaryExpr(
                    UnaryExpr(EnclosedExpr(left.expr), UnaryExpr.Operator.LOGICAL_COMPLEMENT),
                    right.expr,
                    BinaryExpr.Operator.OR
                )
            )

            BinaryExpr.Operator.RIMPLICATION -> Translated(
                statements,
                BinaryExpr(
                    left.expr,
                    UnaryExpr(EnclosedExpr(right.expr), UnaryExpr.Operator.LOGICAL_COMPLEMENT),
                    BinaryExpr.Operator.OR
                )
            )

            BinaryExpr.Operator.EQUIVALENCE -> Translated(
                statements,
                BinaryExpr(left.expr, right.expr, BinaryExpr.Operator.EQUALS)
            )

            BinaryExpr.Operator.SUBTYPE, BinaryExpr.Operator.SUB_LOCK, BinaryExpr.Operator.SUB_LOCKE ->
                throw IllegalArgumentException("Unsupported operators.")

            else -> Translated(statements, BinaryExpr(left.expr, right.expr, n.operator))
        }
    }

    private fun translateQuantified(n: JmlQuantifiedExpr): Translated {
        if (n.variables.size == 1) {
            val binding = n.variables[0]
            if (binding is JmlQuantifiedVariable && binding.iterable.isPresent) {
                return translateElementQuantified(n, binding)
            }
        }
        return when (n.binder) {
            JmlQuantifiedExpr.JmlDefaultBinder.FORALL -> translateForall(n)

            JmlQuantifiedExpr.JmlDefaultBinder.EXISTS -> translateExists(n)

            JmlQuantifiedExpr.JmlDefaultBinder.SUM ->
                translateClassicAccumulate(n, "0", AssignExpr.Operator.PLUS)

            JmlQuantifiedExpr.JmlDefaultBinder.PRODUCT ->
                translateClassicAccumulate(n, "1", AssignExpr.Operator.MULTIPLY)

            JmlQuantifiedExpr.JmlDefaultBinder.NUM_OF -> translateClassicCount(n)

            else -> throw IllegalArgumentException("Unsupport quantifier " + n.binder)
        }
    }

    private fun translateElementQuantified(n: JmlQuantifiedExpr, binding: JmlQuantifiedVariable): Translated = when (n.binder) {
            JmlQuantifiedExpr.JmlDefaultBinder.FORALL -> translateElementForall(n, binding)

            JmlQuantifiedExpr.JmlDefaultBinder.EXISTS -> translateElementExists(n, binding)

            JmlQuantifiedExpr.JmlDefaultBinder.SUM ->
                translateElementAccumulate(n, binding, "0", AssignExpr.Operator.PLUS)

            JmlQuantifiedExpr.JmlDefaultBinder.PRODUCT ->
                translateElementAccumulate(n, binding, "1", AssignExpr.Operator.MULTIPLY)

            JmlQuantifiedExpr.JmlDefaultBinder.NUM_OF -> translateElementCount(n, binding)

            else -> throw IllegalArgumentException("Unsupport quantifier " + n.binder)
        }

    private fun translateElementForall(n: JmlQuantifiedExpr, binding: JmlQuantifiedVariable): Translated {
        val result = mutableListOf<Statement>()
        val rvalue = newSymbol("result_")
        result.add(
            ExpressionStmt(
                VariableDeclarationExpr(
                    VariableDeclarator(
                        PrimitiveType(PrimitiveType.Primitive.BOOLEAN), rvalue, BooleanLiteralExpr(true)
                    )
                )
            )
        )
        val pred = translateChild(predicatesOf(n))
        val predVar = newSymbol("pred_")
        val loopBody = BlockStmt()
        loopBody.addAndGetStatement(
            ExpressionStmt(
                VariableDeclarationExpr(
                    VariableDeclarator(PrimitiveType(PrimitiveType.Primitive.BOOLEAN), predVar)
                )
            )
        )
        pred.first.addAndGetStatement(
            ExpressionStmt(AssignExpr(NameExpr(predVar), pred.second, AssignExpr.Operator.ASSIGN))
        )
        loopBody.addAndGetStatement(pred.first)
        loopBody.addAndGetStatement(
            ExpressionStmt(
                AssignExpr(
                    NameExpr(rvalue),
                    BinaryExpr(NameExpr(rvalue), NameExpr(predVar), BinaryExpr.Operator.AND),
                    AssignExpr.Operator.ASSIGN
                )
            )
        )
        emitElementLoop(binding, result, loopBody)
        return Translated(result, NameExpr(rvalue))
    }

    private fun translateElementExists(n: JmlQuantifiedExpr, binding: JmlQuantifiedVariable): Translated {
        val result = mutableListOf<Statement>()
        val rvalue = newSymbol("result_")
        result.add(
            ExpressionStmt(
                VariableDeclarationExpr(
                    VariableDeclarator(
                        PrimitiveType(PrimitiveType.Primitive.BOOLEAN), rvalue, BooleanLiteralExpr(false)
                    )
                )
            )
        )
        val pred = translateChild(predicatesOf(n))
        val predVar = newSymbol("pred_")
        val loopBody = BlockStmt()
        loopBody.addAndGetStatement(
            ExpressionStmt(
                VariableDeclarationExpr(
                    VariableDeclarator(PrimitiveType(PrimitiveType.Primitive.BOOLEAN), predVar)
                )
            )
        )
        pred.first.addAndGetStatement(
            ExpressionStmt(AssignExpr(NameExpr(predVar), pred.second, AssignExpr.Operator.ASSIGN))
        )
        loopBody.addAndGetStatement(pred.first)
        loopBody.addAndGetStatement(
            ExpressionStmt(
                AssignExpr(
                    NameExpr(rvalue),
                    BinaryExpr(NameExpr(rvalue), NameExpr(predVar), BinaryExpr.Operator.OR),
                    AssignExpr.Operator.ASSIGN
                )
            )
        )
        emitElementLoop(binding, result, loopBody)
        return Translated(result, NameExpr(rvalue))
    }

    private fun translateElementAccumulate(
        n: JmlQuantifiedExpr,
        binding: JmlQuantifiedVariable,
        init: String,
        op: AssignExpr.Operator
    ): Translated {
        val result = mutableListOf<Statement>()
        val acc = newSymbol(if (op == AssignExpr.Operator.PLUS) "sum_" else "prod_")
        result.add(
            ExpressionStmt(
                VariableDeclarationExpr(
                    VariableDeclarator(PrimitiveType(PrimitiveType.Primitive.INT), acc, IntegerLiteralExpr(init))
                )
            )
        )
        val value = translateChild(findPredicate(n))
        val filters = filtersOf(n)
        val loopBody = BlockStmt()
        val assign = ExpressionStmt(AssignExpr(NameExpr(acc), value.second, op))
        loopBody.addAndGetStatement(value.first)
        if (filters != null) {
            loopBody.addAndGetStatement(IfStmt(filters, assign, null))
        } else {
            loopBody.addAndGetStatement(assign)
        }
        emitElementLoop(binding, result, loopBody)
        return Translated(result, NameExpr(acc))
    }

    private fun translateElementCount(n: JmlQuantifiedExpr, binding: JmlQuantifiedVariable): Translated {
        val result = mutableListOf<Statement>()
        val acc = newSymbol("num_")
        result.add(
            ExpressionStmt(
                VariableDeclarationExpr(
                    VariableDeclarator(PrimitiveType(PrimitiveType.Primitive.INT), acc, IntegerLiteralExpr("0"))
                )
            )
        )
        val pred = translateChild(predicatesOf(n))
        val loopBody = BlockStmt()
        loopBody.addAndGetStatement(pred.first)
        loopBody.addAndGetStatement(
            IfStmt(
                pred.second,
                ExpressionStmt(UnaryExpr(NameExpr(acc), UnaryExpr.Operator.PREFIX_INCREMENT)),
                null
            )
        )
        emitElementLoop(binding, result, loopBody)
        return Translated(result, NameExpr(acc))
    }

    private fun emitElementLoop(
        binding: JmlQuantifiedVariable,
        result: MutableList<Statement>,
        loopBody: BlockStmt
    ) {
        val iterable = binding.iterable.get()
        if (iterable is BinaryExpr && iterable.operator == BinaryExpr.Operator.RANGE) {
            val low = translateChild(iterable.left)
            val high = translateChild(iterable.right)
            result.add(low.first)
            result.add(high.first)
            val name = binding.nameAsString
            val loopType = if (binding.type is VarType) {
                PrimitiveType(PrimitiveType.Primitive.INT)
            } else {
                binding.type.clone()
            }
            val init = NodeList<Expression>()
            init.add(VariableDeclarationExpr(VariableDeclarator(loopType, name, low.second)))
            val update = NodeList<Expression>()
            update.add(UnaryExpr(NameExpr(name), UnaryExpr.Operator.POSTFIX_INCREMENT))
            result.add(
                ForStmt(
                    init,
                    BinaryExpr(NameExpr(name), high.second, BinaryExpr.Operator.LESS),
                    update,
                    loopBody
                )
            )
        } else {
            val domain = translateChild(iterable)
            result.add(domain.first)
            result.add(
                ForEachStmt(
                    VariableDeclarationExpr(
                        VariableDeclarator(binding.type.clone(), binding.nameAsString)
                    ),
                    domain.second,
                    loopBody
                )
            )
        }
    }

    private fun predicatesOf(n: JmlQuantifiedExpr): Expression {
        var pred: Expression = n.expressions[n.expressions.size - 1].clone()
        for (i in n.expressions.size - 2 downTo 0) {
            pred = BinaryExpr(n.expressions[i].clone(), pred, BinaryExpr.Operator.AND)
        }
        return pred
    }

    private fun filtersOf(n: JmlQuantifiedExpr): Expression? {
        var filters: Expression? = null
        for (i in 0 until n.expressions.size - 1) {
            val e = n.expressions[i].clone()
            filters = if (filters == null) e else BinaryExpr(filters, e, BinaryExpr.Operator.AND)
        }
        return filters
    }

    private fun translateForall(n: JmlQuantifiedExpr): Translated {
        assert(n.variables.size == 1)
        val result = mutableListOf<Statement>()
        val rvalue = newSymbol("result_")
        val highVar = newSymbol("high_")
        val predVar = newSymbol("pred_")

        result.add(
            ExpressionStmt(
                VariableDeclarationExpr(
                    VariableDeclarator(
                        PrimitiveType(PrimitiveType.Primitive.BOOLEAN),
                        rvalue, BooleanLiteralExpr(true)
                    )
                )
            )
        )

        val variable = n.variables[0]
        val lowCode = translateChild(requireNotNull(findLowerBound(n, variable.nameAsString)))
        result.add(
            ExpressionStmt(
                VariableDeclarationExpr(
                    VariableDeclarator(
                        variable.type.clone(), variable.nameAsString
                    )
                )
            )
        )
        lowCode.first.addAndGetStatement(
            ExpressionStmt(
                AssignExpr(
                    NameExpr(variable.nameAsString), lowCode.second,
                    AssignExpr.Operator.ASSIGN
                )
            )
        )
        result.add(lowCode.first)

        val highCode = translateChild(requireNotNull(findUpperBound(n, variable.nameAsString)))
        result.add(
            ExpressionStmt(
                VariableDeclarationExpr(
                    VariableDeclarator(
                        variable.type.clone(), highVar
                    )
                )
            )
        )
        highCode.first.addAndGetStatement(
            ExpressionStmt(
                AssignExpr(
                    NameExpr(highVar), highCode.second,
                    AssignExpr.Operator.ASSIGN
                )
            )
        )
        result.add(highCode.first)

        val predCode = translateChild(findPredicate(n))

        val whileStmt = WhileStmt()
        val lessThanExpr = BinaryExpr(
            NameExpr(variable.nameAsString),
            NameExpr(highVar), BinaryExpr.Operator.LESS
        )
        whileStmt.setCondition(
            BinaryExpr(lessThanExpr, NameExpr(rvalue), BinaryExpr.Operator.AND)
        )
        val body = BlockStmt()

        body.addAndGetStatement(
            ExpressionStmt(
                VariableDeclarationExpr(
                    VariableDeclarator(PrimitiveType(PrimitiveType.Primitive.BOOLEAN), predVar)
                )
            )
        )
        predCode.first.addAndGetStatement(
            ExpressionStmt(
                AssignExpr(
                    NameExpr(predVar), predCode.second,
                    AssignExpr.Operator.ASSIGN
                )
            )
        )
        body.addAndGetStatement(predCode.first)

        body.addAndGetStatement(
            ExpressionStmt(
                AssignExpr(
                    NameExpr(rvalue),
                    BinaryExpr(NameExpr(rvalue), NameExpr(predVar), BinaryExpr.Operator.AND),
                    AssignExpr.Operator.ASSIGN
                )
            )
        )
        body.addAndGetStatement(increment(variable.nameAsString))

        whileStmt.setBody(body)
        result.add(whileStmt)
        return Translated(result, NameExpr(rvalue))
    }

    private fun increment(variable: String): ExpressionStmt =
        ExpressionStmt(UnaryExpr(NameExpr(variable), UnaryExpr.Operator.POSTFIX_INCREMENT))

    private fun translateExists(n: JmlQuantifiedExpr): Translated {
        assert(n.variables.size == 1)
        val result = mutableListOf<Statement>()
        val rvalue = newSymbol("result_")
        val highVar = newSymbol("high_")
        val predVar = newSymbol("pred_")

        result.add(
            ExpressionStmt(
                VariableDeclarationExpr(
                    VariableDeclarator(
                        PrimitiveType(PrimitiveType.Primitive.BOOLEAN),
                        rvalue, BooleanLiteralExpr(false)
                    )
                )
            )
        )

        val variable = n.variables[0]
        val lowCode = translateChild(requireNotNull(findLowerBound(n, variable.nameAsString)))
        result.add(
            ExpressionStmt(
                VariableDeclarationExpr(
                    VariableDeclarator(
                        variable.type.clone(), variable.nameAsString
                    )
                )
            )
        )
        lowCode.first.addAndGetStatement(
            ExpressionStmt(
                AssignExpr(
                    NameExpr(variable.nameAsString), lowCode.second,
                    AssignExpr.Operator.ASSIGN
                )
            )
        )
        result.add(lowCode.first)

        val highCode = translateChild(requireNotNull(findUpperBound(n, variable.nameAsString)))
        result.add(
            ExpressionStmt(
                VariableDeclarationExpr(
                    VariableDeclarator(
                        variable.type.clone(), highVar
                    )
                )
            )
        )
        highCode.first.addAndGetStatement(
            ExpressionStmt(
                AssignExpr(
                    NameExpr(highVar), highCode.second,
                    AssignExpr.Operator.ASSIGN
                )
            )
        )
        result.add(highCode.first)

        val predCode = translateChild(findPredicate(n))

        val whileStmt = WhileStmt()
        val lessThanExpr = BinaryExpr(
            NameExpr(variable.nameAsString),
            NameExpr(highVar), BinaryExpr.Operator.LESS
        )
        whileStmt.setCondition(
            BinaryExpr(
                lessThanExpr,
                UnaryExpr(NameExpr(rvalue), UnaryExpr.Operator.LOGICAL_COMPLEMENT),
                BinaryExpr.Operator.AND
            )
        )
        val body = BlockStmt()

        body.addAndGetStatement(
            ExpressionStmt(
                VariableDeclarationExpr(
                    VariableDeclarator(PrimitiveType(PrimitiveType.Primitive.BOOLEAN), predVar)
                )
            )
        )
        predCode.first.addAndGetStatement(
            ExpressionStmt(
                AssignExpr(
                    NameExpr(predVar), predCode.second,
                    AssignExpr.Operator.ASSIGN
                )
            )
        )
        body.addAndGetStatement(predCode.first)

        body.addAndGetStatement(
            ExpressionStmt(
                AssignExpr(
                    NameExpr(rvalue),
                    BinaryExpr(NameExpr(rvalue), NameExpr(predVar), BinaryExpr.Operator.OR),
                    AssignExpr.Operator.ASSIGN
                )
            )
        )
        body.addAndGetStatement(increment(variable.nameAsString))

        whileStmt.setBody(body)
        result.add(whileStmt)
        return Translated(result, NameExpr(rvalue))
    }

    private fun translateClassicAccumulate(
        n: JmlQuantifiedExpr,
        init: String,
        op: AssignExpr.Operator
    ): Translated {
        assert(n.variables.size == 1)
        val result = mutableListOf<Statement>()
        val acc = newSymbol(if (op == AssignExpr.Operator.PLUS) "sum_" else "prod_")
        result.add(
            ExpressionStmt(
                VariableDeclarationExpr(
                    VariableDeclarator(PrimitiveType(PrimitiveType.Primitive.INT), acc, IntegerLiteralExpr(init))
                )
            )
        )
        val variable = n.variables[0]
        val highVar = newSymbol("high_")
        val low = translateChild(requireNotNull(findLowerBound(n, variable.nameAsString)))
        val high = translateChild(requireNotNull(findUpperBound(n, variable.nameAsString)))
        result.add(
            ExpressionStmt(
                VariableDeclarationExpr(VariableDeclarator(variable.type.clone(), variable.nameAsString))
            )
        )
        low.first.addAndGetStatement(
            ExpressionStmt(AssignExpr(NameExpr(variable.nameAsString), low.second, AssignExpr.Operator.ASSIGN))
        )
        result.add(low.first)
        result.add(
            ExpressionStmt(VariableDeclarationExpr(VariableDeclarator(variable.type.clone(), highVar)))
        )
        high.first.addAndGetStatement(
            ExpressionStmt(AssignExpr(NameExpr(highVar), high.second, AssignExpr.Operator.ASSIGN))
        )
        result.add(high.first)

        val value = translateChild(findPredicate(n))
        val loopBody = BlockStmt()
        loopBody.addAndGetStatement(value.first)
        loopBody.addAndGetStatement(ExpressionStmt(AssignExpr(NameExpr(acc), value.second, op)))
        loopBody.addAndGetStatement(increment(variable.nameAsString))

        val whileStmt = WhileStmt()
        whileStmt.setCondition(
            BinaryExpr(NameExpr(variable.nameAsString), NameExpr(highVar), BinaryExpr.Operator.LESS)
        )
        whileStmt.setBody(loopBody)
        result.add(whileStmt)
        return Translated(result, NameExpr(acc))
    }

    private fun translateClassicCount(n: JmlQuantifiedExpr): Translated {
        assert(n.variables.size == 1)
        val result = mutableListOf<Statement>()
        val acc = newSymbol("num_")
        result.add(
            ExpressionStmt(
                VariableDeclarationExpr(
                    VariableDeclarator(PrimitiveType(PrimitiveType.Primitive.INT), acc, IntegerLiteralExpr("0"))
                )
            )
        )
        val variable = n.variables[0]
        val highVar = newSymbol("high_")
        val low = translateChild(requireNotNull(findLowerBound(n, variable.nameAsString)))
        val high = translateChild(requireNotNull(findUpperBound(n, variable.nameAsString)))
        result.add(
            ExpressionStmt(
                VariableDeclarationExpr(VariableDeclarator(variable.type.clone(), variable.nameAsString))
            )
        )
        low.first.addAndGetStatement(
            ExpressionStmt(AssignExpr(NameExpr(variable.nameAsString), low.second, AssignExpr.Operator.ASSIGN))
        )
        result.add(low.first)
        result.add(
            ExpressionStmt(VariableDeclarationExpr(VariableDeclarator(variable.type.clone(), highVar)))
        )
        high.first.addAndGetStatement(
            ExpressionStmt(AssignExpr(NameExpr(highVar), high.second, AssignExpr.Operator.ASSIGN))
        )
        result.add(high.first)

        val pred = translateChild(findPredicate(n))
        val predVar = newSymbol("pred_")
        val loopBody = BlockStmt()
        loopBody.addAndGetStatement(
            ExpressionStmt(
                VariableDeclarationExpr(
                    VariableDeclarator(PrimitiveType(PrimitiveType.Primitive.BOOLEAN), predVar)
                )
            )
        )
        pred.first.addAndGetStatement(
            ExpressionStmt(AssignExpr(NameExpr(predVar), pred.second, AssignExpr.Operator.ASSIGN))
        )
        loopBody.addAndGetStatement(pred.first)
        loopBody.addAndGetStatement(
            IfStmt(
                NameExpr(predVar),
                ExpressionStmt(UnaryExpr(NameExpr(acc), UnaryExpr.Operator.PREFIX_INCREMENT)),
                null
            )
        )
        loopBody.addAndGetStatement(increment(variable.nameAsString))

        val whileStmt = WhileStmt()
        whileStmt.setCondition(
            BinaryExpr(NameExpr(variable.nameAsString), NameExpr(highVar), BinaryExpr.Operator.LESS)
        )
        whileStmt.setBody(loopBody)
        result.add(whileStmt)
        return Translated(result, NameExpr(acc))
    }

    private fun translateLet(n: JmlLetExpr): Translated {
        val statements = mutableListOf<Statement>()
        val inner = BlockStmt()
        val target = newTargetForAssignment()
        val type: ResolvedType = n.body.calculateResolvedType()
        statements.add(
            ExpressionStmt(
                VariableDeclarationExpr(
                    JMLUtils.resolvedType2Type(type),
                    target.asString()
                )
            )
        )
        val body = translateExpression(n.body)
        inner.addAndGetStatement(ExpressionStmt(n.variables.clone()))
        inner.statements.addAll(body.statements)
        inner.addAndGetStatement(
            AssignExpr(NameExpr(target.asString()), body.expr, AssignExpr.Operator.ASSIGN)
        )
        statements.add(inner)
        return Translated(statements, NameExpr(target.asString()))
    }

    companion object {
        fun findBound(n: JmlQuantifiedExpr): Expression {
            if (n.expressions.size == 2) {
                return n.expressions[0]
            } else {
                if (n.expressions.size == 1 && n.expressions.first() is BinaryExpr) {
                    return n.expressions.first()
                }
            }
            throw IllegalArgumentException("Could not determine bound.")
        }

        fun findLowerBound(n: JmlQuantifiedExpr, variable: String): Expression? {
            if (n.expressions.size == 3) return n.expressions[0]

            val e = findBound(n)

            if (e is JmlMultiCompareExpr) {
                if (e.expressions.size == 3 &&
                    (e.expressions[1] as? NameExpr)?.nameAsString == variable
                ) {
                    if (e.operators[0] == BinaryExpr.Operator.LESS_EQUALS) return e.expressions[0]
                    if (e.operators[0] == BinaryExpr.Operator.LESS) {
                        return BinaryExpr(
                            e.expressions[0], IntegerLiteralExpr("1"), BinaryExpr.Operator.PLUS
                        )
                    }
                    throw IllegalStateException()
                }
            }

            val ph: Expression = NameExpr("_")
            run {
                val be = BinaryExpr(NameExpr(variable), ph, BinaryExpr.Operator.GREATER_EQUALS)
                val pattern = Pattern(be)
                pattern.addPlaceholder(ph, "min")
                val result = pattern.find(e)
                if (result != null) return result["min"] as Expression?
            }

            run {
                val be = BinaryExpr(NameExpr(variable), ph, BinaryExpr.Operator.GREATER)
                val pattern = Pattern(be)
                pattern.addPlaceholder(ph, "min")
                val result = pattern.find(e)
                if (result != null) {
                    return BinaryExpr(
                        result["min"] as Expression?,
                        IntegerLiteralExpr("1"),
                        BinaryExpr.Operator.PLUS
                    )
                }
            }

            run {
                val be = BinaryExpr(ph, NameExpr(variable), BinaryExpr.Operator.LESS_EQUALS)
                val pattern = Pattern(be)
                pattern.addPlaceholder(ph, "min")
                val result = pattern.find(e)
                if (result != null) return result["min"] as Expression?
            }

            run {
                val be = BinaryExpr(ph, NameExpr(variable), BinaryExpr.Operator.LESS)
                val pattern = Pattern(be)
                pattern.addPlaceholder(ph, "min")
                val result = pattern.find(e)
                if (result != null) {
                    return BinaryExpr(
                        result["min"] as Expression?,
                        IntegerLiteralExpr("1"),
                        BinaryExpr.Operator.PLUS
                    )
                }
            }

            return null
        }
    }
}
