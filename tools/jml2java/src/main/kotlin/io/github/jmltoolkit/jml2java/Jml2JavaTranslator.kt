/* This file is part of jmltoolkit project - https://github.com/jmltoolkit
 * jmltk is licensed under the Lesser GNU General Public License Version 2 and Apache License
 * SPDX-License-Identifier: LGPL-3.0-or-later Apache-2.0
 */
package io.github.jmltoolkit.jml2java

import com.github.javaparser.ast.ArrayCreationLevel
import com.github.javaparser.ast.Modifier
import com.github.javaparser.ast.Node
import com.github.javaparser.ast.NodeList
import com.github.javaparser.ast.body.VariableDeclarator
import com.github.javaparser.ast.expr.*
import com.github.javaparser.ast.jml.expr.JmlBinaryInfixExpr
import com.github.javaparser.ast.jml.expr.JmlExpression
import com.github.javaparser.ast.jml.expr.JmlLetExpr
import com.github.javaparser.ast.jml.expr.JmlMultiCompareExpr
import com.github.javaparser.ast.jml.expr.JmlQuantifiedExpr
import com.github.javaparser.ast.jml.expr.JmlQuantifiedVariable
import com.github.javaparser.ast.stmt.*
import com.github.javaparser.ast.type.ClassOrInterfaceType
import com.github.javaparser.ast.type.PrimitiveType
import com.github.javaparser.ast.type.Type
import com.github.javaparser.ast.type.VarType
import com.github.javaparser.resolution.types.ResolvedType
import io.github.jmltoolkit.utils.JMLUtils

/**
 * Shared state for one JML-to-Java translation: name allocation (so generated identifiers never
 * collide with user identifiers or with each other) and the destination block for top-level
 * translations.
 *
 * @param output the block receiving translated statements in [Jml2JavaFacade.translate]
 */
internal class TranslationContext(val output: BlockStmt = BlockStmt()) {
    private var counter = 0
    private val reservedNames = mutableSetOf<String>()
    private val usedNames = mutableSetOf<String>()

    /** Reserves every simple name occurring in [node] so generated identifiers avoid all user names. */
    fun reserveOriginalNames(node: Node) {
        node.findAll(SimpleName::class.java).forEach { reservedNames.add(it.asString()) }
    }

    /** Allocates a fresh generated identifier with [prefix], unique in this translation. */
    fun freshName(prefix: String): String {
        while (true) {
            val candidate = prefix + counter++
            if (candidate !in reservedNames && candidate !in usedNames) {
                usedNames.add(candidate)
                return candidate
            }
        }
    }

    /**
     * Returns the Java name for a JML binder originally called [original]. The first binder with the
     * name keeps it; later or nested binders with the same name get a fresh alpha-renamed identifier.
     */
    fun claimBinder(original: String): String {
        if (original !in usedNames) {
            usedNames.add(original)
            return original
        }
        return freshName(original + "_")
    }
}

/**
 * Translates JML expressions into equivalent Java statements and an expression.
 *
 * @author Alexander Weigl
 * @version 1 (04.10.22)
 */
class Jml2JavaTranslator internal constructor(internal val context: TranslationContext) {
    constructor() : this(TranslationContext())

    private data class Translated(val statements: List<Statement>, val expr: Expression, val type: Type? = null)

    private data class Env(
        val renames: Map<String, String> = emptyMap(),
        val types: Map<String, Type> = emptyMap()
    ) {
        fun withBinding(original: String, name: String, type: Type?): Env = Env(
            renames + (original to name),
            if (type != null) types + (original to type) else types
        )
    }

    fun accept(e: Expression?, arg: BlockStmt): Expression? {
        if (Jml2JavaFacade.containsJmlExpression(e)) {
            context.reserveOriginalNames(e!!)
            val translated = translateExpression(e)
            arg.statements.addAll(translated.statements)
            return translated.expr
        }
        return e?.clone()
    }

    private fun newTargetForAssignment(): SimpleName =
        SimpleName(context.freshName("_gen_"))

    fun findPredicate(n: JmlQuantifiedExpr): Expression = n.expressions[n.expressions.size - 1]

    fun findUpperBound(n: JmlQuantifiedExpr, variable: String): Expression {
        if (n.expressions.size != 2) {
            throw UnsupportedJmlException(
                n,
                "Unsupported quantifier shape: expected a range clause and a predicate " +
                    "(found ${n.expressions.size} expressions)"
            )
        }
        val bounds = extractBounds(findBound(n), variable, n)
        return if (bounds.upperInclusive) withOne(bounds.upper) else bounds.upper.clone()
    }

    private fun newSymbol(prefix: String): String = context.freshName(prefix)

    private fun renamePlain(e: Expression, env: Env): Expression {
        val cloned = e.clone()
        if (env.renames.isEmpty()) return cloned
        for (nameExpr in cloned.findAll(NameExpr::class.java)) {
            val renamed = env.renames[nameExpr.nameAsString] ?: continue
            nameExpr.setName(SimpleName(renamed))
        }
        return cloned
    }

    private fun translateChild(e: Expression, env: Env): Pair<BlockStmt, Expression> {
        val translated = translateExpression(e, env)
        val block = BlockStmt()
        block.statements.addAll(translated.statements)
        return Pair(block, translated.expr)
    }

