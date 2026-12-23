/* This file is part of jmltoolkit project - https://github.com/jmltoolkit
 * jmltk is licensed under the Lesser GNU General Public License Version 2 and Apache License
 * SPDX-License-Identifier: LGPL-3.0-or-later Apache-2.0
 */
package io.github.jmltoolkit.vcg

import com.github.javaparser.Range
import com.github.javaparser.ast.expr.ArrayAccessExpr
import com.github.javaparser.ast.expr.ArrayCreationExpr
import com.github.javaparser.ast.expr.BinaryExpr
import com.github.javaparser.ast.expr.BooleanLiteralExpr
import com.github.javaparser.ast.expr.CastExpr
import com.github.javaparser.ast.expr.CharLiteralExpr
import com.github.javaparser.ast.expr.ClassExpr
import com.github.javaparser.ast.expr.ConditionalExpr
import com.github.javaparser.ast.expr.DoubleLiteralExpr
import com.github.javaparser.ast.expr.EnclosedExpr
import com.github.javaparser.ast.expr.Expression
import com.github.javaparser.ast.expr.FieldAccessExpr
import com.github.javaparser.ast.expr.InstanceOfExpr
import com.github.javaparser.ast.expr.IntegerLiteralExpr
import com.github.javaparser.ast.expr.LongLiteralExpr
import com.github.javaparser.ast.expr.MethodCallExpr
import com.github.javaparser.ast.expr.NameExpr
import com.github.javaparser.ast.expr.NullLiteralExpr
import com.github.javaparser.ast.expr.PatternExpr
import com.github.javaparser.ast.expr.RecordPatternExpr
import com.github.javaparser.ast.expr.StringLiteralExpr
import com.github.javaparser.ast.expr.SwitchExpr
import com.github.javaparser.ast.expr.TextBlockLiteralExpr
import com.github.javaparser.ast.expr.ThisExpr
import com.github.javaparser.ast.expr.TypePatternExpr
import com.github.javaparser.ast.expr.UnaryExpr
import com.github.javaparser.ast.jml.expr.JmlBinaryInfixExpr
import com.github.javaparser.ast.jml.expr.JmlLabelExpr
import com.github.javaparser.ast.jml.expr.JmlMatchExpr
import com.github.javaparser.ast.jml.expr.JmlMultiCompareExpr
import com.github.javaparser.ast.jml.expr.JmlQuantifiedExpr
import com.github.javaparser.ast.jml.expr.JmlQuantifiedExpr.JmlDefaultBinder
import com.github.javaparser.ast.stmt.BlockStmt
import com.github.javaparser.ast.stmt.ExpressionStmt
import com.github.javaparser.ast.stmt.SwitchEntry
import com.github.javaparser.ast.stmt.ThrowStmt
import com.github.javaparser.ast.stmt.YieldStmt
import com.github.javaparser.ast.type.Type
import com.github.javaparser.ast.visitor.GenericVisitorAdapter
import com.github.javaparser.resolution.declarations.ResolvedFieldDeclaration
import com.github.javaparser.resolution.types.ResolvedArrayType
import com.github.javaparser.resolution.types.ResolvedPrimitiveType
import com.github.javaparser.resolution.types.ResolvedReferenceType
import com.github.javaparser.resolution.types.ResolvedType
import io.github.jmltoolkit.utils.JMLUtils
import io.github.jmltoolkit.smt.ArithmeticTranslator
import io.github.jmltoolkit.smt.IntArithmeticTranslator
import io.github.jmltoolkit.smt.SmtQuery
import io.github.jmltoolkit.smt.SmtTermFactory
import io.github.jmltoolkit.smt.SmtTermFactory.equality
import io.github.jmltoolkit.smt.model.SAtom
import java.util.HashSet
import java.util.concurrent.atomic.AtomicInteger
import com.github.javaparser.ast.jml.type.JmlLogicType
import com.github.javaparser.ast.stmt.ReturnStmt
import com.github.javaparser.ast.body.MethodDeclaration
import io.github.jmltoolkit.smt.model.SExpr
import io.github.jmltoolkit.smt.model.SList
import io.github.jmltoolkit.smt.model.SmtType

/** Single allocator for string-literal reference constants. The value is decoded
 *  with [com.github.javaparser.ast.expr.StringLiteralExpr.asString] (escapes and
 *  text blocks), the emitted symbol is always a declared SMT-safe `strlit_N`
 *  constant (never the raw string content such as `true`/`null`), and equal
 *  literals share the same constant across body and contract translation paths. */
internal class StringLiteralAllocator(
    private val smtLog: SmtQuery,
    private val translator: ArithmeticTranslator,
    private val onDeclare: (SExpr, String) -> Unit = { _, _ -> },
) {
    private val factory = SmtTermFactory
    private val names = HashMap<String, String>()

    fun term(value: String): SExpr {
        val existing = names[value]
        if (existing != null) return factory.variable(SmtType.JAVA_OBJECT, null, existing)
        val name = "strlit_${names.size}"
        names[value] = name
        smtLog.addCommand(factory.command("declare-const", factory.symbol(name), factory.symbol("U")))
        val v = factory.variable(SmtType.JAVA_OBJECT, null, name)
        onDeclare(v, value)
        return v
    }
}

/**
 * Translates (JML) expressions to SMT against a given symbol table (SSA versions).
 * Unlike [io.github.jmltoolkit.smt.JmlExpr2Smt], no symbol resolution is needed:
 * the mapping from names to current versions is supplied by the engine.
 *
 * Special names recognized: `\result`, and `old(...)` / `\old(...)` calls.
 */
