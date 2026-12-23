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
import io.github.jmltoolkit.utils.Pattern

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
                throw UnsupportedJmlException(n, "Unsupported comparison in upper bound for '$variable'")
            }
        }

        val ph: Expression = NameExpr("_")
        run {
            val be = BinaryExpr(NameExpr(variable), ph, BinaryExpr.Operator.LESS)
            val pattern = Pattern(be)
            pattern.addPlaceholder(ph, "max")
            val result = pattern.find(e)
            if (result != null) return result["max"] as Expression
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
            if (result != null) return result["max"] as Expression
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

        throw UnsupportedJmlException(n, "Quantifier range clause has no upper bound for variable '$variable'")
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
        if (n.variables.size == 1) {
            val binding = n.variables[0]
            if (binding is JmlQuantifiedVariable && binding.iterable.isPresent) {
                val iterable = binding.iterable.get()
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
                if (iterable is BinaryExpr && iterable.operator == BinaryExpr.Operator.RANGE &&
                    !isNumericType(binding.type)
                ) {
                    throw UnsupportedJmlException(
                        n,
                        "Range quantifier over non-numeric type '${binding.type}' is not supported"
                    )
                }
                val original = binding.nameAsString
                val loopName = context.claimBinder(original)
                val loopType = if (iterable is BinaryExpr &&
                    iterable.operator == BinaryExpr.Operator.RANGE &&
                    binding.type is VarType
                ) {
                    PrimitiveType(PrimitiveType.Primitive.INT)
                } else {
                    binding.type.clone()
                }
                val bodyEnv = env.withBinding(original, loopName, loopType)
                return translateElementQuantified(n, binding, loopName, loopType, env, bodyEnv)
            }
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
        val variable = n.variables[0]
        if (!isNumericType(variable.type)) {
            throw UnsupportedJmlException(
                n,
                "Classic quantifier variable '${variable.nameAsString}' has non-numeric type " +
                    "'${variable.type}'"
            )
        }
        val original = variable.nameAsString
        val loopName = context.claimBinder(original)
        val loopType = variable.type.clone()
        val bodyEnv = env.withBinding(original, loopName, loopType)
        return when (n.binder) {
            JmlQuantifiedExpr.JmlDefaultBinder.FORALL ->
                translateForall(n, variable, loopName, loopType, env, bodyEnv)

            JmlQuantifiedExpr.JmlDefaultBinder.EXISTS ->
                translateExists(n, variable, loopName, loopType, env, bodyEnv)

            JmlQuantifiedExpr.JmlDefaultBinder.SUM ->
                translateClassicAccumulate(n, variable, loopName, loopType, env, bodyEnv, "0", AssignExpr.Operator.PLUS)

            JmlQuantifiedExpr.JmlDefaultBinder.PRODUCT ->
                translateClassicAccumulate(n, variable, loopName, loopType, env, bodyEnv, "1", AssignExpr.Operator.MULTIPLY)

            JmlQuantifiedExpr.JmlDefaultBinder.NUM_OF ->
                translateClassicCount(n, variable, loopName, loopType, env, bodyEnv)

            else -> throw IllegalArgumentException("Unsupport quantifier " + n.binder)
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
            translateElementAccumulate(n, binding, loopName, loopType, outerEnv, bodyEnv, "0", AssignExpr.Operator.PLUS)

        JmlQuantifiedExpr.JmlDefaultBinder.PRODUCT ->
            translateElementAccumulate(n, binding, loopName, loopType, outerEnv, bodyEnv, "1", AssignExpr.Operator.MULTIPLY)

        JmlQuantifiedExpr.JmlDefaultBinder.NUM_OF ->
            translateElementCount(n, binding, loopName, loopType, outerEnv, bodyEnv)

        else -> throw IllegalArgumentException("Unsupport quantifier " + n.binder)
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
        val value = translateChild(findPredicate(n), bodyEnv)
        val filters = filtersOf(n)
        val loopBody = BlockStmt()
        val assign = ExpressionStmt(AssignExpr(NameExpr(acc), value.second, op))
        loopBody.addAndGetStatement(value.first)
        if (filters != null) {
            loopBody.addAndGetStatement(IfStmt(filters, assign, null))
        } else {
            loopBody.addAndGetStatement(assign)
        }
        emitElementLoop(binding, loopName, loopType, outerEnv, result, loopBody)
        return Translated(result, NameExpr(acc), PrimitiveType(PrimitiveType.Primitive.INT))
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
        loopBody.addAndGetStatement(pred.first)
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
        if (iterable is BinaryExpr && iterable.operator == BinaryExpr.Operator.RANGE) {
            val low = translateChild(iterable.left, outerEnv)
            val high = translateChild(iterable.right, outerEnv)
            result.add(low.first)
            result.add(high.first)
            val init = NodeList<Expression>()
            init.add(VariableDeclarationExpr(VariableDeclarator(loopType.clone(), loopName, low.second)))
            val update = NodeList<Expression>()
            update.add(UnaryExpr(NameExpr(loopName), UnaryExpr.Operator.POSTFIX_INCREMENT))
            result.add(
                ForStmt(
                    init,
                    BinaryExpr(NameExpr(loopName), high.second, BinaryExpr.Operator.LESS),
                    update,
                    loopBody
                )
            )
        } else {
            val domain = translateChild(iterable, outerEnv)
            result.add(domain.first)
            result.add(
                ForEachStmt(
                    VariableDeclarationExpr(
                        VariableDeclarator(loopType.clone(), loopName)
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

    private fun translateForall(
        n: JmlQuantifiedExpr,
        variable: VariableDeclarator,
        loopName: String,
        loopType: Type,
        env: Env,
        bodyEnv: Env
    ): Translated {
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

        val lowCode = translateChild(requireNotNull(findLowerBound(n, variable.nameAsString)), env)
        result.add(
            ExpressionStmt(
                VariableDeclarationExpr(
                    VariableDeclarator(loopType.clone(), loopName)
                )
            )
        )
        lowCode.first.addAndGetStatement(
            ExpressionStmt(AssignExpr(NameExpr(loopName), lowCode.second, AssignExpr.Operator.ASSIGN))
        )
        result.add(lowCode.first)

        val highCode = translateChild(requireNotNull(findUpperBound(n, variable.nameAsString)), env)
        result.add(
            ExpressionStmt(
                VariableDeclarationExpr(
                    VariableDeclarator(loopType.clone(), highVar)
                )
            )
        )
        highCode.first.addAndGetStatement(
            ExpressionStmt(AssignExpr(NameExpr(highVar), highCode.second, AssignExpr.Operator.ASSIGN))
        )
        result.add(highCode.first)

        val predCode = translateChild(findPredicate(n), bodyEnv)

        val whileStmt = WhileStmt()
        val lessThanExpr = BinaryExpr(
            NameExpr(loopName),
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
            ExpressionStmt(AssignExpr(NameExpr(predVar), predCode.second, AssignExpr.Operator.ASSIGN))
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
        body.addAndGetStatement(increment(loopName))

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
        bodyEnv: Env
    ): Translated {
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

        val lowCode = translateChild(requireNotNull(findLowerBound(n, variable.nameAsString)), env)
        result.add(
            ExpressionStmt(
                VariableDeclarationExpr(
                    VariableDeclarator(loopType.clone(), loopName)
                )
            )
        )
        lowCode.first.addAndGetStatement(
            ExpressionStmt(AssignExpr(NameExpr(loopName), lowCode.second, AssignExpr.Operator.ASSIGN))
        )
        result.add(lowCode.first)

        val highCode = translateChild(requireNotNull(findUpperBound(n, variable.nameAsString)), env)
        result.add(
            ExpressionStmt(
                VariableDeclarationExpr(
                    VariableDeclarator(loopType.clone(), highVar)
                )
            )
        )
        highCode.first.addAndGetStatement(
            ExpressionStmt(AssignExpr(NameExpr(highVar), highCode.second, AssignExpr.Operator.ASSIGN))
        )
        result.add(highCode.first)

        val predCode = translateChild(findPredicate(n), bodyEnv)

        val whileStmt = WhileStmt()
        val lessThanExpr = BinaryExpr(
            NameExpr(loopName),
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
            ExpressionStmt(AssignExpr(NameExpr(predVar), predCode.second, AssignExpr.Operator.ASSIGN))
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
        body.addAndGetStatement(increment(loopName))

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
        val highVar = newSymbol("high_")
        val low = translateChild(requireNotNull(findLowerBound(n, variable.nameAsString)), env)
        val high = translateChild(requireNotNull(findUpperBound(n, variable.nameAsString)), env)
        result.add(
            ExpressionStmt(
                VariableDeclarationExpr(VariableDeclarator(loopType.clone(), loopName))
            )
        )
        low.first.addAndGetStatement(
            ExpressionStmt(AssignExpr(NameExpr(loopName), low.second, AssignExpr.Operator.ASSIGN))
        )
        result.add(low.first)
        result.add(
            ExpressionStmt(VariableDeclarationExpr(VariableDeclarator(loopType.clone(), highVar)))
        )
        high.first.addAndGetStatement(
            ExpressionStmt(AssignExpr(NameExpr(highVar), high.second, AssignExpr.Operator.ASSIGN))
        )
        result.add(high.first)

        val value = translateChild(findPredicate(n), bodyEnv)
        val loopBody = BlockStmt()
        loopBody.addAndGetStatement(value.first)
        loopBody.addAndGetStatement(ExpressionStmt(AssignExpr(NameExpr(acc), value.second, op)))
        loopBody.addAndGetStatement(increment(loopName))

        val whileStmt = WhileStmt()
        whileStmt.setCondition(
            BinaryExpr(NameExpr(loopName), NameExpr(highVar), BinaryExpr.Operator.LESS)
        )
        whileStmt.setBody(loopBody)
        result.add(whileStmt)
        return Translated(result, NameExpr(acc), PrimitiveType(PrimitiveType.Primitive.INT))
    }

    private fun translateClassicCount(
        n: JmlQuantifiedExpr,
        variable: VariableDeclarator,
        loopName: String,
        loopType: Type,
        env: Env,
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
        val highVar = newSymbol("high_")
        val low = translateChild(requireNotNull(findLowerBound(n, variable.nameAsString)), env)
        val high = translateChild(requireNotNull(findUpperBound(n, variable.nameAsString)), env)
        result.add(
            ExpressionStmt(
                VariableDeclarationExpr(VariableDeclarator(loopType.clone(), loopName))
            )
        )
        low.first.addAndGetStatement(
            ExpressionStmt(AssignExpr(NameExpr(loopName), low.second, AssignExpr.Operator.ASSIGN))
        )
        result.add(low.first)
        result.add(
            ExpressionStmt(VariableDeclarationExpr(VariableDeclarator(loopType.clone(), highVar)))
        )
        high.first.addAndGetStatement(
            ExpressionStmt(AssignExpr(NameExpr(highVar), high.second, AssignExpr.Operator.ASSIGN))
        )
        result.add(high.first)

        val pred = translateChild(findPredicate(n), bodyEnv)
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
        loopBody.addAndGetStatement(increment(loopName))

        val whileStmt = WhileStmt()
        whileStmt.setCondition(
            BinaryExpr(NameExpr(loopName), NameExpr(highVar), BinaryExpr.Operator.LESS)
        )
        whileStmt.setBody(loopBody)
        result.add(whileStmt)
        return Translated(result, NameExpr(acc), PrimitiveType(PrimitiveType.Primitive.INT))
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
            val initExpr = renamePlain(initializer, currentEnv)
            val type = if (declarator.type is VarType) VarType() else declarator.type.clone()
            val declaration = VariableDeclarationExpr(
                VariableDeclarator(type, target, initExpr)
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
                    throw UnsupportedJmlException(n, "Unsupported comparison in lower bound for '$variable'")
                }
            }

            val ph: Expression = NameExpr("_")
            run {
                val be = BinaryExpr(NameExpr(variable), ph, BinaryExpr.Operator.GREATER_EQUALS)
                val pattern = Pattern(be)
                pattern.addPlaceholder(ph, "min")
                val result = pattern.find(e)
                if (result != null) return result["min"] as Expression
            }

            run {
                val be = BinaryExpr(NameExpr(variable), ph, BinaryExpr.Operator.GREATER)
                val pattern = Pattern(be)
                pattern.addPlaceholder(ph, "min")
                val result = pattern.find(e)
                if (result != null) {
                    return BinaryExpr(
                        result["min"] as Expression,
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
                if (result != null) return result["min"] as Expression
            }

            run {
                val be = BinaryExpr(ph, NameExpr(variable), BinaryExpr.Operator.LESS)
                val pattern = Pattern(be)
                pattern.addPlaceholder(ph, "min")
                val result = pattern.find(e)
                if (result != null) {
                    return BinaryExpr(
                        result["min"] as Expression,
                        IntegerLiteralExpr("1"),
                        BinaryExpr.Operator.PLUS
                    )
                }
            }

            throw UnsupportedJmlException(n, "Quantifier range clause has no lower bound for variable '$variable'")
        }
    }
}