    private fun translateExpression(e: Expression, env: Env = Env()): Translated {
        if (!Jml2JavaFacade.containsJmlExpression(e)) {
            return Translated(emptyList(), renamePlain(e, env), inferType(e, env))
        }
        return when (e) {
            is JmlQuantifiedExpr -> translateQuantified(e, env)

            is JmlLetExpr -> translateLet(e, env)

            is JmlMultiCompareExpr -> translateExpression(JMLUtils.unroll(e), env)

            is BinaryExpr -> translateBinary(e, env)

            is UnaryExpr -> {
                val inner = translateExpression(e.expression, env)
                Translated(
                    inner.statements,
                    UnaryExpr(inner.expr, e.operator),
                    inferType(e, env) ?: inner.type
                )
            }

            is EnclosedExpr -> {
                val inner = translateExpression(e.inner, env)
                Translated(inner.statements, EnclosedExpr(inner.expr), inner.type)
            }

            is MethodCallExpr -> {
                val statements = mutableListOf<Statement>()
                val scope = e.scope.orElse(null)?.let {
                    val t = translateExpression(it, env)
                    statements.addAll(t.statements)
                    t.expr
                }
                val arguments = NodeList<Expression>()
                for (arg in e.arguments) {
                    val t = translateExpression(arg, env)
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
                val scope = translateExpression(e.scope, env)
                val access = FieldAccessExpr()
                access.setScope(scope.expr)
                access.setName(e.name.clone())
                Translated(scope.statements, access)
            }

            is CastExpr -> {
                val inner = translateExpression(e.expression, env)
                Translated(inner.statements, CastExpr(e.type.clone(), inner.expr), e.type.clone())
            }

            is ConditionalExpr -> translateConditional(e, env)

            is ArrayAccessExpr -> {
                val name = translateExpression(e.name, env)
                val index = translateExpression(e.index, env)
                val statements = mutableListOf<Statement>()
                statements.addAll(name.statements)
                statements.addAll(index.statements)
                Translated(statements, ArrayAccessExpr(name.expr, index.expr))
            }

            is ArrayInitializerExpr -> {
                val statements = mutableListOf<Statement>()
                val values = NodeList<Expression>()
                for (value in e.values) {
                    val t = translateExpression(value, env)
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
                        val t = translateExpression(dimension, env)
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
                    val t = translateExpression(it, env)
                    statements.addAll(t.statements)
                    t.expr as ArrayInitializerExpr
                }
                Translated(statements, ArrayCreationExpr(e.elementType.clone(), levels, initializer))
            }

            is ObjectCreationExpr -> {
                val statements = mutableListOf<Statement>()
                val scope = e.scope.orElse(null)?.let {
                    val t = translateExpression(it, env)
                    statements.addAll(t.statements)
                    t.expr
                }
                val arguments = NodeList<Expression>()
                for (arg in e.arguments) {
                    val t = translateExpression(arg, env)
                    statements.addAll(t.statements)
                    arguments.add(t.expr)
                }
                val creation = ObjectCreationExpr()
                creation.setScope(scope)
                creation.setType(e.type.clone())
                creation.setArguments(arguments)
                Translated(statements, creation)
            }

            is InstanceOfExpr -> {
                val expr = translateExpression(e.expression, env)
                Translated(
                    expr.statements,
                    InstanceOfExpr(expr.expr, e.type.clone(), e.pattern.orElse(null)?.clone())
                )
            }

            is AssignExpr -> {
                val target = translateExpression(e.target, env)
                val value = translateExpression(e.value, env)
                val statements = mutableListOf<Statement>()
                statements.addAll(target.statements)
                statements.addAll(value.statements)
                Translated(statements, AssignExpr(target.expr, value.expr, e.operator))
            }

            is JmlBinaryInfixExpr -> throw UnsupportedJmlException(
                e, "Unsupported JML operator '${e.operator.asString()}'"
            )

            is JmlExpression -> throw UnsupportedJmlException(
                e, "Unsupported JML expression: ${e::class.simpleName}"
            )

            is NameExpr, is LiteralExpr, is ThisExpr, is SuperExpr, is ClassExpr,
            is TypeExpr -> Translated(emptyList(), e.clone())

            else -> throw UnsupportedJmlException(
                e, "Unsupported expression containing JML: ${e::class.simpleName}"
            )
        }
    }

    private fun translateConditional(n: ConditionalExpr, env: Env): Translated {
        val condition = translateExpression(n.condition, env)
        val thenExpr = translateExpression(n.thenExpr, env)
        val elseExpr = translateExpression(n.elseExpr, env)
        val statements = mutableListOf<Statement>()
        statements.addAll(condition.statements)
        if (thenExpr.statements.isEmpty() && elseExpr.statements.isEmpty()) {
            val type = thenExpr.type ?: elseExpr.type ?: inferType(n, env)
            return Translated(
                statements,
                ConditionalExpr(condition.expr, thenExpr.expr, elseExpr.expr),
                type
            )
        }
        val type = thenExpr.type ?: elseExpr.type ?: inferType(n, env)
            ?: throw UnsupportedJmlException(
                n,
                "Cannot determine the Java type of a conditional expression with JML preludes"
            )
        val resultName = newSymbol("result_")
        statements.add(
            ExpressionStmt(VariableDeclarationExpr(VariableDeclarator(type.clone(), resultName)))
        )
        val thenBranch = BlockStmt()
        thenBranch.statements.addAll(thenExpr.statements)
        thenBranch.addAndGetStatement(
            ExpressionStmt(AssignExpr(NameExpr(resultName), thenExpr.expr, AssignExpr.Operator.ASSIGN))
        )
        val elseBranch = BlockStmt()
        elseBranch.statements.addAll(elseExpr.statements)
        elseBranch.addAndGetStatement(
            ExpressionStmt(AssignExpr(NameExpr(resultName), elseExpr.expr, AssignExpr.Operator.ASSIGN))
        )
        statements.add(IfStmt(condition.expr, thenBranch, elseBranch))
        return Translated(statements, NameExpr(resultName), type)
    }

    private fun translateBinary(n: BinaryExpr, env: Env): Translated {
        val left = translateExpression(n.left, env)
        val right = translateExpression(n.right, env)
        val statements = mutableListOf<Statement>()
        statements.addAll(left.statements)
        return when (n.operator) {
            BinaryExpr.Operator.AND, BinaryExpr.Operator.OR -> {
                if (right.statements.isEmpty()) {
                    return Translated(
                        statements,
                        BinaryExpr(left.expr, right.expr, n.operator),
                        PrimitiveType(PrimitiveType.Primitive.BOOLEAN)
                    )
                }
                val resultName = newSymbol("result_")
                statements.add(
                    ExpressionStmt(
                        VariableDeclarationExpr(
                            VariableDeclarator(
                                PrimitiveType(PrimitiveType.Primitive.BOOLEAN),
                                resultName,
                                left.expr
                            )
                        )
                    )
                )
                val guard = if (n.operator == BinaryExpr.Operator.AND) {
                    NameExpr(resultName)
                } else {
                    UnaryExpr(NameExpr(resultName), UnaryExpr.Operator.LOGICAL_COMPLEMENT)
                }
                val branch = BlockStmt()
                branch.statements.addAll(right.statements)
                branch.addAndGetStatement(
                    ExpressionStmt(
                        AssignExpr(NameExpr(resultName), right.expr, AssignExpr.Operator.ASSIGN)
                    )
                )
                statements.add(IfStmt(guard, branch, null))
                return Translated(
                    statements,
                    NameExpr(resultName),
                    PrimitiveType(PrimitiveType.Primitive.BOOLEAN)
                )
            }

            BinaryExpr.Operator.IMPLICATION, BinaryExpr.Operator.RIMPLICATION -> {
                val leftNegated = UnaryExpr(
                    EnclosedExpr(left.expr),
                    UnaryExpr.Operator.LOGICAL_COMPLEMENT
                )
                if (right.statements.isEmpty()) {
                    val value = if (n.operator == BinaryExpr.Operator.IMPLICATION) {
                        BinaryExpr(leftNegated, right.expr, BinaryExpr.Operator.OR)
                    } else {
                        BinaryExpr(
                            left.expr,
                            UnaryExpr(
                                EnclosedExpr(right.expr),
                                UnaryExpr.Operator.LOGICAL_COMPLEMENT
                            ),
                            BinaryExpr.Operator.OR
                        )
                    }
                    return Translated(
                        statements,
                        value,
                        PrimitiveType(PrimitiveType.Primitive.BOOLEAN)
                    )
                }
                val resultName = newSymbol("result_")
                val initial = if (n.operator == BinaryExpr.Operator.IMPLICATION) {
                    leftNegated
                } else {
                    left.expr
                }
                statements.add(
                    ExpressionStmt(
                        VariableDeclarationExpr(
                            VariableDeclarator(
                                PrimitiveType(PrimitiveType.Primitive.BOOLEAN),
                                resultName,
                                initial
                            )
                        )
                    )
                )
                val branch = BlockStmt()
                branch.statements.addAll(right.statements)
                val assigned = if (n.operator == BinaryExpr.Operator.IMPLICATION) {
                    right.expr
                } else {
                    UnaryExpr(
                        EnclosedExpr(right.expr),
                        UnaryExpr.Operator.LOGICAL_COMPLEMENT
                    )
                }
                branch.addAndGetStatement(
                    ExpressionStmt(AssignExpr(NameExpr(resultName), assigned, AssignExpr.Operator.ASSIGN))
                )
                val guard = UnaryExpr(
                    NameExpr(resultName),
                    UnaryExpr.Operator.LOGICAL_COMPLEMENT
                )
                statements.add(IfStmt(guard, branch, null))
                return Translated(
                    statements,
                    NameExpr(resultName),
                    PrimitiveType(PrimitiveType.Primitive.BOOLEAN)
                )
            }

            BinaryExpr.Operator.SUBTYPE, BinaryExpr.Operator.SUB_LOCK, BinaryExpr.Operator.SUB_LOCKE ->
                throw UnsupportedJmlException(n, "Unsupported JML operator '${n.operator}'")

            BinaryExpr.Operator.RANGE ->
                throw UnsupportedJmlException(n, "Unsupported range operator outside a quantifier domain")

            else -> {
                val operator = if (n.operator == BinaryExpr.Operator.EQUIVALENCE) {
                    BinaryExpr.Operator.EQUALS
                } else {
                    n.operator
                }
                var leftExpr = left.expr
                if (right.statements.isNotEmpty()) {
                    val captured = newSymbol("_gen_")
                    val type = left.type?.clone() ?: VarType()
                    val decl = VariableDeclarationExpr(
                        VariableDeclarator(type, captured, leftExpr)
                    )
                    decl.addModifier(Modifier.DefaultKeyword.FINAL)
                    statements.add(ExpressionStmt(decl))
                    leftExpr = NameExpr(captured)
                    statements.addAll(right.statements)
                }
                val value = BinaryExpr(leftExpr, right.expr, operator)
                Translated(statements, value, inferType(n, env))
            }
        }
    }

    private fun translateQuantified(n: JmlQuantifiedExpr, env: Env): Translated {
        if (n.variables.isEmpty()) {
            throw UnsupportedJmlException(n, "Quantifier has no bound variables")
        }
        if (n.variables.size > 1) {
            throw UnsupportedJmlException(
                n,
                "Multi-variable quantifier is not supported; nest quantifiers instead"
            )
        }
        if (n.binder !in SUPPORTED_BINDERS) {
            throw UnsupportedJmlException(n, "Unsupported quantifier binder '${n.binder.jmlSymbol()}'")
        }
        val binding = n.variables[0]
        if (binding is JmlQuantifiedVariable && binding.iterable.isPresent) {
            val iterable = binding.iterable.get()
            val unwrappedIterable = unwrapEnclosed(iterable)
            if ((
                n.binder == JmlQuantifiedExpr.JmlDefaultBinder.SUM ||
                    n.binder == JmlQuantifiedExpr.JmlDefaultBinder.PRODUCT
            ) &&
                !isNumericType(binding.type)
            ) {
                throw UnsupportedJmlException(
                    n,
                    "Quantifier over non-numeric type '${binding.type}' is not supported"
                )
            }
            if (unwrappedIterable is BinaryExpr &&
                unwrappedIterable.operator == BinaryExpr.Operator.RANGE &&
                !isNumericType(binding.type)
            ) {
                throw UnsupportedJmlException(
                    n,
                    "Range quantifier over non-numeric type '${binding.type}' is not supported"
                )
            }
            val original = binding.nameAsString
            val loopName = context.claimBinder(original)
            val loopType = if (unwrappedIterable is BinaryExpr &&
                unwrappedIterable.operator == BinaryExpr.Operator.RANGE &&
                binding.type is VarType
            ) {
                PrimitiveType(PrimitiveType.Primitive.INT)
            } else {
                binding.type.clone()
            }
            val bodyEnv = env.withBinding(original, loopName, loopType)
            return translateElementQuantified(n, binding, loopName, loopType, env, bodyEnv)
        }
        if (n.expressions.size == 1) {
            throw UnsupportedJmlException(
                n,
                "Unbounded quantifier is not supported: missing range clause and predicate"
            )
        }
        if (n.expressions.size != 2) {
            throw UnsupportedJmlException(
                n,
                "Unsupported quantifier range clause: expected a range clause and a predicate " +
                    "(found ${n.expressions.size} expressions)"
            )
        }
        if (!isNumericType(binding.type)) {
            throw UnsupportedJmlException(
                n,
                "Classic quantifier variable '${binding.nameAsString}' has non-numeric type " +
                    "'${binding.type}'"
            )
        }
        val original = binding.nameAsString
        val loopName = context.claimBinder(original)
        val loopType = binding.type.clone()
        val bodyEnv = env.withBinding(original, loopName, loopType)
        val bounds = extractBounds(findBound(n), original, n)
        return when (n.binder) {
            JmlQuantifiedExpr.JmlDefaultBinder.FORALL ->
                translateForall(n, binding, loopName, loopType, env, bodyEnv, bounds)

            JmlQuantifiedExpr.JmlDefaultBinder.EXISTS ->
                translateExists(n, binding, loopName, loopType, env, bodyEnv, bounds)

            JmlQuantifiedExpr.JmlDefaultBinder.SUM ->
                translateClassicAccumulate(
                    n, binding, loopName, loopType, env, bodyEnv, bounds,
                    AssignExpr.Operator.PLUS
                )

            JmlQuantifiedExpr.JmlDefaultBinder.PRODUCT ->
                translateClassicAccumulate(
                    n, binding, loopName, loopType, env, bodyEnv, bounds,
                    AssignExpr.Operator.MULTIPLY
                )

            JmlQuantifiedExpr.JmlDefaultBinder.NUM_OF ->
                translateClassicCount(n, binding, loopName, loopType, env, bodyEnv, bounds)

            else -> throw UnsupportedJmlException(n, "Unsupported quantifier binder '${n.binder.jmlSymbol()}'")
        }
    }

    private fun translateElementQuantified(
        n: JmlQuantifiedExpr,
        binding: JmlQuantifiedVariable,
        loopName: String,
        loopType: Type,
        outerEnv: Env,
        bodyEnv: Env
    ): Translated = when (n.binder) {
        JmlQuantifiedExpr.JmlDefaultBinder.FORALL ->
            translateElementForall(n, binding, loopName, loopType, outerEnv, bodyEnv)

        JmlQuantifiedExpr.JmlDefaultBinder.EXISTS ->
            translateElementExists(n, binding, loopName, loopType, outerEnv, bodyEnv)

        JmlQuantifiedExpr.JmlDefaultBinder.SUM ->
            translateElementAccumulate(
                n, binding, loopName, loopType, outerEnv, bodyEnv,
                AssignExpr.Operator.PLUS
            )

        JmlQuantifiedExpr.JmlDefaultBinder.PRODUCT ->
            translateElementAccumulate(
                n, binding, loopName, loopType, outerEnv, bodyEnv,
                AssignExpr.Operator.MULTIPLY
            )

        JmlQuantifiedExpr.JmlDefaultBinder.NUM_OF ->
            translateElementCount(n, binding, loopName, loopType, outerEnv, bodyEnv)

        else -> throw UnsupportedJmlException(n, "Unsupported quantifier binder '${n.binder.jmlSymbol()}'")
    }

    private fun translateElementForall(
        n: JmlQuantifiedExpr,
        binding: JmlQuantifiedVariable,
        loopName: String,
        loopType: Type,
        outerEnv: Env,
        bodyEnv: Env
    ): Translated {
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
        val pred = translateChild(predicatesOf(n), bodyEnv)
        val loopBody = BlockStmt()
        loopBody.statements.addAll(pred.first.statements)
        loopBody.addAndGetStatement(
            ExpressionStmt(
                AssignExpr(
                    NameExpr(rvalue),
                    BinaryExpr(
                        NameExpr(rvalue),
                        EnclosedExpr(pred.second),
                        BinaryExpr.Operator.AND
                    ),
                    AssignExpr.Operator.ASSIGN
                )
            )
        )
        emitElementLoop(binding, loopName, loopType, outerEnv, result, loopBody)
        return Translated(result, NameExpr(rvalue), PrimitiveType(PrimitiveType.Primitive.BOOLEAN))
    }

    private fun translateElementExists(
        n: JmlQuantifiedExpr,
        binding: JmlQuantifiedVariable,
        loopName: String,
        loopType: Type,
        outerEnv: Env,
        bodyEnv: Env
    ): Translated {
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
        val pred = translateChild(predicatesOf(n), bodyEnv)
        val loopBody = BlockStmt()
        loopBody.statements.addAll(pred.first.statements)
        loopBody.addAndGetStatement(
            ExpressionStmt(
                AssignExpr(
                    NameExpr(rvalue),
                    BinaryExpr(
                        NameExpr(rvalue),
                        EnclosedExpr(pred.second),
                        BinaryExpr.Operator.OR
                    ),
                    AssignExpr.Operator.ASSIGN
                )
            )
        )
        emitElementLoop(binding, loopName, loopType, outerEnv, result, loopBody)
        return Translated(result, NameExpr(rvalue), PrimitiveType(PrimitiveType.Primitive.BOOLEAN))
    }

    private fun translateElementAccumulate(
        n: JmlQuantifiedExpr,
        binding: JmlQuantifiedVariable,
        loopName: String,
        loopType: Type,
        outerEnv: Env,
        bodyEnv: Env,
        op: AssignExpr.Operator
    ): Translated {
        val result = mutableListOf<Statement>()
        val acc = newSymbol(if (op == AssignExpr.Operator.PLUS) "sum_" else "prod_")
        val accType = numericAccumulatorType(binding.type, findPredicate(n), bodyEnv)
        result.add(
            ExpressionStmt(
                VariableDeclarationExpr(
                    VariableDeclarator(
                        PrimitiveType(accType),
                        acc,
                        accumulatorInitializer(accType, op)
                    )
                )
            )
        )
        val value = translateChild(findPredicate(n), bodyEnv)
        val filtersExpression = filtersOf(n)
        val filters = filtersExpression?.let { translateChild(it, bodyEnv) }
        val loopBody = BlockStmt()
        val assign = ExpressionStmt(
            AssignExpr(NameExpr(acc), value.second, op)
        )
        if (filters != null) {
            loopBody.statements.addAll(filters.first.statements)
            val ifBlock = BlockStmt()
            ifBlock.statements.addAll(value.first.statements)
            ifBlock.addAndGetStatement(assign)
            loopBody.addAndGetStatement(IfStmt(filters.second, ifBlock, null))
        } else {
            loopBody.statements.addAll(value.first.statements)
            loopBody.addAndGetStatement(assign)
        }
        emitElementLoop(binding, loopName, loopType, outerEnv, result, loopBody)
        return Translated(result, NameExpr(acc), PrimitiveType(accType))
    }

    private fun translateElementCount(
        n: JmlQuantifiedExpr,
        binding: JmlQuantifiedVariable,
        loopName: String,
        loopType: Type,
        outerEnv: Env,
        bodyEnv: Env
    ): Translated {
        val result = mutableListOf<Statement>()
        val acc = newSymbol("num_")
        result.add(
            ExpressionStmt(
                VariableDeclarationExpr(
                    VariableDeclarator(PrimitiveType(PrimitiveType.Primitive.INT), acc, IntegerLiteralExpr("0"))
                )
            )
        )
        val pred = translateChild(predicatesOf(n), bodyEnv)
        val loopBody = BlockStmt()
        loopBody.statements.addAll(pred.first.statements)
        loopBody.addAndGetStatement(
            IfStmt(
                pred.second,
                ExpressionStmt(UnaryExpr(NameExpr(acc), UnaryExpr.Operator.PREFIX_INCREMENT)),
                null
            )
        )
        emitElementLoop(binding, loopName, loopType, outerEnv, result, loopBody)
        return Translated(result, NameExpr(acc), PrimitiveType(PrimitiveType.Primitive.INT))
    }

    private fun emitElementLoop(
        binding: JmlQuantifiedVariable,
        loopName: String,
        loopType: Type,
        outerEnv: Env,
        result: MutableList<Statement>,
        loopBody: BlockStmt
    ) {
        val iterable = binding.iterable.get()
        val unwrapped = unwrapEnclosed(iterable)
        if (unwrapped is BinaryExpr && unwrapped.operator == BinaryExpr.Operator.RANGE) {
            val low = translateChild(unwrapped.left, outerEnv)
            val high = translateChild(unwrapped.right, outerEnv)
            result.addAll(low.first.statements)
            var lowExpr = low.second
            if (high.first.statements.isNotEmpty() && lowExpr !is LiteralExpr) {
                val lowName = newSymbol("_gen_")
                val lowDecl = VariableDeclarationExpr(
                    VariableDeclarator(loopType.clone(), lowName, lowExpr)
                )
                lowDecl.addModifier(Modifier.DefaultKeyword.FINAL)
                result.add(ExpressionStmt(lowDecl))
                lowExpr = NameExpr(lowName)
            }
            result.addAll(high.first.statements)
            val highName = newSymbol("high_")
            result.add(
                ExpressionStmt(
                    VariableDeclarationExpr(
                        VariableDeclarator(loopType.clone(), highName, high.second)
                    )
                )
            )
            val init = NodeList<Expression>()
            init.add(VariableDeclarationExpr(VariableDeclarator(loopType.clone(), loopName, lowExpr)))
            val update = NodeList<Expression>()
            update.add(UnaryExpr(NameExpr(loopName), UnaryExpr.Operator.POSTFIX_INCREMENT))
            result.add(
                ForStmt(
                    init,
                    BinaryExpr(NameExpr(loopName), NameExpr(highName), BinaryExpr.Operator.LESS),
                    update,
                    loopBody
                )
            )
        } else {
            val domain = translateChild(iterable, outerEnv)
            result.addAll(domain.first.statements)
            result.add(
                ForEachStmt(
                    VariableDeclarationExpr(VariableDeclarator(loopType.clone(), loopName)),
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

    private fun combineAnd(expressions: List<Expression>): Expression? {
        var result: Expression? = null
        for (expression in expressions) {
            val clone = expression.clone()
            result = if (result == null) clone else BinaryExpr(result, clone, BinaryExpr.Operator.AND)
        }
        return result
    }

    private fun translateRangePrelude(
        bounds: Bounds,
        loopType: Type,
        loopName: String,
        env: Env,
        result: MutableList<Statement>
    ): Pair<String, Boolean> {
        val low = translateChild(bounds.lower, env)
        result.addAll(low.first.statements)
        result.add(
            ExpressionStmt(
                VariableDeclarationExpr(VariableDeclarator(loopType.clone(), loopName, low.second))
            )
        )
        val high = translateChild(bounds.upper, env)
        result.addAll(high.first.statements)
        val highVar = newSymbol("high_")
        result.add(
            ExpressionStmt(
                VariableDeclarationExpr(VariableDeclarator(loopType.clone(), highVar, high.second))
            )
        )
        return Pair(highVar, bounds.upperInclusive)
    }

    private fun emitIncrement(loopBody: BlockStmt, loopName: String, highVar: String, inclusive: Boolean) {
        if (inclusive) {
            loopBody.addAndGetStatement(
                IfStmt(
                    BinaryExpr(NameExpr(loopName), NameExpr(highVar), BinaryExpr.Operator.EQUALS),
                    BlockStmt().apply { addAndGetStatement(BreakStmt()) },
                    null
                )
            )
        }
        loopBody.addAndGetStatement(increment(loopName))
    }

    private fun translateForall(
        n: JmlQuantifiedExpr,
        variable: VariableDeclarator,
        loopName: String,
        loopType: Type,
        env: Env,
        bodyEnv: Env,
        bounds: Bounds
    ): Translated {
        val result = mutableListOf<Statement>()
        val rvalue = newSymbol("result_")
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
        val (highVar, inclusive) = translateRangePrelude(bounds, loopType, loopName, env, result)

        val predicate = combineAnd(bounds.residual + findPredicate(n))!!
        val predCode = translateChild(predicate, bodyEnv)
        val compare = if (inclusive) {
            BinaryExpr(NameExpr(loopName), NameExpr(highVar), BinaryExpr.Operator.LESS_EQUALS)
        } else {
            BinaryExpr(NameExpr(loopName), NameExpr(highVar), BinaryExpr.Operator.LESS)
        }
        val whileStmt = WhileStmt()
        whileStmt.setCondition(
            BinaryExpr(compare, NameExpr(rvalue), BinaryExpr.Operator.AND)
        )
        val body = BlockStmt()
        body.statements.addAll(predCode.first.statements)
        body.addAndGetStatement(
            ExpressionStmt(
                AssignExpr(
                    NameExpr(rvalue),
                    BinaryExpr(
                        NameExpr(rvalue),
                        EnclosedExpr(predCode.second),
                        BinaryExpr.Operator.AND
                    ),
                    AssignExpr.Operator.ASSIGN
                )
            )
        )
        emitIncrement(body, loopName, highVar, inclusive)
        whileStmt.setBody(body)
        result.add(whileStmt)
        return Translated(result, NameExpr(rvalue), PrimitiveType(PrimitiveType.Primitive.BOOLEAN))
    }

    private fun increment(variable: String): ExpressionStmt =
        ExpressionStmt(UnaryExpr(NameExpr(variable), UnaryExpr.Operator.POSTFIX_INCREMENT))

    private fun translateExists(
        n: JmlQuantifiedExpr,
        variable: VariableDeclarator,
        loopName: String,
        loopType: Type,
        env: Env,
        bodyEnv: Env,
        bounds: Bounds
    ): Translated {
        val result = mutableListOf<Statement>()
        val rvalue = newSymbol("result_")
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
        val (highVar, inclusive) = translateRangePrelude(bounds, loopType, loopName, env, result)

        val predicate = combineAnd(bounds.residual + findPredicate(n))!!
        val predCode = translateChild(predicate, bodyEnv)
        val compare = if (inclusive) {
            BinaryExpr(NameExpr(loopName), NameExpr(highVar), BinaryExpr.Operator.LESS_EQUALS)
        } else {
            BinaryExpr(NameExpr(loopName), NameExpr(highVar), BinaryExpr.Operator.LESS)
        }
        val whileStmt = WhileStmt()
        whileStmt.setCondition(
            BinaryExpr(
                compare,
                UnaryExpr(NameExpr(rvalue), UnaryExpr.Operator.LOGICAL_COMPLEMENT),
                BinaryExpr.Operator.AND
            )
        )
        val body = BlockStmt()
        body.statements.addAll(predCode.first.statements)
        body.addAndGetStatement(
            ExpressionStmt(
                AssignExpr(
                    NameExpr(rvalue),
                    BinaryExpr(
                        NameExpr(rvalue),
                        EnclosedExpr(predCode.second),
                        BinaryExpr.Operator.OR
                    ),
                    AssignExpr.Operator.ASSIGN
                )
            )
        )
        emitIncrement(body, loopName, highVar, inclusive)
        whileStmt.setBody(body)
        result.add(whileStmt)
        return Translated(result, NameExpr(rvalue), PrimitiveType(PrimitiveType.Primitive.BOOLEAN))
    }

    private fun translateClassicAccumulate(
        n: JmlQuantifiedExpr,
        variable: VariableDeclarator,
        loopName: String,
        loopType: Type,
        env: Env,
        bodyEnv: Env,
        bounds: Bounds,
        op: AssignExpr.Operator
    ): Translated {
        val result = mutableListOf<Statement>()
        val acc = newSymbol(if (op == AssignExpr.Operator.PLUS) "sum_" else "prod_")
        val accType = numericAccumulatorType(variable.type, findPredicate(n), bodyEnv)
        result.add(
            ExpressionStmt(
                VariableDeclarationExpr(
                    VariableDeclarator(
                        PrimitiveType(accType),
                        acc,
                        accumulatorInitializer(accType, op)
                    )
                )
            )
        )
        val (highVar, inclusive) = translateRangePrelude(bounds, loopType, loopName, env, result)

        val value = translateChild(findPredicate(n), bodyEnv)
        val filterExpression = combineAnd(bounds.residual)
        val loopBody = BlockStmt()
        val assign = ExpressionStmt(AssignExpr(NameExpr(acc), value.second, op))
        if (filterExpression != null) {
            val filter = translateChild(filterExpression, bodyEnv)
            loopBody.statements.addAll(filter.first.statements)
            val ifBlock = BlockStmt()
            ifBlock.statements.addAll(value.first.statements)
            ifBlock.addAndGetStatement(assign)
            loopBody.addAndGetStatement(IfStmt(filter.second, ifBlock, null))
        } else {
            loopBody.statements.addAll(value.first.statements)
            loopBody.addAndGetStatement(assign)
        }
        emitIncrement(loopBody, loopName, highVar, inclusive)

        val whileStmt = WhileStmt()
        val compare = if (inclusive) {
            BinaryExpr(NameExpr(loopName), NameExpr(highVar), BinaryExpr.Operator.LESS_EQUALS)
        } else {
            BinaryExpr(NameExpr(loopName), NameExpr(highVar), BinaryExpr.Operator.LESS)
        }
        whileStmt.setCondition(compare)
        whileStmt.setBody(loopBody)
        result.add(whileStmt)
        return Translated(result, NameExpr(acc), PrimitiveType(accType))
    }

    private fun translateClassicCount(
        n: JmlQuantifiedExpr,
        variable: VariableDeclarator,
        loopName: String,
        loopType: Type,
        env: Env,
        bodyEnv: Env,
        bounds: Bounds
    ): Translated {
        val result = mutableListOf<Statement>()
        val acc = newSymbol("num_")
        result.add(
            ExpressionStmt(
                VariableDeclarationExpr(
                    VariableDeclarator(
                        PrimitiveType(PrimitiveType.Primitive.INT),
                        acc,
                        IntegerLiteralExpr("0")
                    )
                )
            )
        )
        val (highVar, inclusive) = translateRangePrelude(bounds, loopType, loopName, env, result)

        val predicate = combineAnd(bounds.residual + findPredicate(n))!!
        val pred = translateChild(predicate, bodyEnv)
        val loopBody = BlockStmt()
        loopBody.statements.addAll(pred.first.statements)
        loopBody.addAndGetStatement(
            IfStmt(
                pred.second,
                ExpressionStmt(UnaryExpr(NameExpr(acc), UnaryExpr.Operator.PREFIX_INCREMENT)),
                null
            )
        )
        emitIncrement(loopBody, loopName, highVar, inclusive)

        val whileStmt = WhileStmt()
        val compare = if (inclusive) {
            BinaryExpr(NameExpr(loopName), NameExpr(highVar), BinaryExpr.Operator.LESS_EQUALS)
        } else {
            BinaryExpr(NameExpr(loopName), NameExpr(highVar), BinaryExpr.Operator.LESS)
        }
        whileStmt.setCondition(compare)
        whileStmt.setBody(loopBody)
        result.add(whileStmt)
        return Translated(result, NameExpr(acc), PrimitiveType(PrimitiveType.Primitive.INT))
    }

    private fun numericAccumulatorType(boundType: Type, value: Expression, env: Env): PrimitiveType.Primitive {
        numericPrimitive(boundType)?.let { return it }
        val inferred = inferType(value, env)
        return numericPrimitive(inferred) ?: PrimitiveType.Primitive.INT
    }

    private fun numericPrimitive(type: Type?): PrimitiveType.Primitive? = when (type) {
        is PrimitiveType -> when (type.type) {
            PrimitiveType.Primitive.BYTE,
            PrimitiveType.Primitive.SHORT,
            PrimitiveType.Primitive.CHAR,
            PrimitiveType.Primitive.INT -> PrimitiveType.Primitive.INT

            PrimitiveType.Primitive.LONG -> PrimitiveType.Primitive.LONG

            PrimitiveType.Primitive.FLOAT -> PrimitiveType.Primitive.FLOAT

            PrimitiveType.Primitive.DOUBLE -> PrimitiveType.Primitive.DOUBLE

            PrimitiveType.Primitive.BOOLEAN -> null
        }

        is ClassOrInterfaceType -> when (type.name.asString()) {
            "Byte", "Short", "Character", "Integer" -> PrimitiveType.Primitive.INT
            "Long" -> PrimitiveType.Primitive.LONG
            "Float" -> PrimitiveType.Primitive.FLOAT
            "Double" -> PrimitiveType.Primitive.DOUBLE
            else -> null
        }

        else -> null
    }

    private fun accumulatorInitializer(
        primitive: PrimitiveType.Primitive,
        op: AssignExpr.Operator
    ): Expression {
        val plus = op == AssignExpr.Operator.PLUS
        return when (primitive) {
            PrimitiveType.Primitive.INT -> IntegerLiteralExpr(if (plus) "0" else "1")
            PrimitiveType.Primitive.LONG -> LongLiteralExpr(if (plus) "0L" else "1L")
            PrimitiveType.Primitive.FLOAT -> DoubleLiteralExpr(if (plus) "0.0f" else "1.0f")
            PrimitiveType.Primitive.DOUBLE -> DoubleLiteralExpr(if (plus) "0.0" else "1.0")
            else -> IntegerLiteralExpr(if (plus) "0" else "1")
        }
    }

    private fun translateLet(n: JmlLetExpr, env: Env): Translated {
        val statements = mutableListOf<Statement>()
        var currentEnv = env
        for (declarator in n.variables.variables) {
            val original = declarator.nameAsString
            val initializer = declarator.initializer.orElse(null)
                ?: throw UnsupportedJmlException(
                    declarator,
                    "\\let variable '$original' has no initializer"
                )
            val target = newTargetForAssignment().asString()
            val initializerTranslation = translateExpression(initializer, currentEnv)
            statements.addAll(initializerTranslation.statements)
            val type = if (declarator.type is VarType) {
                initializerTranslation.type?.clone() ?: VarType()
            } else {
                declarator.type.clone()
            }
            val declaration = VariableDeclarationExpr(
                VariableDeclarator(type, target, initializerTranslation.expr)
            )
            declaration.addModifier(Modifier.DefaultKeyword.FINAL)
            statements.add(ExpressionStmt(declaration))
            currentEnv = currentEnv.withBinding(
                original,
                target,
                if (declarator.type is VarType) null else declarator.type.clone()
            )
        }
        val body = translateExpression(n.body, currentEnv)
        statements.addAll(body.statements)
        return Translated(statements, body.expr, body.type)
    }

    private fun inferType(e: Expression, env: Env): Type? {
        if (e is NameExpr) {
            return env.types[e.nameAsString]?.clone()
        }
        if (e is EnclosedExpr) {
            return inferType(e.inner, env)
        }
        if (e is CastExpr) {
            return e.type.clone()
        }
        try {
            return JMLUtils.resolvedType2Type(e.calculateResolvedType())
        } catch (_: Throwable) {
            // Resolution is optional: fall through to syntactic inference.
        }
        return when (e) {
            is BooleanLiteralExpr -> PrimitiveType(PrimitiveType.Primitive.BOOLEAN)

            is CharLiteralExpr -> PrimitiveType(PrimitiveType.Primitive.CHAR)

            is IntegerLiteralExpr -> PrimitiveType(PrimitiveType.Primitive.INT)

            is LongLiteralExpr -> PrimitiveType(PrimitiveType.Primitive.LONG)

            is StringLiteralExpr -> ClassOrInterfaceType(null, "String")

            is DoubleLiteralExpr -> if (e.value.endsWith("f", ignoreCase = true)) {
                PrimitiveType(PrimitiveType.Primitive.FLOAT)
            } else {
                PrimitiveType(PrimitiveType.Primitive.DOUBLE)
            }

            is UnaryExpr -> when (e.operator) {
                UnaryExpr.Operator.LOGICAL_COMPLEMENT ->
                    PrimitiveType(PrimitiveType.Primitive.BOOLEAN)

                else -> inferType(e.expression, env)
            }

            is BinaryExpr -> when (e.operator) {
                BinaryExpr.Operator.OR, BinaryExpr.Operator.AND,
                BinaryExpr.Operator.EQUALS, BinaryExpr.Operator.NOT_EQUALS,
                BinaryExpr.Operator.LESS, BinaryExpr.Operator.GREATER,
                BinaryExpr.Operator.LESS_EQUALS, BinaryExpr.Operator.GREATER_EQUALS,
                BinaryExpr.Operator.IMPLICATION, BinaryExpr.Operator.RIMPLICATION,
                BinaryExpr.Operator.EQUIVALENCE ->
                    PrimitiveType(PrimitiveType.Primitive.BOOLEAN)

                else -> numericPromotion(inferType(e.left, env), inferType(e.right, env))
            }

            is ConditionalExpr -> inferType(e.thenExpr, env) ?: inferType(e.elseExpr, env)

            is AssignExpr -> inferType(e.target, env)

            else -> null
        }
    }

    private fun numericPromotion(left: Type?, right: Type?): Type? {
        val leftName = primitiveName(left)
        val rightName = primitiveName(right)
        if (leftName == "double" || rightName == "double") {
            return PrimitiveType(PrimitiveType.Primitive.DOUBLE)
        }
        if (leftName == "float" || rightName == "float") {
            return PrimitiveType(PrimitiveType.Primitive.FLOAT)
        }
        if (leftName == "long" || rightName == "long") {
            return PrimitiveType(PrimitiveType.Primitive.LONG)
        }
        if (leftName != null || rightName != null) {
            return PrimitiveType(PrimitiveType.Primitive.INT)
        }
        if (left is ClassOrInterfaceType && left.name.asString() == "String") {
            return left.clone()
        }
        if (right is ClassOrInterfaceType && right.name.asString() == "String") {
            return right.clone()
        }
        return null
    }

    private fun primitiveName(type: Type?): String? = when (type) {
        is PrimitiveType -> type.type.asString()

        is ClassOrInterfaceType -> when (type.name.asString()) {
            "Double" -> "double"
            "Float" -> "float"
            "Long" -> "long"
            "Integer", "Short", "Byte", "Character" -> "int"
            else -> null
        }

        else -> null
    }

    private fun isNumericType(type: Type): Boolean = when (type) {
        is PrimitiveType -> type.type != PrimitiveType.Primitive.BOOLEAN
        is VarType -> true
        is ClassOrInterfaceType -> type.name.asString() in BOXED_NUMERIC_TYPES
        else -> false
    }

    companion object {
        private val SUPPORTED_BINDERS = setOf(
            JmlQuantifiedExpr.JmlDefaultBinder.FORALL,
            JmlQuantifiedExpr.JmlDefaultBinder.EXISTS,
            JmlQuantifiedExpr.JmlDefaultBinder.SUM,
            JmlQuantifiedExpr.JmlDefaultBinder.PRODUCT,
            JmlQuantifiedExpr.JmlDefaultBinder.NUM_OF
        )
        private val BOXED_NUMERIC_TYPES = setOf(
            "Byte", "Short", "Character", "Integer", "Long", "Float", "Double"
        )

        private data class Bounds(
            val lower: Expression,
            val upper: Expression,
            val upperInclusive: Boolean,
            val residual: List<Expression>
        )

        private fun unwrapEnclosed(expression: Expression): Expression = when (expression) {
            is EnclosedExpr -> unwrapEnclosed(expression.inner)
            else -> expression
        }

        private fun flattenConjuncts(expression: Expression): List<Expression> {
            val unwrapped = unwrapEnclosed(expression)
            return when (unwrapped) {
                is JmlMultiCompareExpr -> flattenConjuncts(JMLUtils.unroll(unwrapped))

                is BinaryExpr -> if (unwrapped.operator == BinaryExpr.Operator.AND) {
                    flattenConjuncts(unwrapped.left) + flattenConjuncts(unwrapped.right)
                } else {
                    listOf(unwrapped)
                }

                else -> listOf(unwrapped)
            }
        }

        private fun containsVariable(expression: Expression, variable: String): Boolean =
            expression.findAll(NameExpr::class.java).any { it.nameAsString == variable }

        private fun withOne(expression: Expression): Expression {
            val base = when (expression) {
                is BinaryExpr -> if (expression.operator in NEEDS_PARENTHESES_BEFORE_PLUS) {
                    EnclosedExpr(expression.clone())
                } else {
                    expression.clone()
                }

                is ConditionalExpr, is AssignExpr -> EnclosedExpr(expression.clone())

                else -> expression.clone()
            }
            return BinaryExpr(base, IntegerLiteralExpr("1"), BinaryExpr.Operator.PLUS)
        }

        private val NEEDS_PARENTHESES_BEFORE_PLUS = setOf(
            BinaryExpr.Operator.OR,
            BinaryExpr.Operator.AND,
            BinaryExpr.Operator.BINARY_OR,
            BinaryExpr.Operator.BINARY_AND,
            BinaryExpr.Operator.XOR,
            BinaryExpr.Operator.EQUALS,
            BinaryExpr.Operator.NOT_EQUALS,
            BinaryExpr.Operator.LESS,
            BinaryExpr.Operator.LESS_EQUALS,
            BinaryExpr.Operator.GREATER,
            BinaryExpr.Operator.GREATER_EQUALS,
            BinaryExpr.Operator.LEFT_SHIFT,
            BinaryExpr.Operator.SIGNED_RIGHT_SHIFT,
            BinaryExpr.Operator.UNSIGNED_RIGHT_SHIFT,
            BinaryExpr.Operator.IMPLICATION,
            BinaryExpr.Operator.RIMPLICATION,
            BinaryExpr.Operator.EQUIVALENCE,
            BinaryExpr.Operator.SUBTYPE,
            BinaryExpr.Operator.RANGE,
            BinaryExpr.Operator.SUB_LOCK,
            BinaryExpr.Operator.SUB_LOCKE
        )

        private fun extractBounds(rangeClause: Expression, variable: String, node: Node): Bounds {
            val conjuncts = flattenConjuncts(rangeClause)
            val lowers = mutableListOf<Expression>()
            val uppers = mutableListOf<Pair<Expression, Boolean>>()
            val residual = mutableListOf<Expression>()
            for (conjunct in conjuncts) {
                val c = unwrapEnclosed(conjunct)
                var classified = false
                if (c is BinaryExpr && c.operator in COMPARISON_OPERATORS) {
                    val left = unwrapEnclosed(c.left)
                    val right = unwrapEnclosed(c.right)
                    val leftIsVariable = left is NameExpr && left.nameAsString == variable
                    val rightIsVariable = right is NameExpr && right.nameAsString == variable
                    if (leftIsVariable && !containsVariable(right, variable)) {
                        when (c.operator) {
                            BinaryExpr.Operator.LESS -> {
                                uppers.add(Pair(right.clone(), false))
                                classified = true
                            }

                            BinaryExpr.Operator.LESS_EQUALS -> {
                                uppers.add(Pair(right.clone(), true))
                                classified = true
                            }

                            BinaryExpr.Operator.GREATER -> {
                                lowers.add(withOne(right))
                                classified = true
                            }

                            BinaryExpr.Operator.GREATER_EQUALS -> {
                                lowers.add(right.clone())
                                classified = true
                            }

                            else -> Unit
                        }
                    } else if (rightIsVariable && !containsVariable(left, variable)) {
                        when (c.operator) {
                            BinaryExpr.Operator.LESS -> {
                                lowers.add(withOne(left))
                                classified = true
                            }

                            BinaryExpr.Operator.LESS_EQUALS -> {
                                lowers.add(left.clone())
                                classified = true
                            }

                            BinaryExpr.Operator.GREATER -> {
                                uppers.add(Pair(left.clone(), false))
                                classified = true
                            }

                            BinaryExpr.Operator.GREATER_EQUALS -> {
                                uppers.add(Pair(left.clone(), true))
                                classified = true
                            }

                            else -> Unit
                        }
                    }
                }
                if (!classified) {
                    residual.add(c.clone())
                }
            }
            if (lowers.size > 1) {
                throw UnsupportedJmlException(
                    node,
                    "Quantifier range clause has multiple lower bounds for variable '$variable'"
                )
            }
            if (lowers.isEmpty()) {
                throw UnsupportedJmlException(
                    node,
                    "Quantifier range clause has no lower bound for variable '$variable'"
                )
            }
            if (uppers.size > 1) {
                throw UnsupportedJmlException(
                    node,
                    "Quantifier range clause has multiple upper bounds for variable '$variable'"
                )
            }
            if (uppers.isEmpty()) {
                throw UnsupportedJmlException(
                    node,
                    "Quantifier range clause has no upper bound for variable '$variable'"
                )
            }
            return Bounds(lowers[0], uppers[0].first, uppers[0].second, residual)
        }

        private val COMPARISON_OPERATORS = setOf(
            BinaryExpr.Operator.LESS,
            BinaryExpr.Operator.LESS_EQUALS,
            BinaryExpr.Operator.GREATER,
            BinaryExpr.Operator.GREATER_EQUALS
        )

        fun findBound(n: JmlQuantifiedExpr): Expression {
            if (n.expressions.size == 2) {
                return n.expressions[0]
            }
            throw UnsupportedJmlException(
                n,
                "Unsupported quantifier shape: expected a range clause and a predicate " +
                    "(found ${n.expressions.size} expressions)"
            )
        }

        fun findLowerBound(n: JmlQuantifiedExpr, variable: String): Expression {
            if (n.expressions.size != 2) {
                throw UnsupportedJmlException(
                    n,
                    "Unsupported quantifier shape: expected a range clause and a predicate " +
                        "(found ${n.expressions.size} expressions)"
                )
            }
            return extractBounds(findBound(n), variable, n).lower
        }
    }
}