class ExprTranslator(
    private val smtLog: SmtQuery,
    val translator: ArithmeticTranslator,
    /** current version of each location */
    val env: Map<String, SExpr>,
    /** pre-state versions (entry of the method) used by `\old` */
    val oldEnv: Map<String, SExpr> = env,
    /** resolves and executes a method call; returns the result constant */
    val callHandler: (MethodCallExpr) -> SExpr,
    /** declares an unknown location (field not tracked yet) */
    val unknownHandler: (NameExpr) -> SExpr,
    /** resolves a field access `o.f` for an arbitrary receiver, given the *current*
     *  environment map (the translator's own [env], so a `\old(...)` sub-translator
     *  resolves against the pre-state map), the receiver value, the field name, and
     *  the receiver's source text; returns null to fall back to the flat
     *  {@code this.field} constant handling. */
    val fieldAccessHandler: (env: Map<String, SExpr>, receiver: SExpr, field: String, scopeText: String) -> SExpr? =
        { _, _, _, _ -> null },
    /** resolves a read of a `this`-receiver field against an *explicit* environment
     *  map, so that `\old(...)` (which translates against the pre-state map) resolves
     *  correctly; returns null to fall back to the flat {@code this.field} constant
     *  handling. */
    val thisFieldRead: (env: Map<String, SExpr>, thisVal: SExpr, field: String) -> SExpr? = { _, _, _ -> null },
    /** maps an array value to its reference identity (a `U` constant); `null` when
     *  the operand is not an array. Used by `==`/`!=` on arrays, which compare
     *  identities (Java semantics) rather than extensional contents. */
    val arrayRefHandler: (SExpr) -> SExpr? = { null },
    /** Decides whether an array-typed source expression may denote `null` (P4.2):
     *  arrays are ordinary references — nullable by default, never-null only for
     *  `new T[...]` results and `non_null`-declared locations. When it answers
     *  false, `arr == null` / `arr != null` fold to constant false/true. */
    val arrayMayBeNull: (Expression) -> Boolean = { true },
    /** Maps an array term to the per-sort `$null_array_<sort>` constant (declared
     *  lazily in the query); `null` falls back to the legacy never-null folding. */
    val arrayNullTerm: (SExpr) -> SExpr? = { null },
    /** Length term of an array value: `bv$length`/`int$length` for int arrays, the
     *  per-sort `_<tag>` variant for other element sorts (whose signature differs
     *  and cannot reuse the int-array function). */
    val arrayLengthHandler: (SExpr) -> SExpr = { arr -> translator.arrayLength(arr) },
    /** expands a `\invariant_for(..)` / `\static_invariant_for(..)` expression:
     *  given the translated receiver term (null for type-level arguments such as a
     *  `ClassExpr`), the receiver's source expression, and the static flag, returns
     *  the folded class-invariant term; `null` falls back to ordinary method-call
     *  handling. */
    val invariantForHandler: (receiver: SExpr?, receiverExpr: Expression, isStatic: Boolean) -> SExpr? = { _, _, _ -> null },
    /** Counter for fresh `anon_array_` constants. Names only need to be unique
     *  within one generated query, so a *per-verification* counter (starting at 0)
     *  makes queries reproducible; the VCG passes one instance counter to all of a
     *  verification's translators (the main one and its `\old`/quantifier inner
     *  ones) so anonymous array constants never collide within the query text. */
    val anonArrayCounter: AtomicInteger = anonCnt,
    /** Shared, per-query state for the JML `\sum` model: the recursive `jmlSum`
     *  function and its recurrence axiom are declared exactly once per query
     *  (keyed by the array sort of the first use). All translators of one
     *  verification share a single instance so a later clause reuses the
     *  declaration instead of redeclaring `jmlSum`. */
    val sumState: JmlSumState = JmlSumState(),
    /** Recognises JML datatype terms (constructors, selectors, functions) before
     *  ordinary Java call resolution. The callback receives the call and a
     *  translator for its arguments. */
    val datatypeHandler: ((MethodCallExpr, (Expression) -> SExpr) -> SExpr?)? = null,
    /** Recognises a JML `\match`; the callback receives the expression and a
     *  translator that installs the arm's binder map. */
    val matchHandler: ((JmlMatchExpr, (Expression, Map<String, SExpr>) -> SExpr) -> SExpr?)? = null,
    /** Recognises a Java string concatenation `String + …` and returns the
     *  abstract-string model term; `null` leaves the ordinary binary translation
     *  in charge. The callback receives a translator for the operands (so nested
     *  concatenations lower recursively) and rejects unsupported operand types
     *  loudly. */
    val stringPlusHandler: ((BinaryExpr, (Expression) -> SExpr) -> SExpr?)? = null,
    /** Transient environment-overlay keys currently installed by [withEnvBindings].
     *  Shared by all translators of one verification; the engine strips these names
     *  from callee views so a callee field cannot capture a caller pattern binding. */
    val overlayKeys: MutableSet<String> = HashSet(),
    /** Qualifies (and declares the sort of) a reference type the symbol solver cannot
     *  resolve, e.g. the detached `(A) o` a pattern binding synthesizes; returns the
     *  qualified name, or `null` to keep the whitelist fallback. */
    val typeQualifier: ((String) -> String?)? = null,
    /** Quantifier variables bound by enclosing `\forall`/`\exists` binders. They
     *  are overlaid on the pre-state map of a nested `\old(...)`, so `\old(a[q])`
     *  under `(\forall int q; ...)` still reads the binder `q`. */
    val localBinders: Map<String, SExpr> = emptyMap(),
    /** Per-query state of the `\seq` model ([JmlSeqState]): the sequence theory is
     *  declared once, before the first sequence term. */
    val seqState: JmlSeqState = JmlSeqState(),
    /** Finds the JML `model` method a specification call denotes (its body is a
     *  single `return e;`), or `null` for an ordinary call. */
    val modelMethodLookup: ((MethodCallExpr) -> MethodDeclaration?)? = null,
    /** Model methods being expanded on the current path (recursion guard), shared
     *  by every derived translator. */
    val expandingModels: MutableSet<MethodDeclaration> = HashSet(),
    /** When true, an array equality `a == b` assumed from a callee's postcondition
     *  also equates the array values (same object at the same post-state), so reads
     *  through the result observe the aliased array's length and elements. */
    val arrayEqualityImpliesContent: Boolean = false,
    /** Allocates/declares string-literal constants; shared by all translators of a
     *  query so contract and body paths observe the same declared symbol. */
    val stringLiteralHandler: ((String) -> SExpr)? = null,
    /** Guard-aware selector evaluation for switch expressions (body path evaluates
     *  the selector under the statement guard/mode). */
    val switchSelectorEvaluator: ((Expression) -> SExpr)? = null,
    /** Guard-aware arm evaluation for switch expressions: receives the arm
     *  expression, pattern bindings and the arm's match condition; arms are only
     *  evaluated under their match guard. */
    val switchArmEvaluator: ((Expression, Map<String, SExpr>, SExpr) -> SExpr)? = null,
    /** Pure translation path for method calls in specification expressions: no
     *  engine-state havoc or top-level obligations may be emitted there. */
    val pureCallHandler: ((MethodCallExpr, (Expression) -> SExpr) -> SExpr?)? = null,
    /** Translates a read of a static field through a type qualifier (`C.f`); the
     *  scope is a type, not an object value, so it must not become a receiver. */
    val staticFieldHandler: ((FieldAccessExpr, ResolvedFieldDeclaration) -> SExpr?)? = null,
) : GenericVisitorAdapter<SExpr, Any?>() {
    private val term = SmtTermFactory

    /** A translator over [newEnv]/[newOldEnv] that shares every handler and the
     *  per-query state of this one (the quantifier body and `\old` translators). */
    private fun derive(
        newEnv: Map<String, SExpr>,
        newOldEnv: Map<String, SExpr>,
        newBinders: Map<String, SExpr>,
    ): ExprTranslator =
        ExprTranslator(
            smtLog, translator, newEnv, newOldEnv, callHandler, unknownHandler,
            fieldAccessHandler = fieldAccessHandler, thisFieldRead = thisFieldRead,
            arrayRefHandler = arrayRefHandler, arrayMayBeNull = arrayMayBeNull,
            arrayNullTerm = arrayNullTerm, arrayLengthHandler = arrayLengthHandler,
            invariantForHandler = invariantForHandler, anonArrayCounter = anonArrayCounter,
            sumState = sumState, datatypeHandler = datatypeHandler, matchHandler = matchHandler,
            stringPlusHandler = stringPlusHandler, overlayKeys = overlayKeys,
            typeQualifier = typeQualifier, localBinders = newBinders, seqState = seqState,
            modelMethodLookup = modelMethodLookup, expandingModels = expandingModels,
            arrayEqualityImpliesContent = arrayEqualityImpliesContent,
            stringLiteralHandler = stringLiteralHandler,
            switchSelectorEvaluator = switchSelectorEvaluator,
            switchArmEvaluator = switchArmEvaluator,
            pureCallHandler = pureCallHandler,
            staticFieldHandler = staticFieldHandler,
        )

    /** Pattern binders installed for the current arm/function body. */
    private val bindings = HashMap<String, SExpr>()

    /** Resolved pattern declaration types, keyed by source spelling. Detached cast
     *  nodes created by [PatternSupport] (record component accessors) cannot resolve
     *  their type from the AST; this map supplies it. */
    private val castJavaTypes = HashMap<String, ResolvedType>()

    private fun hintPatternTypes(pattern: PatternExpr) {
        when (pattern) {
            is RecordPatternExpr -> {
                hintType(pattern.type)
                for (child in pattern.patternList) if (child is PatternExpr) hintPatternTypes(child)
            }

            is TypePatternExpr -> hintType(pattern.type)

            else -> {}
        }
    }

    private fun hintType(type: Type) {
        try {
            castJavaTypes.putIfAbsent(type.toString(), type.resolve())
        } catch (e: Exception) {
            // unresolved declaration: leave the cast untyped
        }
    }

    private fun <T> withBindings(map: Map<String, SExpr>, body: () -> T): T {
        val saved = HashMap(bindings)
        bindings.putAll(map)
        try {
            return body()
        } finally {
            bindings.clear()
            bindings.putAll(saved)
        }
    }

    /**
     * Makes the current pattern bindings visible to the engine's method-call
     * handler for the duration of [body]. The handler translates the receiver and
     * arguments through the (mutable) environment, not through [bindings], so
     * without this bridge `s.length()` on a pattern-bound `s` would atomize `s` as
     * an unknown `Int` constant and produce an ill-sorted/undecided query. The
     * original entries are restored afterwards; calls made inside an arm are the
     * only users of this overlay. A read-only environment (e.g. clause maps) is
     * left untouched.
     */
    private fun <T> withEnvBindings(body: () -> T): T {
        if (bindings.isEmpty()) return body()
        val mutable = env as? MutableMap<String, SExpr> ?: return body()
        val saved = LinkedHashMap<String, SExpr?>()
        val savedOverlay = HashSet(overlayKeys)
        for ((name, value) in bindings) {
            saved[name] = mutable[name]
            mutable[name] = value
        }
        overlayKeys.addAll(bindings.keys)
        return try {
            body()
        } finally {
            for ((name, old) in saved) {
                if (old == null) mutable.remove(name) else mutable[name] = old
            }
            overlayKeys.clear()
            overlayKeys.addAll(savedOverlay)
        }
    }

    fun tr(e: Expression): SExpr = e.accept(this, null)!!

    override fun visit(n: BinaryExpr, arg: Any?): SExpr {
        val pattern = PatternSupport.patternOf(n.left)
        if (pattern != null && (n.operator == BinaryExpr.Operator.AND || n.operator == BinaryExpr.Operator.OR)) {
            val instanceOf = n.left as InstanceOfExpr
            hintPatternTypes(pattern)
            val selName = "\$patSc${anonArrayCounter.getAndIncrement()}"
            val scopeValue = instanceOf.expression.accept(this, arg)!!
            val selExpr = NameExpr(selName)
            return withBindings(mapOf(selName to scopeValue)) {
                val left = PatternSupport.condition(pattern, selExpr).accept(this, arg)!!
                val values = LinkedHashMap<String, SExpr>()
                for (binding in PatternSupport.bindings(pattern, selExpr)) {
                    values[binding.name] = binding.value.accept(this, arg)!!
                }
                val right = withBindings(values) {
                    withEnvBindings { n.right.accept(this, arg)!! }
                }
                if (n.operator == BinaryExpr.Operator.AND) term.and(left, right) else term.or(left, right)
            }
        }
        // `String + …` is a Java string concatenation, not integer addition: the
        // numeric translator would emit an ill-sorted `(bvadd U U)` / `(+ U U)`.
        // Lower it through the abstract-string model instead (behind
        // `--check-string-index`; unsupported operand types are rejected loudly).
        stringPlusHandler?.invoke(n) { e -> e.accept(this, arg)!! }?.let { return it }
        // UNBOUNDED mode models int/long as mathematical integers, which have no
        // bit width: shifts and bitwise operators cannot be encoded. This is the
        // *expression* path (contract clauses, JML assert/assume statements); the
        // runtime path (`atom`) carries the same guard — both reject loudly with a
        // structured diagnostic instead of a bare sort mismatch.
        if (translator is IntArithmeticTranslator) {
            rejectBitWidthOp(n.operator, n.range.orElse(null))
        }
        val left = n.left.accept(this, arg)!!
        val right = n.right.accept(this, arg)!!
        if (isSeq(left) || isSeq(right)) return seqBinary(n, left, right)
        if (n.operator == BinaryExpr.Operator.EQUALS || n.operator == BinaryExpr.Operator.NOT_EQUALS) {
            val arrSide =
                if (left.smtType is SmtType.Array) {
                    left
                } else if (right.smtType is SmtType.Array) {
                    right
                } else {
                    null
                }
            val nullSide =
                if (isNull(left)) {
                    left
                } else if (isNull(right)) {
                    right
                } else {
                    null
                }
            if (arrSide != null && nullSide != null) {
                // P4.2: arrays are ordinary references — `arr == null` compares
                // against the per-sort null-array value (arrays are nullable by
                // default; only `non_null`-declared locations and `new T[...]`
                // results keep the constant false/true folding).
                val arrAst = if (arrSide === left) n.left else n.right
                val nullArr = arrayNullTerm(arrSide)
                if (nullArr != null && arrayMayBeNull(arrAst)) {
                    return translator.binary(n.operator, arrSide, nullArr)
                }
                return if (n.operator == BinaryExpr.Operator.EQUALS) term.makeFalse() else term.makeTrue()
            }
            // `==`/`!=` on arrays is reference equality: compare identities.
            if (left.smtType is SmtType.Array && right.smtType is SmtType.Array) {
                val lr = arrayRefHandler(left)
                val rr = arrayRefHandler(right)
                if (lr != null && rr != null) {
                    val refEq = translator.binary(n.operator, lr, rr)
                    if (arrayEqualityImpliesContent && n.operator == BinaryExpr.Operator.EQUALS &&
                        left.smtType.toString() == right.smtType.toString()
                    ) {
                        return term.and(refEq, term.equality(left, right))
                    }
                    return refEq
                }
            }
        }
        return translator.binary(n.operator, left, right)
    }

    private fun isNull(x: SExpr): Boolean = (x as? SAtom)?.value == "null"

    /** Structured P3.2 rejection for bit-width operators in UNBOUNDED mode. */
    private fun rejectBitWidthOp(op: BinaryExpr.Operator, range: com.github.javaparser.Range?) {
        val kind = when (op) {
            BinaryExpr.Operator.LEFT_SHIFT,
            BinaryExpr.Operator.SIGNED_RIGHT_SHIFT,
            BinaryExpr.Operator.UNSIGNED_RIGHT_SHIFT,
            -> "bit-shift operators"

            BinaryExpr.Operator.BINARY_AND,
            BinaryExpr.Operator.BINARY_OR,
            BinaryExpr.Operator.XOR,
            -> "bitwise operators"

            else -> null
        }
        if (kind != null) {
            throw UnsupportedFeatureException(
                "unsupported: $kind in UNBOUNDED mode (mathematical integers have no bit width); " +
                    "use BOUNDED (bit-vector) mode",
                range
            )
        }
    }

    override fun visit(n: EnclosedExpr, arg: Any?): SExpr = n.inner.accept(this, arg)!!

    override fun visit(n: CastExpr, arg: Any?): SExpr {
        val inner = n.expression.accept(this, arg)!!
        val t = n.type
        if (t is JmlLogicType || t.asString().startsWith("\\")) return logicCast(t, inner, n)
        if (t is com.github.javaparser.ast.type.ArrayType) {
            throw UnsupportedFeatureException(
                "unsupported: array cast `$n` is not modeled in specification expressions",
                n.range.orElse(null)
            )
        }
        return if (t.isPrimitiveType || t is com.github.javaparser.ast.type.PrimitiveType) {
            val jType = try {
                t.resolve() as? ResolvedPrimitiveType
            } catch (e: Exception) {
                null
            }
            // Primitive casts are real conversions: narrowing keeps the low bits
            // (`(byte) 300 == 44`), and a cast that involves `float`/`double` on
            // either side uses the IEEE conversions — `(int) 1e30` saturates to
            // `Integer.MAX_VALUE`, `(double) 1` is exact, `(float) d` rounds
            // binary64 to binary32.
            if (jType != null) translator.cast(inner, jType) else inner
        } else {
            // reference cast: `(cast value sort_C)`; the resolved type is needed by
            // field reads and contract lookups on the cast value (e.g. a pattern
            // binding such as `case Cell b -> b.value`)
            val javaType =
                try {
                    n.calculateResolvedType()
                } catch (e: Exception) {
                    try {
                        t.resolve()
                    } catch (e2: Exception) {
                        castJavaTypes[t.toString()] ?: PatternSupport.resolvedCastType(t)
                    }
                }
            SList(
                SmtType.JAVA_OBJECT,
                javaType ?: try { t.resolve() } catch (e3: Exception) { null },
                listOf(term.symbol("cast"), inner, term.symbol(sortName(t)))
            )
        }
    }

    override fun visit(n: InstanceOfExpr, arg: Any?): SExpr {
        val pattern = n.pattern.orElse(null)
        if (pattern != null) {
            hintPatternTypes(pattern)
            val selName = "\$patSc${anonArrayCounter.getAndIncrement()}"
            val value = n.expression.accept(this, arg)!!
            return withBindings(mapOf(selName to value)) {
                // a pattern match includes the record component conditions, not just
                // the outer `instanceof RecordType` test
                PatternSupport.condition(pattern, NameExpr(selName)).accept(this, arg)!!
            }
        }
        val value = n.expression.accept(this, arg)!!
        return term.list(
            null, SmtType.BOOL,
            term.symbol("instanceof"), value,
            term.symbol(sortName(n.type))
        )
    }

    /**
     * Sort constant of a reference [type]. The symbol solver's qualified name is
     * preferred so a cast/pattern test agrees with the `typeof`/`instanceof`
     * constant emitted for the corresponding allocation; [castJavaTypes] supplies
     * the resolved type of a detached pattern node, and the whitelist-based
     * [qualify] remains the fallback for unresolvable types.
     */
    private fun sortName(type: Type): String {
        val resolved = try {
            type.resolve()
        } catch (e: Exception) {
            PatternSupport.resolvedCastType(type) ?: castJavaTypes[type.toString()]
        }
        val qualified = try {
            (resolved as? ResolvedReferenceType)?.qualifiedName
        } catch (e: Exception) {
            null
        }
        val name = qualified ?: typeQualifier?.invoke(type.toString()) ?: type.toString()
        return "sort_" + qualify(name).replace('.', '_').lowercase()
    }

    /** Resolves unqualified `java.lang.*` names to their qualified form. */
    private fun qualify(t: String): String =
        if (t.contains('.')) {
            t
        } else {
            when (t) {
            "Exception", "RuntimeException", "ArithmeticException", "NullPointerException",
            "ArrayIndexOutOfBoundsException", "Object", "Throwable", "String",
            -> "java.lang.$t"

            else -> t
        }
        }

    override fun visit(n: UnaryExpr, arg: Any?): SExpr {
        // `~x` on a mathematical integer cannot be encoded (mirror of the binary
        // bitwise rejection above)
        if (translator is IntArithmeticTranslator && n.operator == UnaryExpr.Operator.BITWISE_COMPLEMENT) {
            throw UnsupportedFeatureException(
                "unsupported: bitwise operators in UNBOUNDED mode (mathematical integers have no bit width); " +
                    "use BOUNDED (bit-vector) mode",
                n.range.orElse(null)
            )
        }
        return translator.unary(n.operator, n.expression.accept(this, arg)!!)
    }

    override fun visit(n: BooleanLiteralExpr, arg: Any?): SExpr = translator.makeBoolean(n.value)

    override fun visit(n: IntegerLiteralExpr, arg: Any?): SExpr = translator.makeInt(n)

    override fun visit(n: LongLiteralExpr, arg: Any?): SExpr = translator.makeLong(n)

    /**
     * A `float`/`double` literal, built from the *exact* Java value (never from a
     * decimal re-parse that could round differently): the `f`/`F` suffix spells a
     * binary32 literal, everything else binary64 (JLS 3.10.2). Hex float literals
     * and digit separators are handled by the JDK parser.
     */
    override fun visit(n: DoubleLiteralExpr, arg: Any?): SExpr {
        val text = n.value.replace("_", "")
        val suffix = text.lastOrNull()
        val isFloat = suffix == 'f' || suffix == 'F' || resolvedAsFloat(n)
        val body = if (suffix == 'f' || suffix == 'F' || suffix == 'd' || suffix == 'D') text.dropLast(1) else text
        return if (isFloat) term.fpFloatLiteral(body.toFloat()) else term.fpDoubleLiteral(body.toDouble())
    }

    private fun resolvedAsFloat(n: DoubleLiteralExpr): Boolean =
        try {
            val type = n.calculateResolvedType()
            type.isPrimitive && type.asPrimitive() === ResolvedPrimitiveType.FLOAT
        } catch (e: Exception) {
            false
        }

    override fun visit(n: CharLiteralExpr, arg: Any?): SExpr = translator.makeChar(n)

    override fun visit(n: StringLiteralExpr, arg: Any?): SExpr = stringLiteralTerm(n.asString())

    override fun visit(n: TextBlockLiteralExpr, arg: Any?): SExpr = stringLiteralTerm(n.asString())

    private val ownLiteralAllocator: StringLiteralAllocator by lazy {
        StringLiteralAllocator(smtLog, translator) { v, _ ->
            smtLog.addAssert(SmtTermFactory.nonNull(v))
        }
    }

    private fun stringLiteralTerm(value: String): SExpr =
        stringLiteralHandler?.invoke(value) ?: ownLiteralAllocator.term(value)

    override fun visit(n: SwitchExpr, arg: Any?): SExpr {
        val selector = switchSelectorEvaluator?.invoke(n.selector) ?: n.selector.accept(this, arg)!!
        // Translate the selector once and expose it to the lowering through a
        // synthetic name. `PatternSupport` works on expressions, so a NameExpr of
        // this binding is the scope for every condition/binding rewrite instead of
        // re-evaluating (and re-cloning) the original selector AST.
        val selectorName = "\$switchSel${anonArrayCounter.getAndIncrement()}"
        val selectorExpr = NameExpr(selectorName)
        return withBindings(mapOf(selectorName to selector)) {
            val defaultEntry =
                n.entries.firstOrNull { it.labels.isEmpty() || it.isDefault }
                    ?: throw UnsupportedFeatureException(
                        "unsupported: switch expression has no default arm",
                        n.range.orElse(null)
                    )
            data class Arm(val condition: SExpr, val entry: SwitchEntry, val bindings: Map<String, SExpr>)
            val arms = ArrayList<Arm>()
            for (entry in n.entries) {
                if (entry === defaultEntry) continue
                if (entry.labels.none { it is PatternExpr }) {
                    if (entry.labels.isEmpty()) continue
                    // Constant labels share one match condition and one arm
                    // translation (`case 1, 2 -> f()` must call `f` once).
                    val condition =
                        term.or(entry.labels.map { label -> term.equality(selector, label.accept(this, arg)!!) })
                    arms.add(Arm(condition, entry, emptyMap()))
                    continue
                }
                for (label in entry.labels) {
                    val match = switchLabelMatch(entry, label, selectorExpr, selector, arg)
                    arms.add(Arm(match.condition, entry, match.bindings))
                }
            }
            val defaultGuard = term.not(
                arms.fold(term.makeFalse() as SExpr) { acc, arm -> term.or(acc, arm.condition) }
            )
            var result = evaluateSwitchArm(defaultEntry, arg, emptyMap(), defaultGuard)
            for (arm in arms.asReversed()) {
                result = term.ite(
                    arm.condition,
                    evaluateSwitchArm(arm.entry, arg, arm.bindings, arm.condition),
                    result
                )
            }
            result
        }
    }

    private fun evaluateSwitchArm(
        entry: SwitchEntry,
        arg: Any?,
        bindings: Map<String, SExpr>,
        guard: SExpr,
    ): SExpr {
        val expression = switchArmExpression(entry)
        val evaluator = switchArmEvaluator
        return if (evaluator != null) {
            evaluator(expression, bindings, guard)
        } else {
            withBindings(bindings) { expression.accept(this, arg)!! }
        }
    }

    private fun switchArmExpression(entry: SwitchEntry): Expression {
        for (statement in entry.statements) {
            when (statement) {
                is ThrowStmt ->
                    throw UnsupportedFeatureException(
                        "unsupported: switch expression arm with a `throw` statement",
                        statement.range.orElse(entry.range.orElse(null))
                    )

                is YieldStmt ->
                    throw UnsupportedFeatureException(
                        "unsupported: switch expression arm with a `yield` statement",
                        statement.range.orElse(entry.range.orElse(null))
                    )

                is BlockStmt -> {
                    val construct =
                        if (statement.findAll(YieldStmt::class.java).isNotEmpty()) {
                            "a `yield` statement (block arm)"
                        } else {
                            "a block body"
                        }
                    throw UnsupportedFeatureException(
                        "unsupported: switch expression arm with $construct",
                        statement.range.orElse(entry.range.orElse(null))
                    )
                }

                else -> {}
            }
        }
        return (entry.statements.singleOrNull() as? ExpressionStmt)?.expression
            ?: throw UnsupportedFeatureException(
                "unsupported: switch expression arm must be a single expression",
                entry.range.orElse(null)
            )
    }

    /** The condition and the translated pattern bindings of one switch label.
     *  Constant labels (including `null`) stay plain selector equality; pattern
     *  labels become `selector instanceof Type`, extended by the bindings'
     *  non-null assumptions and the optional `when` guard. The assumptions are
     *  implied by the ground [assertPatternMatchFacts] fact, so conjoining them
     *  does not change matching reachability. Unknown `PatternExpr` subclasses
     *  are rejected by `PatternSupport` with a structured diagnostic instead of
     *  falling into the selector-equality path. */
    private fun switchLabelMatch(
        entry: SwitchEntry,
        label: Expression,
        selectorExpr: Expression,
        selector: SExpr,
        arg: Any?,
    ): LabelMatch {
        if (label !is PatternExpr) {
            return LabelMatch(term.equality(selector, label.accept(this, arg)!!), emptyMap())
        }
        hintPatternTypes(label)
        assertPatternMatchFacts(selector, PatternSupport.typeOf(label))
        val patternBindings = PatternSupport.bindings(label, selectorExpr)
        val values = LinkedHashMap<String, SExpr>()
        for (binding in patternBindings) {
            values[binding.name] = bindingValue(binding, label, arg)
        }
        return withBindings(values) {
            var condition = PatternSupport.condition(label, selectorExpr).accept(this, arg)!!
            for (binding in patternBindings) {
                for (assumption in binding.assumptions) {
                    condition = term.and(condition, assumption.accept(this, arg)!!)
                }
            }
            entry.guard.orElse(null)?.let { guard ->
                condition = term.and(condition, guard.accept(this, arg)!!)
            }
            LabelMatch(condition, values)
        }
    }

    /**
     * Emits the ground pattern-match facts for [selector]:
     * `instanceof(selector, T) => selector != null && cast(selector, T) != null`.
     * Without the cast fact the uninterpreted `cast` function makes
     * `cast(selector, T) != null` unprovable even after the pattern matched, so
     * positive `when` guards would never select their arm.
     */
    private fun assertPatternMatchFacts(selector: SExpr, type: Type) {
        val sort = term.symbol(sortName(type))
        val matched = term.list(null, SmtType.BOOL, term.symbol("instanceof"), selector, sort)
        val cast = term.list(null, SmtType.JAVA_OBJECT, term.symbol("cast"), selector, sort)
        smtLog.addAssert(term.impl(matched, term.and(term.nonNull(selector), term.nonNull(cast))))
    }

    /** Translates one pattern binding value and attaches its resolved Java type
     *  when the fresh cast/accessor expression is detached from the compilation unit. */
    private fun bindingValue(
        binding: PatternSupport.Binding,
        pattern: PatternExpr,
        arg: Any?,
    ): SExpr {
        val value = binding.value.accept(this, arg)!!
        if (value.javaType == null && binding.type.isReferenceType) {
            val javaType = try {
                binding.type.resolve()
            } catch (e: Exception) {
                try {
                    val patternType = PatternSupport.typeOf(pattern)
                    if (binding.type.toString() == patternType.toString()) patternType.resolve() else null
                } catch (e2: Exception) {
                    null
                }
            }
            if (javaType != null) {
                return SmtTermFactory.retype(value, javaType, value.smtType)
            }
        }
        return value
    }

    private data class LabelMatch(val condition: SExpr, val bindings: Map<String, SExpr>)

    override fun visit(n: NullLiteralExpr, arg: Any?): SExpr = term.makeNull()

    override fun visit(n: ThisExpr, arg: Any?): SExpr = term.makeThis()

    override fun visit(n: ConditionalExpr, arg: Any?): SExpr {
        val c = n.condition.accept(this, arg)!!
        var t = n.thenExpr.accept(this, arg)!!
        var el = n.elseExpr.accept(this, arg)!!
        val tIsNull = isNull(t)
        val elIsNull = isNull(el)
        if (tIsNull != elIsNull) {
            val nonNull = if (tIsNull) el else t
            if (nonNull.smtType is SmtType.Array) {
                val nullArr = arrayNullTerm(nonNull)
                    ?: throw UnsupportedFeatureException(
                        "unsupported: conditional with `null` and an array branch",
                        n.range.orElse(null)
                    )
                if (tIsNull) t = nullArr else el = nullArr
            }
        }
        val tb = t.smtType as? SmtType.BitVec
        val eb = el.smtType as? SmtType.BitVec
        if (term.isFp(t.smtType) || term.isFp(el.smtType)) {
            val target = if (t.smtType == SmtType.FP64 || el.smtType == SmtType.FP64) SmtType.FP64 else SmtType.FP32
            t = translator.convert(t, target)
            el = translator.convert(el, target)
        } else if (tb != null && eb != null && tb.width != eb.width) {
            val width = if (tb.width >= 64 || eb.width >= 64) 64 else 32
            val target = SmtType.getBitVec(width)
            t = translator.convert(t, target)
            el = translator.convert(el, target)
        }
        return term.ite(c, t, el)
    }

    override fun visit(n: JmlBinaryInfixExpr, arg: Any?): SExpr {
        val left = n.left.accept(this, arg)!!
        val right = n.right.accept(this, arg)!!
        return term.list(null, SmtType.BOOL, term.symbol(n.operator.identifier), left, right)
    }

    override fun visit(n: JmlMultiCompareExpr, arg: Any?): SExpr = tr(JMLUtils.unroll(n))

    override fun visit(n: JmlQuantifiedExpr, arg: Any?): SExpr {
        if (n.binder == JmlDefaultBinder.SUM) {
            return translateSum(n, arg)
        }
        if (n.binder == JmlDefaultBinder.SEQDEF) {
            return translateSeqDef(n, arg)
        }
        // binders are built without symbol resolution (contracts may be detached from the CU)
        val binders = n.variables.map { v ->
            term.binder(binderType(v.type), v.nameAsString)
        }
        // bind bound variables in the environment for the body translation
        val bound = HashMap(env)
        for (v in n.variables) {
            val sType = binderType(v.type)
            bound[v.nameAsString] = term.variable(sType, null, v.nameAsString)
        }
        val binderTerms = n.variables.associate { v -> v.nameAsString to bound[v.nameAsString]!! }
        val inner = derive(bound, oldEnv, localBinders + binderTerms)
        val conjuncts = { exprs: List<Expression> ->
            exprs.fold(term.makeTrue() as SExpr) { acc, e -> term.and(acc, e.accept(inner, arg)!!) }
        }
        // JML `(\forall T x; range; body)`: the range *guards* the body.
        // Encoding it as a conjunction would make every guarded quantifier
        // unsatisfiable (∀x. range ∧ body is false outside the range), turning
        // quantified preconditions into contradictions that vacuously prove
        // everything. `(\exists …)` genuinely conjoins range and body.
        return if (n.binder == JmlDefaultBinder.EXISTS) {
            term.exists(binders, conjuncts(n.expressions))
        } else if (n.expressions.size <= 1) {
            term.forall(binders, conjuncts(n.expressions))
        } else {
            val range = n.expressions[0].accept(inner, arg)!!
            term.forall(binders, term.impl(range, conjuncts(n.expressions.drop(1))))
        }
    }

    //region JML model methods

    /**
     * A call of a JML `model` method `m(a1, ..., an)` whose body is `return e;` is
     * the expression `e` with the parameters bound to the translated arguments
     * (evaluated in the caller's state, like a pure method). A model method is a
     * definition, not code, so unfolding it is exact. Recursion (direct or
     * mutual) would not terminate and is rejected, as is a quantifier in the body
     * that rebinds a parameter name.
     */
    private fun expandModelMethod(n: MethodCallExpr, decl: MethodDeclaration, arg: Any?): SExpr {
        fun reject(why: String): Nothing =
            throw UnsupportedFeatureException(
                "unsupported: model method `${decl.nameAsString}` $why",
                n.range.orElse(null)
            )
        val body = decl.body.orElse(null)?.statements
        val ret = (body?.singleOrNull() as? ReturnStmt)?.expression?.orElse(null)
            ?: reject("must have a body `return e;`")
        if (decl in expandingModels) reject("is recursive")
        if (n.arguments.size != decl.parameters.size) reject("is called with ${n.arguments.size} arguments")
        val names = decl.parameters.map { it.nameAsString }.toSet()
        val shadowing = ret.findAll(JmlQuantifiedExpr::class.java)
            .flatMap { q -> q.variables.map { it.nameAsString } }
            .firstOrNull { it in names }
        if (shadowing != null) reject("rebinds its parameter `$shadowing` in a quantifier")
        val params = decl.parameters.mapIndexed { i, p ->
            val pj = try { p.type.resolve() } catch (e: Exception) { null }
            val raw = n.arguments[i].accept(this, arg)!!
            val converted = if (pj != null) {
                try {
                    val target = translator.getType(pj)
                    val c = translator.convert(raw, target)
                    SmtTermFactory.retype(c, pj, c.smtType)
                } catch (e: Exception) {
                    raw
                }
            } else {
                raw
            }
            p.nameAsString to converted
        }.toMap()
        expandingModels.add(decl)
        try {
            return ret.accept(derive(env + params, oldEnv, localBinders + params), arg)!!
        } finally {
            expandingModels.remove(decl)
        }
    }

    //endregion

    //region JML `\seq` model

    private fun isSeq(t: SExpr): Boolean = t.smtType === JmlSeqState.SORT

    /** `==`/`!=` on sequences is extensional ([JmlSeqState.eq]); any other operator
     *  on a sequence is a type error the parser does not catch. */
    private fun seqBinary(n: BinaryExpr, left: SExpr, right: SExpr): SExpr {
        if (!isSeq(left) || !isSeq(right)) {
            throw UnsupportedFeatureException(
                "unsupported: `${n.operator.asString()}` between a `\\seq` and a non-sequence value",
                n.range.orElse(null)
            )
        }
        return when (n.operator) {
            BinaryExpr.Operator.EQUALS -> JmlSeqState.eq(left, right)

            BinaryExpr.Operator.NOT_EQUALS -> term.not(JmlSeqState.eq(left, right))

            else -> throw UnsupportedFeatureException(
                "unsupported: operator `${n.operator.asString()}` on `\\seq` values",
                n.range.orElse(null)
            )
        }
    }

    /** `(\\bigint) e` is the identity on mathematical integers (UNBOUNDED mode). */
    private fun logicCast(t: Type, inner: SExpr, n: CastExpr): SExpr {
        // the parser keeps a cast's `\\bigint` as a class type named `\\bigint`
        val bigint = (t as? JmlLogicType)?.type == JmlLogicType.Primitive.BIGINT || t.asString() == "\\bigint"
        if (bigint && translator is IntArithmeticTranslator && inner.smtType == SmtType.INT) return inner
        throw UnsupportedFeatureException(
            "unsupported: cast to `$t`" + if (bigint) " in BOUNDED mode (use --mode unbounded)" else "",
            n.range.orElse(null)
        )
    }

    private fun seqFunction(n: MethodCallExpr, arg: Any?): SExpr {
        seqState.ensureDeclared(smtLog)
        val args = n.arguments.map { it.accept(this, arg)!! }
        val name = n.nameAsString
        val arity = mapOf("\\seq_singleton" to 1, "\\seq_concat" to 2, "\\dl_seqSwap" to 3, "\\dl_seqPerm" to 2)
        fun bad(why: String): Nothing =
            throw UnsupportedFeatureException("unsupported: `$name` $why", n.range.orElse(null))
        if (args.size != arity[name]) bad("expects ${arity[name]} arguments")
        val seqArgs = if (name == "\\seq_singleton") {
            0
        } else if (name == "\\dl_seqSwap") {
            1
        } else {
            2
        }
        if (args.take(seqArgs).any { !isSeq(it) }) bad("expects sequence arguments")
        if (args.drop(seqArgs).any { it.smtType != SmtType.INT }) bad("expects integer element/index arguments")
        return when (name) {
            "\\seq_singleton" -> JmlSeqState.singleton(args[0])
            "\\seq_concat" -> JmlSeqState.concat(args[0], args[1])
            "\\dl_seqSwap" -> JmlSeqState.swap(args[0], args[1], args[2])
            else -> JmlSeqState.perm(args[0], args[1])
        }
    }

    /**
     * `(\\seq_def int q; lo; hi; body)` is the sequence `[body[lo], ..., body[hi-1]]`
     * (empty when `hi <= lo`). It is named by a fresh constant whose length and
     * elements are axiomatized; the definition is conservative because the
     * constant is new. A body or bound that mentions an enclosing quantifier's
     * variable would leave that variable free in the axiom, so it is rejected.
     */
    private fun translateSeqDef(n: JmlQuantifiedExpr, arg: Any?): SExpr {
        val reject = { why: String ->
            UnsupportedFeatureException("unsupported: `\\seq_def` $why", n.range.orElse(null))
        }
        if (n.variables.size != 1 || n.expressions.size != 3) throw reject("needs one variable, two bounds and a body")
        if (localBinders.isNotEmpty() || bindings.isNotEmpty()) throw reject("under a quantifier or pattern binder")
        seqState.ensureDeclared(smtLog)
        val v = n.variables[0].nameAsString
        val lo = n.expressions[0].accept(this, arg)!!
        val hi = n.expressions[1].accept(this, arg)!!
        if (lo.smtType != SmtType.INT || hi.smtType != SmtType.INT) throw reject("needs integer bounds (UNBOUNDED mode)")
        val k = term.variable(SmtType.INT, null, "seqdef_k")
        val bound = HashMap(env)
        bound[v] = term.list(null, SmtType.INT, term.symbol("+"), lo, k)
        val body = n.expressions[2].accept(derive(bound, oldEnv, localBinders), arg)!!
        if (body.smtType != SmtType.INT) throw reject("needs an integer body")
        val name = "seqdef_" + seqState.nextId()
        smtLog.declareConst(name, JmlSeqState.SORT)
        val c = term.variable(JmlSeqState.SORT, null, name)
        val zero = translator.makeInt(java.math.BigInteger.ZERO)
        val diff = term.list(null, SmtType.INT, term.symbol("-"), hi, lo)
        smtLog.addAssert(equality(JmlSeqState.length(c), iteInt(term.lessThan(lo, hi), diff, zero)))
        smtLog.addAssert(
            term.forall(
                listOf(term.binder(SmtType.INT, "seqdef_k")),
                term.impl(
                    term.and(term.greaterOrEquals(k, zero, true), term.lessThan(k, JmlSeqState.length(c))),
                    equality(JmlSeqState.get(c, k), body)
                )
            )
        )
        return c
    }

    private fun iteInt(c: SExpr, t: SExpr, e: SExpr): SExpr = SList(SmtType.INT, null, listOf(term.symbol("ite"), c, t, e))

    //endregion

    //region JML `\sum` model (P6.1/P6.2)

    /**
     * Shape of a supported bounded-range `\sum`:
     *  - [Direct] is the plain sum `\sum T j; lo <= j && j < hi; a[j]`;
     *  - [Count] is the count/indicator idiom
     *    `\sum T j; lo <= j && j < hi; a[j] == v ? 1 : 0`.
     */
    private sealed class SumShape {
        abstract val lo: Expression
        abstract val hi: Expression
        abstract val loInclusive: Boolean
        abstract val hiInclusive: Boolean
        abstract val array: Expression

        class Direct(
            override val lo: Expression,
            override val hi: Expression,
            override val loInclusive: Boolean,
            override val hiInclusive: Boolean,
            override val array: Expression
        ) : SumShape()

        class Count(
            override val lo: Expression,
            override val hi: Expression,
            override val loInclusive: Boolean,
            override val hiInclusive: Boolean,
            override val array: Expression,
            /** the counted value `v`, translated in the outer environment */
            val value: Expression
        ) : SumShape()
    }

    private data class SumBound(val expr: Expression, val inclusive: Boolean)

    /**
     * Translates a JML `\sum` as a bounded integer-range sum: `\sum T j; lo <= j
     * && j < hi; a[j]` becomes the application `(jmlSum a lo hi)` of a recursive
     * summation function (see [ensureSumFunction]); the count idiom `\sum T j;
     * lo <= j && j < hi; a[j] == v ? 1 : 0` becomes `(jmlCount a lo hi v)` (see
     * [ensureCountFunction]) and yields an integer. The range bounds, the array
     * expression and the counted value are translated against the *outer*
     * environment — only the shape is validated against the bound variable — so
     * symbolic ranges over `a.length` or the KeY `\index`, and outer quantifier
     * binders in `v` (`\forall int a; …; \sum int b; …; a[b] == a ? 1 : 0`), are
     * modeled faithfully instead of being unrolled statically. Any other shape
     * (multi-variable sums, missing range, non-array terms, non-indicator
     * conditionals, …) is rejected with a structured
     * [UnsupportedFeatureException] rather than silently mis-encoded (P3.2).
     */
    private fun translateSum(n: JmlQuantifiedExpr, arg: Any?): SExpr {
        val shape = sumShape(n)
        val loLit = shape.lo.let { literalBoundInt(it) }?.let { if (shape.loInclusive) it else it + java.math.BigInteger.ONE }
        val hiLit = shape.hi.let { literalBoundInt(it) }?.let { if (shape.hiInclusive) it + java.math.BigInteger.ONE else it }
        if (loLit != null && hiLit != null && loLit > hiLit) {
            throw UnsupportedFeatureException(
                "unsupported: \\sum range is contradictory (lower bound $loLit exceeds upper bound $hiLit)",
                n.range.orElse(null)
            )
        }
        val arr = shape.array.accept(this, arg)!!
        val loRaw = shape.lo.accept(this, arg)!!
        val hiRaw = shape.hi.accept(this, arg)!!
        val lo = if (shape.loInclusive) {
            loRaw
        } else {
            translator.binary(
                BinaryExpr.Operator.PLUS,
                loRaw,
                translator.makeInt(java.math.BigInteger.ONE)
            )
        }
        val hi = if (shape.hiInclusive) {
            translator.binary(
                BinaryExpr.Operator.PLUS,
                hiRaw,
                translator.makeInt(java.math.BigInteger.ONE)
            )
        } else {
            hiRaw
        }
        val arrSort = arr.smtType as? SmtType.Array
            ?: throw UnsupportedFeatureException(
                "unsupported: \\sum term must index an array (saw ${arr.smtType})",
                n.range.orElse(null)
            )
        return when (shape) {
            is SumShape.Direct -> {
                // The recursive summation is an integer recurrence (`0`/`+` on the
                // element sort); a floating-point element would need an FP zero and
                // FP addition, which the model does not have, so reject instead of
                // emitting an ill-sorted query. The same holds for every other
                // non-integer element sort (references, booleans, nested arrays).
                val elemSort = arrSort.to
                if (term.isFp(elemSort)) {
                    throw UnsupportedFeatureException(
                        "unsupported: \\sum over a floating-point array (the summation model is integer-only)",
                        n.range.orElse(null)
                    )
                }
                if (elemSort !== SmtType.INT && elemSort !is SmtType.BitVec) {
                    throw UnsupportedFeatureException(
                        "unsupported: \\sum over an array whose element sort ($elemSort) is not integer-valued" +
                            " (only Int and bit-vector elements are modeled)",
                        n.range.orElse(null)
                    )
                }
                val fnName = sumFunctionName(arrSort)
                ensureSumFunction(fnName, arrSort)
                term.list(null, arrSort.to, term.symbol(fnName), arr, lo, hi)
            }

            is SumShape.Count -> {
                // `v` is E-sorted and free of the bound variable; it may mention
                // outer binders (`\forall int a; … \sum int b; … a[b] == a`), so
                // translate it against this translator's environment.
                val value = shape.value.accept(this, arg)!!
                val fnName = countFunctionName(arrSort)
                ensureCountFunction(fnName, arrSort)
                // The count is integer-valued: its result sort is the array's
                // index sort (Int in UNBOUNDED, BV32 in BOUNDED), not the element
                // sort. FP elements use IEEE-754 equality (`fp.eq`): NaN does not
                // equal itself and +0.0 equals -0.0.
                term.list(null, arrSort.from, term.symbol(fnName), arr, lo, hi, value)
            }
        }
    }

    private fun sumShape(n: JmlQuantifiedExpr): SumShape {
        val range = n.range.orElse(null)
        if (n.variables.size != 1) {
            throw UnsupportedFeatureException(
                "unsupported: \\sum must bind exactly one variable (only univariate sums are modeled)",
                range
            )
        }
        if (n.expressions.size != 2) {
            throw UnsupportedFeatureException(
                "unsupported: \\sum must have exactly a range and a term" +
                    " (`\\sum <type> v; <lo <= v && v < hi>; <a[v]>`)",
                range
            )
        }
        val j = n.variables[0].nameAsString
        var lo: SumBound? = null
        var hi: SumBound? = null
        fun setLo(e: Expression, inclusive: Boolean) {
            if (lo != null) {
                throw UnsupportedFeatureException(
                    "unsupported: \\sum range constrains $j by two lower bounds",
                    e.range.orElse(range)
                )
            }
            if (mentions(e, j)) {
                throw UnsupportedFeatureException(
                    "unsupported: \\sum range bounds must not reference the bound variable $j",
                    e.range.orElse(range)
                )
            }
            lo = SumBound(e, inclusive)
        }
        fun setHi(e: Expression, inclusive: Boolean) {
            if (hi != null) {
                throw UnsupportedFeatureException(
                    "unsupported: \\sum range constrains $j by two upper bounds",
                    e.range.orElse(range)
                )
            }
            if (mentions(e, j)) {
                throw UnsupportedFeatureException(
                    "unsupported: \\sum range bounds must not reference the bound variable $j",
                    e.range.orElse(range)
                )
            }
            hi = SumBound(e, inclusive)
        }
        for (c in flattenAnd(n.expressions[0])) {
            val uc = unwrap(c)
            when {
                // j <= hi
                uc is BinaryExpr && uc.operator == BinaryExpr.Operator.LESS_EQUALS && isName(uc.left, j) ->
                    setHi(uc.right, true)

                // hi >= j
                uc is BinaryExpr && uc.operator == BinaryExpr.Operator.GREATER_EQUALS && isName(uc.right, j) ->
                    setHi(uc.left, true)

                // lo <= j
                uc is BinaryExpr && uc.operator == BinaryExpr.Operator.LESS_EQUALS && isName(uc.right, j) ->
                    setLo(uc.left, true)

                // j >= lo
                uc is BinaryExpr && uc.operator == BinaryExpr.Operator.GREATER_EQUALS && isName(uc.left, j) ->
                    setLo(uc.right, true)

                // j > lo  (strict lower bound: lo < j)
                uc is BinaryExpr && uc.operator == BinaryExpr.Operator.GREATER && isName(uc.left, j) ->
                    setLo(uc.right, false)

                // lo < j  (strict lower bound)
                uc is BinaryExpr && uc.operator == BinaryExpr.Operator.LESS && isName(uc.right, j) ->
                    setLo(uc.left, false)

                // j < hi  (strict upper bound)
                uc is BinaryExpr && uc.operator == BinaryExpr.Operator.LESS && isName(uc.left, j) ->
                    setHi(uc.right, false)

                // hi > j  (strict upper bound)
                uc is BinaryExpr && uc.operator == BinaryExpr.Operator.GREATER && isName(uc.right, j) ->
                    setHi(uc.left, false)

                else -> throw UnsupportedFeatureException(
                    "unsupported: \\sum range conjunct `$c` does not bound $j" +
                        " (supported shapes: lo <= v, v >= lo, lo < v, v > lo, v < hi, v <= hi, hi > v, hi >= v)",
                    c.range.orElse(range)
                )
            }
        }
        val loB = lo
        val hiB = hi
        if (loB == null || hiB == null) {
            throw UnsupportedFeatureException(
                "unsupported: \\sum range must bound $j both below and above" +
                    " (supported shapes: `lo <= v && v < hi`)",
                range
            )
        }
        if (mentions(loB.expr, j) || mentions(hiB.expr, j)) {
            throw UnsupportedFeatureException(
                "unsupported: \\sum range bounds must not reference the bound variable $j",
                range
            )
        }
        val body = n.expressions[1]
        val termExpr = unwrap(body)
        if (termExpr is ArrayAccessExpr && isName(termExpr.index, j) && !mentions(termExpr.name, j)) {
            return SumShape.Direct(loB.expr, hiB.expr, loB.inclusive, hiB.inclusive, termExpr.name)
        }
        if (termExpr is ConditionalExpr) {
            val count = countTerm(termExpr, j)
                ?: throw UnsupportedFeatureException(
                    "unsupported: \\sum conditional term must be the count idiom" +
                        " `a[$j] == v ? 1 : 0` (an array read indexed by $j over an array" +
                        " expression free of $j and a value `v` free of $j, with the" +
                        " literal branches `1`/`0`)",
                    body.range.orElse(range)
                )
            return SumShape.Count(loB.expr, hiB.expr, loB.inclusive, hiB.inclusive, count.first, count.second)
        }
        throw UnsupportedFeatureException(
            "unsupported: \\sum term must be a direct array read `a[$j]`" +
                " over an array expression free of $j",
            body.range.orElse(range)
        )
    }

    /**
     * Recognises the count/indicator term `a[j] == v ? 1 : 0` (and the symmetric
     * `v == a[j] ? 1 : 0`): an equality between an array read indexed by the bound
     * variable and a value free of it, with the literal branches `1`/`0`. Returns
     * the array expression and the counted value, or `null` for any other
     * conditional term (which is then rejected instead of being widened).
     */
    private fun countTerm(body: ConditionalExpr, j: String): Pair<Expression, Expression>? {
        if (!isIntLiteral(body.thenExpr, "1") || !isIntLiteral(body.elseExpr, "0")) return null
        val cond = unwrap(body.condition)
        if (cond !is BinaryExpr || cond.operator != BinaryExpr.Operator.EQUALS) return null
        val leftRead = countArrayRead(cond.left, j)
        val rightRead = countArrayRead(cond.right, j)
        return when {
            leftRead != null && rightRead == null && !mentions(cond.right, j) ->
                Pair(leftRead, cond.right)

            rightRead != null && leftRead == null && !mentions(cond.left, j) ->
                Pair(rightRead, cond.left)

            else -> null
        }
    }

    private fun countArrayRead(e: Expression, j: String): Expression? {
        val u = unwrap(e)
        if (u !is ArrayAccessExpr || !isName(u.index, j) || mentions(u.name, j)) return null
        return u.name
    }

    private fun isIntLiteral(e: Expression, value: String): Boolean {
        val u = unwrap(e)
        return u is IntegerLiteralExpr && u.value == value
    }

    private fun literalBoundInt(e: Expression): java.math.BigInteger? {
        val u = unwrap(e)
        return when {
            u is IntegerLiteralExpr -> try {
                java.math.BigInteger(u.value.replace("_", ""))
            } catch (ex: Exception) {
                null
            }

            u is UnaryExpr && u.operator == UnaryExpr.Operator.MINUS &&
                unwrap(u.expression) is IntegerLiteralExpr -> {
                val inner = unwrap(u.expression) as IntegerLiteralExpr
                try {
                    java.math.BigInteger(inner.value.replace("_", "")).negate()
                } catch (ex: Exception) {
                    null
                }
            }

            else -> null
        }
    }

    /** Flattens a (possibly parenthesized/nested) `&&` conjunction into its conjuncts. */
    private fun flattenAnd(e: Expression): List<Expression> {
        val u = unwrap(e)
        return if (u is BinaryExpr && u.operator == BinaryExpr.Operator.AND) {
            flattenAnd(u.left) + flattenAnd(u.right)
        } else {
            listOf(e)
        }
    }

    private fun unwrap(e: Expression): Expression = when (e) {
        is EnclosedExpr -> unwrap(e.inner)
        else -> e
    }

    private fun isName(e: Expression, name: String): Boolean {
        val u = unwrap(e)
        return u is NameExpr && u.nameAsString == name
    }

    /** Whether the expression mentions [name] anywhere below it (bound-variable escape check). */
    private fun mentions(e: Expression, name: String): Boolean =
        e.findAll(NameExpr::class.java).any { it.nameAsString == name }

    /** The `jmlSum` function name for an array sort: the plain name for the common
     *  int-array sort (index and element sorts coincide), a deterministic
     *  sort-suffixed variant otherwise — stable so committed goldens hold. */
    private fun sumFunctionName(arrSort: SmtType.Array): String =
        if (arrSort.from == arrSort.to) "jmlSum" else "jmlSum\$${sortTag(arrSort.from)}_${sortTag(arrSort.to)}"

    /** An SMT-safe token for a sort, used in generated function names: sorts such
     *  as `(_ BitVec 32)` or `(_ FloatingPoint 11 53)` contain spaces and
     *  parentheses, which cannot appear in an unquoted SMT symbol. */
    private fun sortTag(t: SmtType): String = when (t) {
        is SmtType.BitVec -> "bv${t.width}"
        is SmtType.Array -> "arr_${sortTag(t.from)}_${sortTag(t.to)}"
        is SmtType.Seq -> "seq_${sortTag(t.of)}"
        SmtType.INT -> "Int"
        SmtType.REAL -> "Real"
        SmtType.BOOL -> "Bool"
        SmtType.FP32 -> "fp32"
        SmtType.FP64 -> "fp64"
        else -> t.toString().replace(Regex("[^A-Za-z0-9_]"), "_")
    }

    /**
     * Declares the recursive `jmlSum` function and its recurrence axiom once per
     * query (per array sort). The definition mirrors the JML semantics of a
     * bounded integer-range sum:
     *
     * ```
     * (define-fun-rec jmlSum ((a (Array I E)) (lo I) (hi I)) E
     *   (ite (<= hi lo) 0 (+ (jmlSum a lo (- hi 1)) (select a (- hi 1)))))
     * (assert (forall ((a (Array I E)) (lo I) (hi I))
     *   (! (=> (lo <= hi)
     *          (= (jmlSum a lo (+ hi 1)) (+ (jmlSum a lo hi) (select a hi))))
     *      :pattern ((jmlSum a lo (+ hi 1))))))
     * ```
     *
     * with `I`/`E` the mode's index/element sorts (`Int` in UNBOUNDED, `(_ BitVec 32)`
     * for the index in BOUNDED), so `\sum` works over symbolic ranges (`a.length`,
     * the KeY `\index`) in both modes. The zero of the base case is typed at the
     * **element** sort — the result sort of the definition — not at the mode's
     * integer sort: a `long[]` sum (element `(_ BitVec 64)`) needs a 64-bit zero,
     * otherwise the `ite` branches disagree and Z3 rejects the definition. The
     * index arithmetic (`0`/`1`, `hi ± 1`) stays at the index sort. The `+1`
     * E-matching trigger lets Z3 drive the
     * SMT induction that discharges the invariant-preservation obligations;
     * without the trigger the recurrence is inert (the model-based prover would
     * not instantiate it). The step is guarded by [recurrenceGuard] exactly like
     * [ensureCountFunction]: an unguarded step also constrains the empty range
     * (`hi + 1 <= lo`), where it forces every element to be zero — an
     * inconsistent axiom that makes every query unsat and every obligation
     * vacuously proven.
     */
    private fun ensureSumFunction(fnName: String, arrSort: SmtType.Array) {
        if (sumState.contains(fnName)) return
        sumState.declare(fnName)
        val idxSort = arrSort.from
        val elemSort = arrSort.to
        val zero = sumZero(elemSort)
        val one = translator.makeInt(java.math.BigInteger.ONE)
        val a = term.binder(arrSort, "a")
        val loB = term.binder(idxSort, "lo")
        val hiB = term.binder(idxSort, "hi")
        val aR = term.variable(arrSort, null, "a")
        val loR = term.variable(idxSort, null, "lo")
        val hiR = term.variable(idxSort, null, "hi")
        val call = { array: SExpr, lo: SExpr, hi: SExpr ->
            term.list(null, elemSort, term.symbol(fnName), array, lo, hi)
        }
        // definition: jmlSum(a, lo, hi) = ite(hi <= lo, 0, jmlSum(a, lo, hi-1) + a[hi-1])
        val hiMinus1 = term.subtract(hiR, one)
        val body = SList(
            elemSort, null,
            listOf(
                term.symbol("ite"),
                term.lessOrEquals(hiR, loR, true),
                zero,
                term.add(call(aR, loR, hiMinus1), term.select(elemSort, null, aR, hiMinus1))
            )
        )
        smtLog.addCommand(
            term.command(
                "define-fun-rec", term.symbol(fnName),
                SList(null, null, listOf(a, loB, hiB)),
                term.type(elemSort),
                body
            )
        )
        // recurrence: jmlSum(a, lo, hi+1) = jmlSum(a, lo, hi) + a[hi], for `lo <= hi`
        val hiPlus1 = term.add(hiR, one)
        val sumPlus = call(aR, loR, hiPlus1)
        val step = term.equality(sumPlus, term.add(call(aR, loR, hiR), term.select(elemSort, null, aR, hiR)))
        val axiom = term.forall(
            listOf(a, loB, hiB),
            withPattern(term.impl(recurrenceGuard(loR, hiR, idxSort), step), listOf(sumPlus))
        )
        smtLog.addAssert(axiom)
    }

    /** The additive identity of a sum's **element** sort. The base case of the
     *  `jmlSum` recurrence must have the same sort as the recursive branch (the
     *  declared result sort), so a `long[]` sum needs a 64-bit zero and a `byte[]`
     *  sum an 8-bit one. A sort the integer recurrence cannot express is rejected
     *  with a structured diagnostic instead of emitting an ill-sorted `ite`. */
    private fun sumZero(elemSort: SmtType): SExpr = when (elemSort) {
        is SmtType.BitVec -> term.makeBitvector(elemSort.width, java.math.BigInteger.ZERO)

        SmtType.INT -> translator.makeInt(java.math.BigInteger.ZERO)

        else -> throw UnsupportedFeatureException(
            "unsupported: \\sum over an array whose element sort ($elemSort) is not integer-valued" +
                " (only Int and bit-vector elements are modeled)"
        )
    }

    /** The `jmlCount` function name for an array sort: the plain name for the
     *  common int-array sort (index and element sorts coincide), a deterministic
     *  sort-suffixed variant otherwise — stable so committed goldens hold. The
     *  element sort matters because it sorts the compared value, so both sorts
     *  are part of the suffix. */
    private fun countFunctionName(arrSort: SmtType.Array): String =
        if (arrSort.from == arrSort.to) "jmlCount" else "jmlCount\$${sortTag(arrSort.from)}_${sortTag(arrSort.to)}"

    /**
     * Declares the recursive `jmlCount` function and its recurrence axiom once per
     * query (per array sort). It models the JML count/indicator idiom
     * `\sum T j; lo <= j && j < hi; a[j] == v ? 1 : 0` — the number of indices in
     * `[lo, hi)` whose element equals `v` — with an integer result:
     *
     * ```
     * (define-fun-rec jmlCount ((a (Array I E)) (lo I) (hi I) (v E)) I
     *   (ite (<= hi lo) 0
     *        (+ (jmlCount a lo (- hi 1) v)
     *           (ite (= (select a (- hi 1)) v) 1 0))))
     * (assert (forall ((a (Array I E)) (lo I) (hi I) (v E))
     *   (! (=> (lo <= hi)
     *          (= (jmlCount a lo (+ hi 1) v)
     *             (+ (jmlCount a lo hi v) (ite (= (select a hi) v) 1 0))))
     *      :pattern ((jmlCount a lo (+ hi 1) v)))))
     * ```
     *
     * with `I`/`E` the mode's index/element sorts (`Int` in UNBOUNDED, `(_ BitVec 32)`
     * in BOUNDED). The result sort is `I` (a count is an integer), not `E`; `1`/`0`
     * are the mode's integer literals and `+`/`-` the polymorphic arithmetic
     * helpers. The `+1` E-matching trigger drives the SMT induction over the range,
     * exactly like [ensureSumFunction]. The step is guarded by [recurrenceGuard]:
     * an unguarded step also constrains the empty range (and, in BOUNDED mode, the
     * signed-maximum wrap), where it is false and would make the whole query unsat —
     * i.e. prove every obligation vacuously. FP elements stay supported; the
     * indicator uses `fp.eq` (IEEE-754), so `NaN` is not counted as equal to itself
     * and `+0.0`/`-0.0` compare equal as in Java/JML.
     */
    private fun ensureCountFunction(fnName: String, arrSort: SmtType.Array) {
        if (sumState.contains(fnName)) return
        sumState.declare(fnName)
        val idxSort = arrSort.from
        val elemSort = arrSort.to
        val zero = translator.makeInt(java.math.BigInteger.ZERO)
        val one = translator.makeInt(java.math.BigInteger.ONE)
        val a = term.binder(arrSort, "a")
        val loB = term.binder(idxSort, "lo")
        val hiB = term.binder(idxSort, "hi")
        val vB = term.binder(elemSort, "v")
        val aR = term.variable(arrSort, null, "a")
        val loR = term.variable(idxSort, null, "lo")
        val hiR = term.variable(idxSort, null, "hi")
        val vR = term.variable(elemSort, null, "v")
        val call = { array: SExpr, lo: SExpr, hi: SExpr, v: SExpr ->
            term.list(null, idxSort, term.symbol(fnName), array, lo, hi, v)
        }
        // indicator: 1 when a[at] == v, else 0. IEEE-754 equality (`fp.eq`) is
        // used for FP elements so NaN != NaN and +0.0 == -0.0 as in Java/JML.
        val indicator = { at: SExpr ->
            val element = term.select(elemSort, null, aR, at)
            val matches = if (term.isFp(elemSort)) term.fpEquals(element, vR) else term.equality(element, vR)
            term.ite(matches, one, zero)
        }
        // definition: jmlCount(a, lo, hi, v) =
        //   ite(hi <= lo, 0, jmlCount(a, lo, hi-1, v) + ite(a[hi-1] == v, 1, 0))
        val hiMinus1 = term.subtract(hiR, one)
        val body = SList(
            idxSort, null,
            listOf(
                term.symbol("ite"),
                term.lessOrEquals(hiR, loR, true),
                zero,
                term.add(call(aR, loR, hiMinus1, vR), indicator(hiMinus1))
            )
        )
        smtLog.addCommand(
            term.command(
                "define-fun-rec", term.symbol(fnName),
                SList(null, null, listOf(a, loB, hiB, vB)),
                term.type(idxSort),
                body
            )
        )
        // recurrence: jmlCount(a, lo, hi+1, v) =
        //   jmlCount(a, lo, hi, v) + ite(a[hi] == v, 1, 0), for `lo <= hi`
        val hiPlus1 = term.add(hiR, one)
        val countPlus = call(aR, loR, hiPlus1, vR)
        val step = term.equality(countPlus, term.add(call(aR, loR, hiR, vR), indicator(hiR)))
        val axiom = term.forall(
            listOf(a, loB, hiB, vB),
            withPattern(term.impl(recurrenceGuard(loR, hiR, idxSort), step), listOf(countPlus))
        )
        smtLog.addAssert(axiom)
    }

    /** `(! formula :pattern (patterns...))`: attaches an E-matching trigger to a
     *  quantified axiom so Z3 instantiates it on matching ground terms. */
    private fun withPattern(formula: SExpr, patterns: List<SExpr>): SExpr =
        SList(
            SmtType.BOOL, null,
            listOf(
                term.symbol("!"), formula,
                term.symbol(":pattern"), SList(null, null, patterns)
            )
        )

    /**
     * Guard of the `jmlSum`/`jmlCount` recurrence axioms: the step
     * `f(a, lo, hi+1) = f(a, lo, hi) + …` is only valid for a non-empty range
     * (`lo <= hi`), and in BOUNDED mode only below the signed maximum (where
     * `hi+1` would wrap to the minimum). Without the guard the axiom also
     * constrains the empty range (`hi+1 <= lo`), where it forces every element
     * to be zero (for `jmlSum`) or to differ from `v` (for `jmlCount`) — an
     * inconsistent axiom that would make every query unsat and every obligation
     * vacuously proven.
     */
    private fun recurrenceGuard(lo: SExpr, hi: SExpr, idxSort: SmtType): SExpr {
        val nonEmpty = term.lessOrEquals(lo, hi, true)
        val idx = idxSort as? SmtType.BitVec ?: return nonEmpty
        val max = term.makeBitvector(
            idx.width,
            java.math.BigInteger.ONE.shiftLeft(idx.width - 1).subtract(java.math.BigInteger.ONE)
        )
        return term.and(nonEmpty, term.not(term.equality(hi, max)))
    }

    //endregion

    private fun binderType(t: com.github.javaparser.ast.type.Type): SmtType {
        val resolved = try {
            t.resolve()
        } catch (e: Exception) {
            null
        }
        if (resolved != null) {
            try {
                return translator.getType(resolved)
            } catch (e: Exception) {
                if (resolved.isReferenceType) return SmtType.JAVA_OBJECT
                throw UnsupportedFeatureException(
                    "unsupported: quantifier binder type `${t.asString()}` is not modeled",
                    t.range.orElse(null)
                )
            }
        }
        return when (t) {
            is com.github.javaparser.ast.type.PrimitiveType ->
                translator.getType(
                    com.github.javaparser.resolution.types.ResolvedPrimitiveType.byName(t.type.name)
                )

            is com.github.javaparser.ast.type.ArrayType -> {
                val indexSort = translator.getType(com.github.javaparser.resolution.types.ResolvedPrimitiveType.INT)
                SmtType.Array(indexSort, binderType(t.elementType))
            }

            is JmlLogicType -> when (t.type) {
                JmlLogicType.Primitive.BIGINT -> SmtType.INT

                JmlLogicType.Primitive.SEQ -> JmlSeqState.SORT

                else -> throw UnsupportedFeatureException(
                    "unsupported: quantifier binder logic type `${t.asString()}` is not modeled",
                    t.range.orElse(null)
                )
            }

            is com.github.javaparser.ast.type.ClassOrInterfaceType,
            is com.github.javaparser.ast.type.WildcardType,
            is com.github.javaparser.ast.type.UnionType,
            is com.github.javaparser.ast.type.IntersectionType,
            -> SmtType.JAVA_OBJECT

            else -> throw UnsupportedFeatureException(
                "unsupported: quantifier binder type `${t.asString()}` is not modeled",
                t.range.orElse(null)
            )
        }
    }

    private fun promoteModelInt(e: SExpr): SExpr {
        val target = translator.getType(com.github.javaparser.resolution.types.ResolvedPrimitiveType.INT)
        if (e.smtType == target) return e
        return try {
            translator.convert(e, target)
        } catch (ex: Exception) {
            e
        }
    }

    override fun visit(n: NameExpr, arg: Any?): SExpr {
        val name = n.nameAsString
        bindings[name]?.let {
            return it
        }
        if (name == "\\result") {
            return env[RESULT] ?: term.symbol(RESULT)
        }
        if (name == "\\seq_empty") {
            seqState.ensureDeclared(smtLog)
            return JmlSeqState.empty()
        }
        env[name]?.let { return it }
        // bare field access of the enclosing class: when the identity-keyed field
        // map is live, a write through an alias of `this` (`Box b = this; b.value =
        // 5`) may have updated the field, so route through the this-read handler
        // (which prefers the map) instead of reading the flat constant directly.
        if (env["this.$name"] != null || oldEnv["this.$name"] != null) {
            val thisVal = env["this"] ?: oldEnv["this"]
            if (thisVal != null) {
                thisFieldRead(env, thisVal, name)?.let { return it }
            }
        }
        env["this.$name"]?.let { return it }
        oldEnv[name]?.let { return it }
        return unknownHandler(n)
    }

    override fun visit(n: FieldAccessExpr, arg: Any?): SExpr {
        // `Float.NaN`, `Double.POSITIVE_INFINITY`, `Integer.MAX_VALUE`, … are
        // compile-time constants of the language: emit their value instead of an
        // ill-sorted field read of a (non-existent) wrapper-class object.
        JavaConstants.resolve(n, translator)?.let { return it }
        if (n.scope is NameExpr) {
            val field = try {
                n.resolve() as? ResolvedFieldDeclaration
            } catch (e: Exception) {
                null
            }
            if (field != null && field.isStatic) {
                staticFieldHandler?.invoke(n, field)?.let { return it }
            }
        }
        val scope = n.scope.accept(this, arg)!!
        if (n.nameAsString == "length" && isSeq(scope)) return JmlSeqState.length(scope)
        if (n.nameAsString == "length") {
            return arrayLengthHandler(scope)
        }
        // concrete `this.f` reads go through the this-read handler against this
        // translator's own maps (so `\old(this.f)` sees the pre-state), preferring
        // the identity-keyed field map when it is live
        if (n.scope is ThisExpr) {
            val thisVal = env["this"] ?: oldEnv["this"]
            if (thisVal != null) {
                thisFieldRead(env, thisVal, n.nameAsString)?.let { return it }
            }
        }
        // arbitrary receiver `o.f`: delegate to the heap-selector model
        fieldAccessHandler(env, scope, n.nameAsString, n.scope.toString())?.let { return it }
        env[n.toString()]?.let { return it }
        if (n.scope is ThisExpr) {
            env["this.${n.nameAsString}"]?.let { return it }
        }
        return term.fieldAccess(null, SmtType.JAVA_OBJECT, n.nameAsString, scope)
    }

    override fun visit(n: ArrayAccessExpr, arg: Any?): SExpr {
        val array = n.name.accept(this, arg)!!
        val index = promoteModelInt(n.index.accept(this, arg)!!)
        if (isSeq(array)) return JmlSeqState.get(array, index)
        // The element sort must come from the array's declared sort: bit-vector
        // element in BOUNDED mode, `Int` in UNBOUNDED. Hardcoding `Int` would make
        // bounded-mode array reads ill-sorted against BV32 literals and arrays.
        val elementType = (array.smtType as? SmtType.Array)?.to ?: SmtType.INT
        // Carry the resolved element type so integer promotion can tell an
        // unsigned `char` (zero-extend) from a signed `byte`/`short`.
        val javaType = elementJavaType(n, array)
        return term.select(elementType, javaType, array, index)
    }

    /**
     * The Java type of an element read `n`. The node's own resolved type is the
     * element type, but a compound assignment normalizes to a binary expression
     * over a *cloned* [`ArrayAccessExpr`] that is detached from its compilation
     * unit, so resolution fails there. Fall back to the array term's declared
     * component type (the SSA variable keeps its declared Java type) and finally
     * to the syntactic array expression's declared type, so a `char[]` read still
     * zero-extends instead of being treated as a signed 16-bit value.
     */
    private fun elementJavaType(n: ArrayAccessExpr, array: SExpr): ResolvedType? =
        try {
            n.calculateResolvedType()
        } catch (e: Exception) {
            (array.javaType as? ResolvedArrayType)?.componentType
                ?: try {
                    (n.name.calculateResolvedType() as? ResolvedArrayType)?.componentType
                } catch (e2: Exception) {
                    null
                }
        }

    override fun visit(n: ArrayCreationExpr, arg: Any?): SExpr {
        val type = translator.getType(n.calculateResolvedType())
        val len = if (n.levels.isNotEmpty() && n.levels[0].dimension.isPresent) {
            promoteModelInt(n.levels[0].dimension.get().accept(this, arg)!!)
        } else {
            null
        }
        return createArray(n.calculateResolvedType(), type, len)
    }

    /** Declares a fresh anonymous array constant of [type]; optionally binds its length. */
    fun createArray(javaType: ResolvedType?, type: SmtType, length: SExpr?): SExpr {
        val name = "anon_array_${anonArrayCounter.getAndIncrement()}"
        smtLog.declareConst(name, type)
        val v = term.variable(type, javaType, name)
        if (length != null) smtLog.addAssert(equality(arrayLengthHandler(v), length))
        // P4.2: `new T[...]` never returns null (Java) — tie the fresh array to the
        // per-sort null-array constant so `== null` and deref nullchecks on it are
        // decided by the solver instead of staying open.
        if (type is SmtType.Array) {
            arrayNullTerm(v)?.let { nullArr -> smtLog.addAssert(term.not(equality(v, nullArr))) }
        }
        return v
    }

    override fun visit(n: MethodCallExpr, arg: Any?): SExpr {
        datatypeHandler?.invoke(n) { e -> e.accept(this, arg) }?.let { return it }
        if (n.nameAsString in JmlSeqState.FUNCTIONS) return seqFunction(n, arg)
        modelMethodLookup?.invoke(n)?.let { return expandModelMethod(n, it, arg) }
        // \old(x) (JML keyword spelling) or old(x): refer to the pre-state environment.
        // The JML keyword `\old` is lexed as the method name `\old`, whereas a literal
        // `old(...)` source call keeps the bare name; both must be recognized.
        if ((n.nameAsString == "old" || n.nameAsString == "\\old") && n.arguments.size == 1) {
            // Enclosing quantifier variables and pattern binders are not state: they
            // keep their binding inside `\old`, so they are overlaid on the pre-state.
            val scoped = localBinders + bindings
            val inner = derive(oldEnv + scoped, oldEnv + scoped, localBinders)
            return n.arguments[0].accept(inner, arg)!!
        }
        // \invariant_for(this) / \static_invariant_for(T.class): fold the class
        // invariants of the argument's type (JML's statically-visible set). The
        // keywords are lexed as `\`-prefixed names, so they arrive as method calls —
        // never as resolvable Java methods — and must be expanded here instead of
        // being routed to the call handler.
        val name = n.nameAsString
        if ((name == "\\invariant_for" || name == "\\static_invariant_for") && n.arguments.size == 1) {
            val a = n.arguments[0]
            val recv = if (a is ClassExpr) null else a.accept(this, arg)
            // a recognized `\invariant_for` never falls through to call handling:
            // an unresolved target folds to `true` (vacuously satisfiable)
            return invariantForHandler(recv, a, name == "\\static_invariant_for") ?: term.makeTrue()
        }
        pureCallHandler?.let { handler ->
            handler(n) { e -> e.accept(this, arg)!! }?.let { return it }
        }
        return withEnvBindings { callHandler(n) }
    }

    /** A `\lbl` / `\lblpos` / `\lblneg` label is transparent to verification: the
     *  clause is the wrapped expression. The label only names the conjunct (on
     *  failure it identifies the violated invariant clause). */
    override fun visit(n: JmlMatchExpr, arg: Any?): SExpr {
        matchHandler?.invoke(n) { body, binds -> withBindings(binds) { body.accept(this, arg) } }?.let {
            return it
        }
        throw UnsupportedFeatureException(
            "JML \\match requires a \\datatype declaration in the compilation unit",
            n.range.orElse(null),
        )
    }

    override fun visit(n: JmlLabelExpr, arg: Any?): SExpr = n.expression.accept(this, arg)!!

    companion object {
        const val RESULT = "\$result"
        const val RET = "\$ret"
        const val BREAK = "\$break_"
        const val CONTINUE = "\$continue_"
        /** thrown flag (abrupt exceptional completion) */
        const val EXC = "\$exc"
        /** the thrown exception object */
        const val EXCVAL = "\$excval"
        /** unique suffix for anonymous array constants. Standalone translators
         *  (tests, legacy callers) share this counter; the VCG passes a fresh
         *  per-verification counter instead so golden queries are reproducible. */
        private val anonCnt = java.util.concurrent.atomic.AtomicInteger()
    }
}

/**
 * Shared, per-query state for the JML `\sum` model: the recursive `jmlSum`
 * summation functions declared so far, keyed by the deterministic function name
 * derived from the array sort ([ExprTranslator.sumFunctionName]). Every
 * [ExprTranslator] of one verification shares a single instance so the
 * `define-fun-rec` declaration and its recurrence axiom are emitted exactly once
 * per query — redeclaring a function in SMT-LIB would be a hard error, and a
 * sum-manifested query must not duplicate axioms (goldens, solver effort).
 */
class JmlSumState {
    private val declared = HashSet<String>()

    fun contains(fnName: String): Boolean = fnName in declared

    fun declare(fnName: String) {
        declared.add(fnName)
    }
}
