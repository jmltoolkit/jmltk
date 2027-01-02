/* This file is part of jmltoolkit project - https://github.com/jmltoolkit
 * jmltk is licensed under the Lesser GNU General Public License Version 2 and Apache License
 * SPDX-License-Identifier: LGPL-3.0-or-later Apache-2.0
 */
package io.github.jmltoolkit.smt

import com.github.javaparser.ast.ArrayCreationLevel
import com.github.javaparser.ast.NodeList
import com.github.javaparser.ast.body.Parameter
import com.github.javaparser.ast.body.VariableDeclarator
import com.github.javaparser.ast.expr.*
import com.github.javaparser.ast.key.KeyEscapeExpression
import com.github.javaparser.ast.key.KeyPassiveExpression
import com.github.javaparser.ast.key.sv.KeyExpressionSV
import com.github.javaparser.ast.jml.body.JmlLemmaDeclaration
import com.github.javaparser.ast.jml.expr.*
import com.github.javaparser.ast.jml.expr.JmlQuantifiedExpr.JmlDefaultBinder
import com.github.javaparser.ast.type.ArrayType
import com.github.javaparser.ast.type.ClassOrInterfaceType
import com.github.javaparser.ast.type.PrimitiveType
import com.github.javaparser.ast.type.Type
import com.github.javaparser.ast.type.UnknownType
import com.github.javaparser.ast.type.VarType
import com.github.javaparser.ast.visitor.GenericVisitorAdapter
import com.github.javaparser.jml.JmlQuantifierDesugarer
import com.github.javaparser.resolution.declarations.ResolvedValueDeclaration
import com.github.javaparser.resolution.types.ResolvedPrimitiveType
import com.github.javaparser.resolution.types.ResolvedType
import io.github.jmltoolkit.smt.model.SAtom
import io.github.jmltoolkit.smt.model.SExpr
import io.github.jmltoolkit.smt.model.SList
import io.github.jmltoolkit.smt.model.SmtType
import io.github.jmltoolkit.utils.JMLUtils
import java.math.BigInteger

/**
 * Symbol-resolution based translator from Java/JML AST expressions to SMT terms.
 *
 * Example:
 * ```
 * val query = SmtQuery()
 * val visitor = JmlExpr2Smt(query, IntArithmeticTranslator(query))
 * val term = expression.accept(visitor, null)
 * ```
 *
 * This is the legacy translation path: it relies on JavaParser symbol resolution
 * and declares its symbols lazily in the [SmtQuery]. The VCG uses its own
 * `io.github.jmltoolkit.vcg.ExprTranslator`, which translates against an explicit
 * SSA environment (including `\old` and local binders) and carries its own
 * framing/type-hierarchy state. Both encoders share [ArithmeticTranslator],
 * [SmtQuery] and [SmtTermFactory]; consolidating them into one encoder is a
 * tracked follow-up to avoid maintaining two expression encoders.
 *
 * @author Alexander Weigl
 * @version 1 (01.07.22)
 */
@Deprecated(
    "Legacy symbol-resolution translator; new verification code should use the VCG ExprTranslator. " +
        "Consolidation of the two SMT encoders is tracked as follow-up."
)
class JmlExpr2Smt(
    private val smtLog: SmtQuery,
    val translator: ArithmeticTranslator,
    private val datatypeHandler: (MethodCallExpr) -> SExpr? = { null },
    private val matchHandler: (JmlMatchExpr) -> SExpr? = { null },
) : GenericVisitorAdapter<SExpr, Any?>() {

    private val boundedVars = VariableStack()
    private val externalVariables = HashMap<String, Pair<SmtType, ResolvedType?>>()

    /**
     * Declares a variable whose declared type is known by the caller (for example
     * an unresolved element-domain array). Subsequent name translations reuse the
     * external declaration rather than falling back to the active integer sort.
     *
     * Example:
     * ```
     * smt.declareVariable("ary", SmtType.Array(SmtType.BV32, SmtType.BV32))
     * ```
     */
    fun declareVariable(name: String, sort: SmtType, javaType: ResolvedType? = null) {
        externalVariables[name] = sort to javaType
        ensureObjectSortFor(sort)
        smtLog.declareConst(name, sort)
    }

    /**
     * Returns whether [name] is currently bound by a quantifier or `\let`
     * translation context.
     */
    fun isBound(name: String): Boolean = boundedVars.contains(name)

    private fun ensureObjectSort() {
        smtLog.addCommand(
            termFactory.command(
                "declare-sort",
                termFactory.symbol("U"),
                termFactory.intValue(0L)
            )
        )
    }

    private fun ensureObjectSortFor(sort: SmtType?) {
        if (containsObjectSort(sort)) ensureObjectSort()
    }

    private fun containsObjectSort(sort: SmtType?): Boolean = when (sort) {
        null -> false
        SmtType.JAVA_OBJECT -> true
        is SmtType.Array -> containsObjectSort(sort.from) || containsObjectSort(sort.to)
        is SmtType.Seq -> containsObjectSort(sort.of)
        is SmtType.Datatype -> sort.args.any { containsObjectSort(it) }
        else -> false
    }

    /**
     * Translates a declared Java/JML type to the SMT sort of the active
     * arithmetic translator without requiring a symbol resolver for primitive
     * and array types.
     *
     * Example:
     * ```
     * val smt = JmlExpr2Smt(query, BitVectorArithmeticTranslator(query))
     * val sort = smt.sortOf(ArrayType(PrimitiveType.intType()))
     * // BOUNDED: (Array (_ BitVec 32) (_ BitVec 32)), UNBOUNDED: (Array Int Int)
     * ```
     */
    fun sortOf(type: Type): SmtType {
        val resolved = try {
            type.resolve()
        } catch (e: Exception) {
            null
        }
        if (resolved != null) {
            try {
                val sort = translator.getType(resolved)
                ensureObjectSortFor(sort)
                return sort
            } catch (e: Exception) {
                // Fall through to the syntactic type mapping below.
            }
        }
        return when (type) {
            is PrimitiveType -> translator.getType(ResolvedPrimitiveType.byName(type.type.name))

            is ArrayType -> SmtType.Array(
                translator.getType(ResolvedPrimitiveType.INT),
                sortOf(type.elementType)
            )

            is ClassOrInterfaceType, is UnknownType -> SmtType.JAVA_OBJECT.also { ensureObjectSort() }

            is VarType -> translator.getType(ResolvedPrimitiveType.INT)

            else -> SmtType.JAVA_OBJECT.also { ensureObjectSort() }
        }
    }

    /**
     * Evaluates [block] with [variables] pushed on the bound-variable stack, so
     * translating names resolves them to the binder sort instead of freeing a
     * constant of the enclosing scope.
     *
     * Example:
     * ```
     * smt.withBoundVariables(variables) { expression.accept(smt, null) }
     * ```
     */
    fun <T> withBoundVariables(
        variables: NodeList<VariableDeclarator>,
        block: () -> T
    ): T = withBoundVariables(variables, variables.map { sortOf(it.type) }, block)

    /**
     * Evaluates [block] with [variables] bound at the explicitly supplied [sorts].
     * The caller must provide one sort per variable; this overload keeps binder
     * terms and translated name lookups aligned.
     */
    fun <T> withBoundVariables(
        variables: NodeList<VariableDeclarator>,
        sorts: List<SmtType>,
        block: () -> T
    ): T {
        sorts.forEach { sort -> ensureObjectSortFor(sort) }
        return boundedVars.bind(translator, variables, sorts, block)
    }

    /** Overload for a `\let` declaration's [VariableDeclarationExpr]. */
    fun <T> withBoundVariables(
        variables: VariableDeclarationExpr,
        block: () -> T
    ): T = withBoundVariables(variables.variables, block)

    override fun visit(n: ArrayAccessExpr, arg: Any?): SExpr {
        val array = n.name.accept(this, arg)
        val indexRaw = n.index.accept(this, arg)
        val arraySort = array.smtType as? SmtType.Array
        val indexSort = arraySort?.from ?: translator.getType(ResolvedPrimitiveType.INT)
        val index = translator.convert(indexRaw, indexSort)
        val rtype: ResolvedType? = try {
            n.calculateResolvedType()
        } catch (e: Exception) {
            null
        }
        val stypes = if (rtype != null) {
            translator.getType(rtype)
        } else {
            arraySort?.to ?: translator.getType(ResolvedPrimitiveType.INT)
        }
        ensureObjectSortFor(stypes)
        return termFactory.select(stypes, rtype, array, index)
    }

    override fun visit(n: ArrayCreationExpr, arg: Any?): SExpr {
        if (n.initializer.isPresent) {
            val arraySort = try {
                translator.getType(n.calculateResolvedType()) as? SmtType.Array
            } catch (e: Exception) {
                null
            }
            return translateArrayInitializer(n.initializer.get(), arraySort, arg)
        }

        val name = smtLog.freshName("anon_array_")
        val rType = n.calculateResolvedType()
        val type = translator.getType(rType)
        ensureObjectSortFor(type)
        smtLog.declareConst(name, type)
        val variable: SExpr = termFactory.variable(type, rType, name)
        val zero: SExpr = translator.makeInt(BigInteger.ZERO)
        val indexSort = translator.getType(ResolvedPrimitiveType.INT)

        val boundVariables = ArrayList<SExpr>()
        var accessLevel: SExpr = variable
        var accessSort: SmtType = type
        for (i in n.levels.indices) {
            val level: ArrayCreationLevel = n.levels[i]
            val currentArray = accessSort as? SmtType.Array
            val elementSort = currentArray?.to ?: type
            val levelIndexSort = currentArray?.from ?: indexSort
            val assertion = if (level.dimension.isPresent) {
                val lengthRaw = level.dimension.get().accept(this, arg)
                val length = translator.convert(lengthRaw, levelIndexSort)
                termFactory.equality(translator.arrayLength(accessLevel), length)
            } else {
                termFactory.lessOrEquals(zero, translator.arrayLength(accessLevel), true)
            }
            if (i == 0) {
                smtLog.addAssert(assertion)
            } else {
                smtLog.addAssert(termFactory.forall(boundVariables, assertion))
            }
            if (i < n.levels.size - 1) {
                val indexName = "idx$i"
                val indexVar = termFactory.variable(levelIndexSort, ResolvedPrimitiveType.INT, indexName)
                boundVariables.add(termFactory.binder(levelIndexSort, indexName))
                accessLevel = termFactory.select(elementSort, null, accessLevel, indexVar)
                accessSort = elementSort
            }
        }
        return variable
    }

    override fun visit(n: ArrayInitializerExpr, arg: Any?): SExpr {
        val expected = resolveArraySort(n)
        return translateArrayInitializer(n, expected, arg)
    }

    private fun resolveArraySort(n: ArrayInitializerExpr): SmtType.Array? {
        val parentType: ResolvedType? = try {
            when (val parent = n.parentNode.orElse(null)) {
                is VariableDeclarator -> parent.type.resolve()
                is ArrayCreationExpr -> parent.calculateResolvedType()
                else -> n.calculateResolvedType()
            }
        } catch (e: Exception) {
            null
        }
        return try {
            if (parentType != null && parentType.isArray) {
                translator.getType(parentType) as? SmtType.Array
            } else {
                null
            }
        } catch (e: Exception) {
            null
        }
    }

    private fun translateArrayInitializer(
        n: ArrayInitializerExpr,
        expected: SmtType.Array?,
        arg: Any?
    ): SExpr {
        // Allocate the outer name before visiting nested initializers so the outer
        // array is always `anon_array_1` and nested arrays follow in source order.
        val name = smtLog.freshName("anon_array_")
        val expectedElementSort = expected?.to
        val rawValues = n.values.map { valueNode ->
            if (valueNode is ArrayInitializerExpr) {
                translateArrayInitializer(valueNode, expectedElementSort as? SmtType.Array, arg)
            } else {
                valueNode.accept(this, arg)
            }
        }
        val arraySort = expected ?: run {
            val indexSort = translator.getType(ResolvedPrimitiveType.INT)
            val elementSort = rawValues.firstOrNull()?.smtType ?: indexSort
            SmtType.Array(indexSort, elementSort)
        }
        val values = rawValues.map { translator.convert(it, arraySort.to) }
        ensureObjectSortFor(arraySort)
        smtLog.declareConst(name, arraySort)
        val variable: SExpr = termFactory.variable(arraySort, null, name)
        val length: SExpr = translator.arrayLength(variable)
        smtLog.addAssert(termFactory.equality(length, translator.makeInt(n.values.size.toLong())))
        for (i in values.indices) {
            val index = translator.makeInt(i.toLong())
            val access = termFactory.select(arraySort.to, null, variable, index)
            smtLog.addAssert(termFactory.equality(access, values[i]))
        }
        return variable
    }

    override fun visit(n: AssignExpr, arg: Any?): SExpr = unsupported(n)

    override fun visit(n: BinaryExpr, arg: Any?): SExpr {
        val left = n.left.accept(this, arg)
        val right = n.right.accept(this, arg)
        return translator.binary(n.operator, left, right)
    }

    override fun visit(n: ThisExpr?, arg: Any?): SExpr = termFactory.makeThis()

    override fun visit(n: SuperExpr?, arg: Any?): SExpr = termFactory.makeSuper()

    override fun visit(n: NameExpr, arg: Any?): SExpr {
        val name = n.nameAsString
        // Bound variables (quantifiers, \let) shadow fields and locals of the
        // enclosing compilation unit, even when the symbol solver still resolves
        // the name to the outer declaration.
        boundedVars.lookup(name)?.let { binder ->
            return termFactory.variable(binder.sort, binder.javaType, name)
        }
        externalVariables[name]?.let { (sort, javaType) ->
            return termFactory.variable(sort, javaType, name)
        }
        val resolved = try {
            n.resolve() as? ResolvedValueDeclaration
        } catch (e: Exception) {
            null
        }
        if (resolved == null) {
            val activeIntSort = translator.getType(ResolvedPrimitiveType.INT)
            smtLog.declareConst(name, activeIntSort)
            return termFactory.variable(activeIntSort, ResolvedPrimitiveType.INT, name)
        }
        val rType = resolved.type
        val type: SmtType = translator.getType(rType)
        ensureObjectSortFor(type)
        smtLog.declareConst(name, type)
        return termFactory.variable(type, rType, name)
    }

    override fun visit(n: NullLiteralExpr?, arg: Any?): SExpr = termFactory.makeNull()

    override fun visit(n: BooleanLiteralExpr, arg: Any?): SExpr = translator.makeBoolean(n.value)

    override fun visit(n: CastExpr, arg: Any?): SExpr {
        val value: SExpr = n.expression.accept(this, arg)
        val resolved: ResolvedType = try {
            n.type.resolve()
        } catch (e: Exception) {
            throw UnsupportedFeatureException("Unsupported cast to '${n.type}': $n", n.range.orElse(null), e)
        }
        if (resolved.isPrimitive) {
            return translator.cast(value, resolved.asPrimitive())
        }
        throw UnsupportedFeatureException("Unsupported non-primitive cast to '${n.type}': $n", n.range.orElse(null))
    }

    override fun visit(n: CharLiteralExpr, arg: Any?): SExpr = translator.makeChar(n)

    override fun visit(n: ClassExpr, arg: Any?): SExpr = unsupported(n)

    override fun visit(n: EnclosedExpr, arg: Any?): SExpr = n.inner.accept(this, arg)

    override fun visit(n: ConditionalExpr, arg: Any?): SExpr {
        val condition = n.condition.accept(this, arg)
        val then = n.thenExpr.accept(this, arg)
        val otherwise = n.elseExpr.accept(this, arg)
        return translator.conditional(condition, then, otherwise)
    }

    /**
     * A `float`/`double` literal, built from the exact Java value: the `f`/`F`
     * suffix spells a binary32 literal, everything else binary64 (JLS 3.10.2).
     */
    override fun visit(n: DoubleLiteralExpr, arg: Any?): SExpr {
        val text = n.value.replace("_", "")
        val suffix = text.lastOrNull()
        val isFloat = suffix == 'f' || suffix == 'F' || resolvedAsFloat(n)
        val body = if (suffix == 'f' || suffix == 'F' || suffix == 'd' || suffix == 'D') {
            text.dropLast(1)
        } else {
            text
        }
        return if (isFloat) {
            termFactory.fpFloatLiteral(body.toFloat())
        } else {
            termFactory.fpDoubleLiteral(body.toDouble())
        }
    }

    private fun resolvedAsFloat(n: DoubleLiteralExpr): Boolean =
        try {
            val type = n.calculateResolvedType()
            type.isPrimitive && type.asPrimitive() == ResolvedPrimitiveType.FLOAT
        } catch (e: Exception) {
            false
        }

    override fun visit(n: FieldAccessExpr, arg: Any?): SExpr {
        val obj: SExpr = n.scope.accept(this, arg)
        val scopeType: ResolvedType? = try {
            n.scope.calculateResolvedType()
        } catch (e: Exception) {
            null
        }
        if (n.nameAsString.equals("length") &&
            (scopeType?.isArray == true || obj.smtType is SmtType.Array)
        ) {
            return translator.arrayLength(obj)
        }
        val javaType: ResolvedType = try {
            n.calculateResolvedType()
        } catch (e: Exception) {
            throw UnsupportedFeatureException(
                "Cannot resolve field access '$n'",
                n.range.orElse(null),
                e
            )
        }
        val stype: SmtType = translator.getType(javaType)
        val scopeTypeSort = scopeType?.let { translator.getType(it) } ?: obj.smtType ?: stype
        ensureObjectSortFor(stype)
        ensureObjectSortFor(scopeTypeSort)
        smtLog.declareFun(n.nameAsString, listOf(scopeTypeSort), stype)
        return termFactory.fieldAccess(javaType, stype, n.nameAsString, obj)
    }

    override fun visit(n: InstanceOfExpr, arg: Any?): SExpr {
        if (n.expression is NullLiteralExpr) {
            // `null instanceof T` is always false in Java.
            return termFactory.makeFalse()
        }
        if (n.pattern.isPresent) {
            throw UnsupportedFeatureException(
                "Pattern matching instanceof is not supported by the SMT translator: $n",
                n.range.orElse(null)
            )
        }
        val targetType = try {
            n.type.resolve()
        } catch (e: Exception) {
            throw UnsupportedFeatureException("Unresolved instanceof target type: $n", n.range.orElse(null), e)
        }
        val leftType = try {
            n.expression.calculateResolvedType()
        } catch (e: Exception) {
            throw UnsupportedFeatureException("Unresolved instanceof operand type: $n", n.range.orElse(null), e)
        }
        if (leftType.isReferenceType && targetType.isReferenceType) {
            val related = try {
                val left = leftType.asReferenceType()
                val target = targetType.asReferenceType()
                target.isAssignableBy(left) || left.isAssignableBy(target)
            } catch (e: Exception) {
                throw UnsupportedFeatureException(
                    "Cannot decide instance-of compatibility for: $n",
                    n.range.orElse(null),
                    e
                )
            }
            if (!related) return termFactory.makeFalse()
        }
        throw UnsupportedFeatureException(
            "Runtime instanceof checks are not modeled by the SMT translator: $n",
            n.range.orElse(null)
        )
    }

    override fun visit(n: IntegerLiteralExpr, arg: Any?): SExpr = translator.makeInt(n)

    override fun visit(n: LongLiteralExpr, arg: Any?): SExpr = translator.makeLong(n)

    override fun visit(n: MethodCallExpr, arg: Any?): SExpr {
        datatypeHandler(n)?.let {
            return it
        }
        throw UnsupportedFeatureException(
            "Unsupported method call '$n': method bodies require a backend-specific encoding",
            n.range.orElse(null)
        )
    }

    override fun visit(n: ObjectCreationExpr?, arg: Any?): SExpr {
        val name = smtLog.freshName("anon")
        ensureObjectSort()
        smtLog.declareConst(name, SmtType.JAVA_OBJECT)
        val `var`: SExpr = termFactory.variable(SmtType.JAVA_OBJECT, null, name)
        smtLog.addAssert(termFactory.nonNull(`var`))
        return `var`
    }

    override fun visit(n: StringLiteralExpr, arg: Any?): SExpr = makeString(n.asString())

    override fun visit(n: UnaryExpr, arg: Any?): SExpr = translator.unary(n.operator, n.expression.accept(this, arg))

    override fun visit(n: LambdaExpr, arg: Any?): SExpr = unsupported(n)

    override fun visit(n: TypeExpr, arg: Any?): SExpr = unsupported(n)

    override fun visit(n: SwitchExpr, arg: Any?): SExpr = unsupported(n)

    override fun visit(n: MethodReferenceExpr, arg: Any?): SExpr = unsupported(n)

    override fun visit(n: TextBlockLiteralExpr, arg: Any?): SExpr = makeString(n.asString())

    /**
     * Encodes [value] as an SMT-LIB 2 string literal: quotes are doubled, and
     * backslashes/control characters use the standard `\u{...}` escapes.
     */
    private fun makeString(value: String): SExpr {
        val sb = StringBuilder(value.length + 2)
        sb.append('"')
        for (ch in value) {
            when {
                ch == '"' -> sb.append("\"\"")

                ch == '\\' -> sb.append("\\u{5c}")

                ch.code < 0x20 || ch.code == 0x7f ->
                    sb.append("\\u{").append(Integer.toHexString(ch.code)).append('}')

                else -> sb.append(ch)
            }
        }
        sb.append('"')
        return SAtom(SmtType.STRING, null, sb.toString())
    }

    override fun visit(n: RecordPatternExpr, arg: Any?): SExpr = unsupported(n)

    override fun visit(n: TypePatternExpr, arg: Any?): SExpr = unsupported(n)

    override fun visit(n: MatchAllPatternExpr, arg: Any?): SExpr = unsupported(n)

    override fun visit(n: JmlSetComprehensionExpr, arg: Any?): SExpr = unsupported(n)

    override fun visit(n: VariableDeclarationExpr, arg: Any?): SExpr = unsupported(n)

    override fun visit(n: KeyEscapeExpression, arg: Any?): SExpr = unsupported(n)

    override fun visit(n: KeyExpressionSV, arg: Any?): SExpr = unsupported(n)

    override fun visit(n: KeyPassiveExpression, arg: Any?): SExpr = unsupported(n)

    override fun visit(n: JmlQuantifiedExpr, arg: Any?): SExpr? {
        if (JmlQuantifierDesugarer.isElementQuantifier(n)) {
            // kinds 2 (range) and 3 (array) desugar to the classic index form and
            // are re-encoded through the classic path; kind 4 (Iterable) has no
            // formal model yet.
            val classic = JmlQuantifierDesugarer.desugar(n).orElseThrow {
                UnsupportedOperationException(
                    "Element quantifiers over Iterable domains (kind 4) are not supported by the SMT backend yet: $n"
                )
            }
            // Keep the desugared form attached to the tree so calculateResolvedType()
            // on its sub-expressions (array access, field access) still resolves.
            n.getParentNode().ifPresent(classic::setParentNode)
            return classic.accept(this, arg)
        }
        return withBoundVariables(n.variables) {
            val binders = n.variables.map {
                termFactory.binder(sortOf(it.type), it.nameAsString)
            }
            when (n.binder as JmlDefaultBinder) {
                JmlDefaultBinder.FORALL -> {
                    val e: Expression =
                        if (n.expressions.size == 2
                        ) {
                            BinaryExpr(
                                n.expressions[0].clone(),
                                n.expressions[1].clone(),
                                BinaryExpr.Operator.IMPLICATION
                            )
                        } else {
                            n.expressions[0].clone()
                        }
                    val formula = try {
                        // Attach the synthetic tree only for the duration of translation so
                        // resolution can still reach the enclosing CU; the original operands
                        // must keep their parent link to the quantifier node.
                        e.setParentNode(n)
                        e.accept(this, arg)
                    } finally {
                        e.setParentNode(null)
                    }
                    return@withBoundVariables termFactory.forall(binders, formula)
                }

                JmlDefaultBinder.EXISTS -> {
                    val e1: Expression =
                        if (n.expressions.size == 2
                        ) {
                            BinaryExpr(
                                n.expressions[0].clone(),
                                n.expressions[1].clone(),
                                BinaryExpr.Operator.AND
                            )
                        } else {
                            n.expressions[0].clone()
                        }
                    val formula = try {
                        e1.setParentNode(n)
                        e1.accept(this, arg)
                    } finally {
                        e1.setParentNode(null)
                    }
                    return@withBoundVariables termFactory.exists(binders, formula)
                }

                else -> throw UnsupportedFeatureException(
                    "Unsupported JML quantifier '${(n.binder as JmlDefaultBinder).symbol}': $n",
                    n.range.orElse(null)
                )
            }
        }
    }

    override fun visit(n: JmlMatchExpr, arg: Any?): SExpr =
        matchHandler(n)
            ?: throw UnsupportedOperationException(
                "JML \\match needs a backend-specific datatype encoding",
            )

    override fun visit(n: JmlLabelExpr, arg: Any?): SExpr = n.expression.accept(this, arg)

    override fun visit(n: JmlLetExpr, arg: Any?): SExpr = withBoundVariables(n.variables) {
            val vars = mutableListOf<SExpr>()
            for (variable in n.variables.variables) {
                val initializer = variable.initializer.orElseThrow {
                    UnsupportedFeatureException("Unsupported \\let variable without initializer: $variable")
                }
                vars.add(
                    termFactory.list(
                        null, SmtType.BOOL, variable.nameAsString,
                        initializer.accept(this, arg)
                    )
                )
            }
            val body: SExpr = n.body.accept(this, arg)
            termFactory.let(vars, body)
        }

    override fun visit(n: JmlMultiCompareExpr, arg: Any?): SExpr {
        val unrolled = JMLUtils.unroll(n)
        val parent = n.parentNode.orElse(null)
        // The unrolled tree is detached; attach it temporarily so symbol resolution can still find the CU.
        if (parent != null) unrolled.setParentNode(parent)
        try {
            return unrolled.accept(this, arg)
        } finally {
            unrolled.setParentNode(null)
        }
    }

    override fun visit(n: JmlBinaryInfixExpr, arg: Any?): SExpr {
        val left: SExpr = n.left.accept(this, arg)
        val right: SExpr = n.right.accept(this, arg)
        return termFactory.list(null, SmtType.BOOL, n.operator.identifier, left, right)
    }

    override fun visit(n: JmlTypeExpr, arg: Any?): SExpr = unsupported(n)

    override fun visit(n: JmlLemmaDeclaration, arg: Any?): SExpr? {
        // Lemmas are spec-only declarations for the KeY prover; a formula tree
        // never contains one. Returning null (like GenericVisitorAdapter's
        // default) documents that lemmas produce no SMT term.
        return null
    }

    private fun unsupported(n: com.github.javaparser.ast.expr.Expression): Nothing =
        throw UnsupportedFeatureException(
            "Unsupported expression in SMT translation: $n",
            n.range.orElse(null)
        )

    companion object {
        private val termFactory: SmtTermFactory = SmtTermFactory
    }
}

internal class VariableStack {
    data class Binder(val name: String, val sort: SmtType, val javaType: ResolvedType?)

    private val seq = ArrayList<Binder>(16)

    fun <T> bind(
        translator: ArithmeticTranslator,
        variables: NodeList<VariableDeclarator>,
        sorts: List<SmtType>,
        block: () -> T
    ): T {
        require(sorts.size == variables.size) {
            "Expected ${variables.size} binder sorts but got ${sorts.size}"
        }
        val curPosition = seq.size
        for ((index, variable) in variables.withIndex()) {
            val javaType = try {
                variable.type.resolve()
            } catch (e: Exception) {
                null
            }
            seq.add(Binder(variable.nameAsString, sorts[index], javaType))
        }
        return try {
            block()
        } finally {
            truncate(curPosition)
        }
    }

    private fun truncate(curPosition: Int) {
        while (seq.size > curPosition) {
            seq.removeAt(seq.size - 1)
        }
    }

    fun lookup(nameAsString: String): Binder? = seq.lastOrNull { it.name == nameAsString }

    fun contains(nameAsString: String): Boolean = lookup(nameAsString) != null
}
