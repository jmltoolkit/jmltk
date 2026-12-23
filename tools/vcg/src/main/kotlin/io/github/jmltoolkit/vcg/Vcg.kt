/* This file is part of jmltoolkit project - https://github.com/jmltoolkit
 * jmltk is licensed under the Lesser GNU General Public License Version 2 and Apache License
 * SPDX-License-Identifier: LGPL-3.0-or-later Apache-2.0
 */
package io.github.jmltoolkit.vcg

import com.github.javaparser.Range
import com.github.javaparser.ast.CompilationUnit
import com.github.javaparser.ast.Modifier
import com.github.javaparser.ast.Node
import com.github.javaparser.ast.NodeList
import com.github.javaparser.ast.body.CallableDeclaration
import com.github.javaparser.ast.body.ClassOrInterfaceDeclaration
import com.github.javaparser.ast.body.ConstructorDeclaration
import com.github.javaparser.ast.body.EnumDeclaration
import com.github.javaparser.ast.body.FieldDeclaration
import com.github.javaparser.ast.jml.type.JmlLogicType
import com.github.javaparser.ast.body.InitializerDeclaration
import com.github.javaparser.ast.body.MethodDeclaration
import com.github.javaparser.ast.body.Parameter
import com.github.javaparser.ast.body.TypeDeclaration
import com.github.javaparser.ast.body.VariableDeclarator
import com.github.javaparser.ast.expr.ArrayAccessExpr
import com.github.javaparser.ast.expr.ArrayCreationExpr
import com.github.javaparser.ast.expr.ArrayInitializerExpr
import com.github.javaparser.ast.expr.AssignExpr
import com.github.javaparser.ast.expr.BinaryExpr
import com.github.javaparser.ast.expr.BooleanLiteralExpr
import com.github.javaparser.ast.expr.CastExpr
import com.github.javaparser.ast.expr.CharLiteralExpr
import com.github.javaparser.ast.expr.ClassExpr
import com.github.javaparser.ast.expr.ConditionalExpr
import com.github.javaparser.ast.expr.EnclosedExpr
import com.github.javaparser.ast.expr.Expression
import com.github.javaparser.ast.expr.FieldAccessExpr
import com.github.javaparser.ast.expr.IntegerLiteralExpr
import com.github.javaparser.ast.expr.LambdaExpr
import com.github.javaparser.ast.expr.LiteralExpr
import com.github.javaparser.ast.expr.LongLiteralExpr
import com.github.javaparser.ast.expr.MethodCallExpr
import com.github.javaparser.ast.expr.MethodReferenceExpr
import com.github.javaparser.ast.expr.NameExpr
import com.github.javaparser.ast.expr.NullLiteralExpr
import com.github.javaparser.ast.expr.ObjectCreationExpr
import com.github.javaparser.ast.expr.StringLiteralExpr
import com.github.javaparser.ast.expr.SuperExpr
import com.github.javaparser.ast.expr.TextBlockLiteralExpr
import com.github.javaparser.ast.expr.ThisExpr
import com.github.javaparser.ast.expr.UnaryExpr
import com.github.javaparser.ast.expr.VariableDeclarationExpr
import com.github.javaparser.ast.jml.NodeWithContracts
import com.github.javaparser.ast.jml.clauses.JmlBehaviorKeyword
import com.github.javaparser.ast.jml.clauses.JmlClauseKeyword
import com.github.javaparser.ast.jml.clauses.JmlContract
import com.github.javaparser.ast.jml.clauses.JmlLabeledClause
import com.github.javaparser.ast.jml.clauses.JmlMultiExprClause
import com.github.javaparser.ast.jml.clauses.JmlSignalsClause
import com.github.javaparser.ast.jml.clauses.JmlSignalsOnlyClause
import com.github.javaparser.ast.jml.clauses.JmlSimpleExprClause
import com.github.javaparser.ast.jml.expr.JmlExpression
import com.github.javaparser.ast.jml.expr.JmlQuantifiedExpr
import com.github.javaparser.ast.jml.expr.JmlQuantifiedExpr.JmlDefaultBinder
import com.github.javaparser.ast.jml.expr.JmlQuantifiedVariable
import com.github.javaparser.ast.jml.stmt.JmlRefiningStmt
import com.github.javaparser.ast.stmt.BlockStmt
import com.github.javaparser.ast.stmt.DoStmt
import com.github.javaparser.ast.stmt.ForEachStmt
import com.github.javaparser.ast.stmt.ForStmt
import com.github.javaparser.ast.stmt.TryStmt
import com.github.javaparser.ast.stmt.ThrowStmt
import com.github.javaparser.ast.stmt.WhileStmt
import com.github.javaparser.ast.type.ArrayType
import com.github.javaparser.ast.type.ClassOrInterfaceType
import com.github.javaparser.ast.type.Type
import com.github.javaparser.ast.type.UnionType
import com.github.javaparser.ast.type.VarType
import com.github.javaparser.jml.datatype.JmlDatatypeIndex
import com.github.javaparser.resolution.declarations.ResolvedFieldDeclaration
import com.github.javaparser.resolution.declarations.ResolvedTypeDeclaration
import com.github.javaparser.resolution.types.ResolvedArrayType
import com.github.javaparser.resolution.types.ResolvedPrimitiveType
import com.github.javaparser.resolution.types.ResolvedReferenceType
import com.github.javaparser.resolution.types.ResolvedType
import io.github.jmltoolkit.smt.ArithmeticTranslator
import io.github.jmltoolkit.smt.BitVectorArithmeticTranslator
import io.github.jmltoolkit.smt.IntArithmeticTranslator
import io.github.jmltoolkit.smt.SmtQuery
import io.github.jmltoolkit.smt.SmtTermFactory
import io.github.jmltoolkit.smt.SmtTermFactory.equality
import io.github.jmltoolkit.smt.model.SAtom
import io.github.jmltoolkit.smt.model.SExpr
import io.github.jmltoolkit.smt.model.SList
import io.github.jmltoolkit.smt.model.SmtType
import java.math.BigInteger
import io.github.jmltoolkit.utils.JMLUtils
import io.github.jmltoolkit.vcg.ir.NfArray
import io.github.jmltoolkit.vcg.ir.NfAssert
import io.github.jmltoolkit.vcg.ir.NfAssign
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
import io.github.jmltoolkit.vcg.ir.NfSwitch
import io.github.jmltoolkit.vcg.ir.NfSwitchCase
import io.github.jmltoolkit.vcg.ir.NfThrow
import io.github.jmltoolkit.vcg.ir.NfTryCatch
import io.github.jmltoolkit.vcg.ir.NfCatchClause
import io.github.jmltoolkit.vcg.ir.withOrigin

/**
 * Verification condition generator for Java + JML based on strongest postconditions
 * over an SSA-style normal form (see [Normalizer] and [io.github.jmltoolkit.vcg.ir]).
 *
 * The generator takes
 *  * a [VcgContext] (the method/constructor to verify with its [JmlContract] and class members),
 *  * [VcgOptions] (bounded/unbounded mode, loop and call handling)
 * and produces a [VcgResult], i.e. an [SmtQuery] with one check-sat block per
 * verification condition. A condition is proven iff the solver answers `unsat`.
 */
class Vcg(private val ctx: VcgContext, private val options: VcgOptions) {
    private val term = SmtTermFactory
    val query = SmtQuery()
    val translator: ArithmeticTranslator =
        if (options.mode == VerificationMode.UNBOUNDED) {
            IntArithmeticTranslator(query)
        } else {
            BitVectorArithmeticTranslator(query)
        }

    /** A direct heap write observed while executing the verified method's body.
     *
     *  Only *direct* writes are recorded: field stores (`this.f`, `o.f`, static
     *  fields) and array element stores (`a[i] = v`). Local-variable writes are
     *  not heap writes and are ignored, and writes performed by a called method
     *  are out of scope (the callee's own frame or the call-site havoc models
     *  them). [guard] is the execution guard of the store (plus the recording
     *  premise when the write is observed while proving a loop invariant), so a
     *  write on a dead path is vacuous. [index] is the translated index of an
     *  array element store, `null` for field stores. */
    private data class HeapWrite(
        val key: String,
        val isArray: Boolean,
        val index: SExpr?,
        val guard: SExpr,
        val node: Node?,
        /** The written array was allocated by the verified body itself: JML frames
         *  never restrict writes to fresh objects. */
        val fresh: SExpr? = null,
        /** A callee frame of `\everything` (or no assignable clause): any heap
         *  location may be written, so only a caller `\everything` frame covers it. */
        val everything: Boolean = false,
    )

    /** Reference identities of the arrays the verified body allocated so far. */
    private val allocatedArrayRefs = mutableListOf<SExpr>()

    /** Direct heap writes collected by [execAssign] while [trackHeapWrites] is
     *  on (i.e. while the verified method's *body* runs, not its instance
     *  initializers or inlined callee bodies). */
    private val heapWrites = mutableListOf<HeapWrite>()

    /** Whether [execAssign] should append to [heapWrites]. */
    private var trackHeapWrites = false

    /** Key-remapping frames for inlined callees: each mapper translates callee
     *  environment keys (`this.f`, parameter aliases, array parameters) to the
     *  caller's location keys before a heap write is recorded. */
    private val heapKeyMappers = ArrayList<(String) -> String?>()

    /** SSA environment: location key -> current symbol. */
    private var env = LinkedHashMap<String, SExpr>()
    /** Parameters and locally declared variables currently in scope. A bare name in
     *  this set always denotes its local slot, never a field of the enclosing class
     *  (`this.<name>`), even when both share a spelling. */
    private val declaredLocals = HashSet<String>()
    private val envTypes = HashMap<String, SmtType>()
    private val envJavaTypes = HashMap<String, ResolvedType?>()
    private val oldEnv = HashMap<String, SExpr>()
    private val versions = HashMap<String, Int>()
    /** The declared base (un-versioned) constant per identity-keyed field map, so a
     *  map first touched inside a branch environment (a catch body) can be
     *  re-registered later without declaring a duplicate SMT constant. */
    private val fieldMapBase = HashMap<String, SExpr>()
    private val obligations = mutableListOf<VerificationCondition>()
    private var uid = 0
    private var inlineDepth = 0

    /** Encoder for `\datatype` declarations, when the compilation unit has any. */
    private var datatypeEncoder: DatatypeEncoder? = null

    /** Qualified type names whose `T`-sort constant has been declared (mirrors the
     *  hierarchy declared in [setupTypeHierarchy]; extended lazily for library types). */
    private val declaredTypeSorts = LinkedHashSet<String>()
    /** Shared string-literal allocator: contract and body paths emit the same
     *  declared `strlit_N` constant for an equal decoded literal value. */
    private val stringLiteralAllocator: StringLiteralAllocator by lazy {
        StringLiteralAllocator(query, translator) { v, value -> bindStringLiteral(v, value) }
    }
    private var stringLengthDeclared = false
    /** Pattern-binding names currently installed as a transient environment overlay by
     *  `ExprTranslator.withEnvBindings`. Callee views strip them: a callee field may
     *  share a caller pattern binding's name and must keep its own value. */
    private val patternOverlayKeys = HashSet<String>()
    /** `stringLength` is non-negative on every reference (Java `String.length()`
     *  >= 0); asserted once per query so the slice functions can never derive a
     *  negative runtime length (which let model-based instantiation synthesize
     *  degenerate empty/negative-length strings and contradict the search axioms). */
    private var stringNonnegDeclared = false
    /** Declared P4.3 string-model functions (`strval`/`steq`/`strcat`/`strindex`). */
    private val stringFunsDeclared = HashSet<String>()
    /** Model operations whose axioms are already in the query; declared lazily
     *  per operation so a charAt-only query never pays for the steq/strcat/
     *  strindex axioms (which would bloat every solver run). */
    private val stringAxiomsDeclared = HashSet<String>()

    /** JML `\sum` model state: recursive `jmlSum` declarations emitted so far.
     *  Shared by every [ExprTranslator] of this verification (clauses are
     *  translated by fresh translators) so the `define-fun-rec` + recurrence
     *  axiom appear at most once per query. */
    private val sumState = JmlSumState()

    /** Per-query state of the `\seq` model, shared by every translator. */
    private val seqState = JmlSeqState()

    /**
     * The enclosing type's JML ghost fields (`//@ ghost \seq elems;`). They are
     * instance or static state like Java fields, but `TypeDeclaration.getFields()`
     * does not return them and the symbol solver cannot resolve their logic types.
     * They are modeled by flat per-path slots only (never the identity-keyed field
     * maps), so they are read and written through `this` alone.
     */
    private val ghostFields: List<FieldDeclaration> by lazy {
        fieldsWithGhosts(ctx.enclosingType).drop(ctx.enclosingType.fields.size)
    }

    /** SMT sorts of the ghost fields, by name. */
    private val ghostFieldSorts: Map<String, SmtType> by lazy {
        ghostFields.flatMap { f -> f.variables.map { v -> v.nameAsString to logicSort(v.type, v) } }.toMap()
    }

    /** `strContent : U -> (Seq Int)` declared once — the native content view
     *  behind the U-mode string model (declared, never axiomatized). */
    private var stringContentDeclared = false

    /** Per-verification counter for the U-mode model's fresh string-result
     *  references: `concat`/`substring` results are fresh constants whose content
     *  is bound by a ground equality, the replacement for the quantified
     *  `strcat`/`strsub`/`strsub2` wrapper axioms — any quantified string axiom
     *  makes even trivial satisfiability checks churn, since MBQI must satisfy it
     *  while constructing models. Fresh per [Vcg] instance so identical inputs
     *  produce identical queries while names stay unique within the query. */
    private val anonStringCounter = java.util.concurrent.atomic.AtomicInteger()

    /**
     * Human-readable prefix shared by all verification-condition ids, e.g.
     * `org.example.Counter#increment(int)` (constructors use `init`). The id of a
     * single condition is `<prefix>#<kind>-<n>@<line>:<column>`.
     */
    private val vcPrefix: String by lazy {
        val classPart = try {
            ctx.enclosingType.resolve().qualifiedName
        } catch (e: Exception) {
            ctx.enclosingType.fullyQualifiedName.orElse(ctx.enclosingType.nameAsString)
        }
        val callablePart = when (val c = ctx.callable) {
            is ConstructorDeclaration -> "init"
            else -> c.nameAsString
        }
        val params = ctx.callable.parameters.joinToString(",") { p ->
            try {
                p.type.resolve().describe()
            } catch (e: Exception) {
                p.type.toString()
            }
        }
        "$classPart#$callablePart($params)"
    }

    /** Recording mode: assertions are collected into a local formula, not the query. */
    private class Recording(val premise: SExpr) {
        val conjuncts = mutableListOf<SExpr>()
    }

    private sealed class Mode {
        object Real : Mode()
        data class Record(val rec: Recording) : Mode()
    }

    //endregion
    //region unsupported-construct diagnostics (P3.2)

    /** JML keywords the VCG understands. Any other `\name` (in an expression or
     *  a contract clause) aborts generation with a structured diagnostic — see
     *  [validateSupported]. Keywords that arrive as quantifier/label binders
     *  (`\forall`, `\exists`, `\lbl`, …) are separate AST node kinds; only
     *  `\forall`, `\exists`, `\sum` and `\seq_def` are modeled as binders (other
     *  binder kinds like `\num_of` are rejected by [checkSupported]). `\index` is the KeY loop-index
     *  keyword — bound to the desugared `$idxN` variable of a `foreach` loop by
     *  [invariantLoop]; `\strictly_nothing` is accepted in `assignable` clauses
     *  (see the assignable-frame handling in [checkAssignable] and
     *  [havocCalleeAssignable]).
     */
    private val SUPPORTED_JML_KEYWORDS =
        setOf(
            "\\result", "\\old",
            "\\invariant_for", "\\static_invariant_for",
            "\\everything", "\\nothing", "\\strictly_nothing",
            "\\index",
        ) + JmlSeqState.FUNCTIONS + JmlSeqState.CONSTANTS

    /**
     * Aborts generation on constructs the VCG cannot model (P3.2). Runs at
     * [verify] entry — before any query work — so failures are fast,
     * deterministic and carry the exact source range of the first offending
     * construct:
     *  - lambdas, method references and anonymous classes,
     *  - Java `assert` statements (the supported form is a JML `//@ assert`),
     *  - `switch` expressions/statements with unsupported label or arm shapes
     *    (constant arrow/colon arms and pattern switches over resolved types are
     *    modeled),
     *  - JML keywords outside the supported set (`\fresh`, `\reach`, `\TYPE`,
     *    … — without this they were silently mis-modeled or failed later with
     *    an unrelated resolver error),
     *  - generalized/numeric quantifier binders (`\num_of`, `\product`, `\min`,
     *    … — only `\forall`/`\exists`/`\sum`/`\seq_def` are modeled; everything
     *    else used to be silently encoded as a universal quantifier),
     *  - floating-point *literals* and types are supported as IEEE-754
     *    binary32/binary64 (see `tools/vcg/README.md`); only the constructs listed
     *    there as residual limits (boxed `Float`/`Double`, FP in the string model)
     *    stay unmodeled,
     *  - boxed primitive types (`Integer`, `Boolean`, … in parameters, returns,
     *    locals, casts and enclosing fields — auto- (un-)boxing is not modeled),
     *  - `var` local variable declarations (type inference is not modeled) and
     *    generic type variables in the verified callable or its enclosing type
     *    (VCG type arguments are erased to the reference sort),
     *  - enumerations (verification would need an ordinal/constant model),
     *  - try-with-resources (`Normalizer` models only try/catch/finally),
     *  - for-each over a non-array `Iterable`/collection operand (only array
     *    for-each has a normal-form desugaring).
     */
    private fun validateSupported() {
        rejectBoxedTypes()
        rejectGenericTypeVariables()
        rejectEnumMember(ctx.callable)
        // Class initialization is not modeled: a non-empty static initializer
        // block may write mutable static state or call methods. Its effects are
        // neither executed at callable entry (the state may already differ) nor
        // assumed, so reject the enclosing type's callables loudly instead of
        // silently dropping the block.
        rejectUnsupportedStaticInitializers()
        rejectUnsupported(ctx.callable)
        rejectReservedIdentifiers()
        // Constructor initializers are executed by `runInstanceInitializers`, so
        // their bodies and field-initializer expressions must go through the same
        // supported-construct gate as the constructor body itself.
        initializerScopes().forEach { rejectUnsupported(it) }
        // JML contract clauses are walked explicitly so a detached or
        // re-parented callable still gets its `\fresh`/`\reach` diagnostics.
        ctx.contracts.forEach { rejectUnsupported(it) }
    }

    /** User identifiers starting with `$` share the reserved internal name space
     *  (`$result`, `$ret`, `$exc`, `$tN`, `$havocN`, …): reject them loudly instead
     *  of silently colliding with an internal SMT constant. */
    private fun rejectReservedIdentifiers() {
        fun check(name: String, range: com.github.javaparser.Range?) {
            if (name.startsWith("$")) {
                throw UnsupportedFeatureException(
                    "unsupported: Java identifier `$name` uses the reserved internal `$` prefix",
                    range
                )
            }
        }
        for (p in ctx.callable.parameters) check(p.nameAsString, p.range.orElse(null))
        for (field in fieldsWithGhosts(ctx.enclosingType)) {
            for (v in field.variables) check(v.nameAsString, v.range.orElse(null))
        }
        ctx.callable.findAll(com.github.javaparser.ast.body.VariableDeclarator::class.java).forEach {
            check(it.nameAsString, it.range.orElse(null))
        }
        // Only source-attributed name uses: synthesized normalization temps (`$obj0`,
        // `$pat0`, …) also live below the callable after a first verification run
        // and are not user identifiers.
        ctx.callable.findAll(com.github.javaparser.ast.expr.NameExpr::class.java).forEach {
            if (it.range.isPresent) check(it.nameAsString, it.range.get())
        }
        ctx.contracts.forEach { contract ->
            contract.findAll(com.github.javaparser.ast.expr.NameExpr::class.java).forEach {
                if (it.range.isPresent) check(it.nameAsString, it.range.get())
            }
        }
    }

    /**
     * Rejects members of an enum declaration: verification would need an
     * ordinal/constant model. Shared by the verified callable and — since an
     * [CallStrategy.INLINE] call splices the callee body into the caller — the
     * inlined callee, which may be declared in an enum even when the caller is not.
     */
    private fun rejectEnumMember(node: Node) {
        node.findAncestor(EnumDeclaration::class.java).ifPresent { enumDecl ->
            throw UnsupportedFeatureException(
                "unsupported: enum types (verifying members of ${enumDecl.nameAsString})",
                enumDecl.range.orElse(null)
            )
        }
    }

    /**
     * Rejects non-empty `static { ... }` initializer blocks of the enclosing
     * type. Class initialization is not modeled: such a block may write mutable
     * static fields or call methods, and its effects are neither executed at
     * callable entry (the field may already hold a later value) nor assumed as a
     * postcondition. The block is not executed — assuming its values would be
     * unsound — and verification of every callable of the class aborts with the
     * block's source range. Empty blocks have no effect and are allowed;
     * non-constant static field initializers stay unmodeled (a sound
     * over-approximation, see `tools/vcg/README.md`).
     */
    private fun rejectUnsupportedStaticInitializers() {
        val block = ctx.enclosingType.members
            .filterIsInstance<InitializerDeclaration>()
            .firstOrNull { it.isStatic && it.body.statements.isNotEmpty() }
            ?: return
        throw UnsupportedFeatureException(
            "unsupported: static initializer block; class initialization is not " +
                "modeled, so the block's effects are neither executed at entry nor " +
                "assumed (a mutable static field may have been modified earlier)",
            block.range.orElse(null)
        )
    }

    /**
     * Rejects boxed primitive types (`Integer`, `Boolean`, `Long`, …) in the
     * verified callable's signature and in the enclosing type. The VCG has no
     * auto-boxing/unboxing model: a boxed value is a reference whose conversion
     * to/from its primitive would be silently ignored, so later arithmetic or
     * comparison fails with an unrelated `Could not handle types` or — worse — is
     * mis-modeled. Parameters and the return type belong to the callable subtree;
     * locals and casts are checked by [rejectUnsupported] (which also covers an
     * inlined callee body); fields are siblings of the callable and need this
     * dedicated walk, mirroring [rejectFloatDoubleFields]. Ordinary reference
     * types (`String`, user classes, `List<String>`, …) are untouched.
     */
    private fun rejectBoxedTypes() {
        rejectBoxedSignature(ctx.callable)
        for (field in ctx.enclosingType.fields) {
            for (variable in field.variables) {
                val declared = resolveType(variable.type) ?: continue
                rejectBoxed(declared, variable.range.orElse(field.range.orElse(null)))
            }
        }
    }

    /** Rejects a boxed parameter or return type of [callable] (shared with an
     *  inlined callee, whose signature is spliced into the caller's query). */
    private fun rejectBoxedSignature(callable: CallableDeclaration<*>) {
        if (callable is MethodDeclaration) {
            val returnType = resolveType(callable.type)
            if (returnType != null) {
                rejectBoxed(returnType, callable.type.range.orElse(callable.range.orElse(null)))
            }
        }
        for (parameter in callable.parameters) {
            val type = resolveType(parameter.type) ?: continue
            rejectBoxed(type, parameter.type.range.orElse(parameter.range.orElse(null)))
        }
    }

    /**
     * Throws the uniform structured diagnostic when [type] — or the element type
     * of an array of it, since `Integer[]` still stores boxed elements — is a
     * boxed primitive type (see [isBoxedType]). [range] should be the offending
     * declaration's source range.
     */
    private fun rejectBoxed(type: ResolvedType, range: Range?) {
        var element = type
        while (element.isArray) element = element.asArrayType().componentType
        if (!isBoxedType(element)) return
        throw UnsupportedFeatureException(
            "unsupported: boxed type '${describeType(element)}' (auto-boxing/unboxing is not modeled)",
            range
        )
    }

    /**
     * Rejects generic type variables in positions the generator would otherwise
     * erase to the reference sort (or fall back to `int`): parameters, return
     * type and locals of the verified callable, plus fields of the enclosing
     * type. A *use* of a type variable (`T x`, `T value`, `T m()`) resolves to a
     * `ResolvedTypeVariable`; ordinary parameterized reference types such as
     * `List<String>` resolve to a `ResolvedReferenceType` and stay supported.
     * Class- and method-level type-parameter *declarations* without a use in
     * those positions are not rejected.
     */
    private fun rejectGenericTypeVariables() {
        for (parameter in ctx.callable.parameters) {
            rejectGenericTypeVariable(parameter.type, parameter.range.orElse(null))
        }
        (ctx.callable as? MethodDeclaration)?.let { method ->
            rejectGenericTypeVariable(method.type, method.type.range.orElse(method.range.orElse(null)))
        }
        for (declaration in ctx.callable.findAll(VariableDeclarationExpr::class.java)) {
            for (variable in declaration.variables) {
                rejectGenericTypeVariable(variable.type, variable.range.orElse(declaration.range.orElse(null)))
            }
        }
        for (field in ctx.enclosingType.fields) {
            for (variable in field.variables) {
                rejectGenericTypeVariable(variable.type, field.range.orElse(variable.range.orElse(null)))
            }
        }
    }

    /**
     * Rejects [type] when it resolves to a type variable. Unresolvable types are
     * left to the existing `safeType` fallback: only a *resolved* type variable
     * proves that the declared type is generic, so a resolution failure must not
     * turn into a rejection here.
     */
    private fun rejectGenericTypeVariable(type: Type, range: com.github.javaparser.Range?) {
        val resolved = tryResolve(type) ?: return
        if (!resolved.isTypeVariable) return
        val name = type.asString()
        throw UnsupportedFeatureException(
            "unsupported: generic type variable '$name' (type arguments are erased in the VCG)",
            range
        )
    }

    /**
     * Rejects `var` local variable declarations: type inference is not modeled,
     * so the declared type would otherwise fail to resolve and fall back to the
     * mode's `int` sort. Scoped to Java locals (`VariableDeclarationExpr`), so
     * `var` in JML quantifier binders and record patterns is unaffected.
     */
    private fun rejectVarLocals(root: Node) {
        for (declaration in root.findAll(VariableDeclarationExpr::class.java)) {
            for (variable in declaration.variables) {
                if (variable.type is VarType) {
                    throw UnsupportedFeatureException(
                        "unsupported: var local variable (type inference is not modeled)",
                        variable.range.orElse(declaration.range.orElse(null))
                    )
                }
            }
        }
    }

    /**
     * Runs the pre-query P3.2 checks on [root] and everything below it: block
     * contracts are rejected explicitly, then [checkSupported] rejects the
     * remaining unsupported constructs. Used for the verified callable, its
     * contract clauses, and — since an [CallStrategy.INLINE] call splices the
     * callee body into the caller — the inlined callee body.
     */
    private fun rejectUnsupported(root: Node) {
        rejectVarLocals(root)
        // Any root-scoped rejection added by another change (e.g. the
        // try-with-resources/TryStmt gate in #141) must live here rather than only
        // in validateSupported, otherwise inlined callee bodies bypass it.
        // Block contracts (`/*@ requires ..; ensures ..; @*/` attached to a plain
        // statement block) parse and attach to the BlockStmt, but the engine has
        // no model for them: without this check they would be *silently dropped*,
        // i.e. the block's requires/ensures/breaks/continues/returns would never
        // produce obligations. Reject loudly instead (P3.2), before the generic
        // clause walk reports confusing `\before`-style keyword diagnostics.
        root.findAll(BlockStmt::class.java).firstOrNull { it.contracts.isNotEmpty() }?.let { block ->
            throw UnsupportedFeatureException(
                "unsupported: block contracts (contracts attached to a statement block) " +
                    "are not modeled; use method contracts, loop contracts or JML " +
                    "assert/assume statements instead",
                block.range.orElse(null)
            )
        }
        // Try-with-resources: the normal form models only try/catch/finally
        // (`Normalizer.normalizeTry` never reads `resources`), so a resource
        // header would be silently dropped together with its implicit close().
        // Reject loudly instead (P3.2). This is root-scoped so it also covers an
        // inlined callee body, not only the verified callable.
        root.findAll(TryStmt::class.java).firstOrNull { it.resources.isNotEmpty() }?.let { tryStmt ->
            throw UnsupportedFeatureException(
                "unsupported: try-with-resources (`try (R r = ...)`) is not modeled; " +
                    "use an explicit local variable and try/finally with close()",
                tryStmt.range.orElse(null)
            )
        }
        // Run the generic gate before the boxed-local/cast walk: a non-array
        // for-each over an `Iterable<Integer>` has an `Integer` loop variable,
        // but the *construct* (for-each) is the actionable diagnostic, not the
        // boxed element type.
        checkSupported(root)
        // Boxed primitive types have no auto- (un-)boxing model (see
        // rejectBoxedTypes). Locals/casts are root-scoped so an inlined callee
        // body gets the same diagnostic; a boxed type that only appears as a
        // method-call result (e.g. `Integer.valueOf(1)`) is a residual limitation
        // and may still fail later.
        root.findAll(VariableDeclarator::class.java).forEach { variable ->
            resolveType(variable.type)?.let { type ->
                rejectBoxed(type, variable.range.orElse(variable.type.range.orElse(null)))
            }
        }
        root.findAll(CastExpr::class.java).forEach { cast ->
            resolveType(cast.type)?.let { type ->
                rejectBoxed(type, cast.type.range.orElse(cast.range.orElse(null)))
            }
        }
        rejectUnsupportedContractClauses(root)
        validateRefiningBlocks(root)
    }

    /**
     * Rejects `diverges`/`accessible` clause shapes the engine cannot honor. Both
     * keywords parse into [JmlMultiExprClause]s that were previously never
     * inspected, i.e. silently dropped. The harmless forms are accepted as no-ops:
     * `diverges true` ("may diverge" — no termination obligation) and
     * `accessible \everything` (no read restriction). Any other shape needs
     * reasoning the VCG does not implement — termination for `diverges`, read
     * frames for `accessible` — so it is rejected with the clause's source range.
     */
    private fun rejectUnsupportedContractClauses(root: Node) {
        val contracts = LinkedHashSet<JmlContract>()
        contracts += root.findAll(JmlContract::class.java)
        // JML loop contracts are kept off the parent's child list (only the loop
        // statement itself is a child), so every contract-bearing node is
        // collected explicitly — the same walk as hasSumInScope. Loop contracts
        // are tracked separately: they may only carry the clause kinds the loop
        // encoding actually models, while method contracts keep their
        // requires/ensures/signals clauses.
        val loopContracts = LinkedHashSet<JmlContract>()
        for (node in root.findAll(Node::class.java)) {
            if (isLoopNode(node)) {
                val clauses = (node as NodeWithContracts<*>).contracts
                JMLUtils.unroll(clauses)
                loopContracts += clauses
                contracts += clauses
            }
        }
        contracts += root.findAll(Node::class.java)
            .filterIsInstance<NodeWithContracts<*>>()
            .filter { !isLoopNode(it) }
            .flatMap { it.contracts }
        for (contract in contracts) {
            for (clause in contract.clauses) {
                if (clause !is JmlMultiExprClause) continue
                when (clause.kind.value) {
                    JmlClauseKeyword.DIVERGES, JmlClauseKeyword.DIVERGES_REDUNDANTLY ->
                        if (!isDivergesTrue(clause)) {
                            throw UnsupportedFeatureException(
                                "unsupported: diverges clause (termination is not modeled; " +
                                    "only `diverges true` is accepted)",
                                clause.range.orElse(null)
                            )
                        }

                    JmlClauseKeyword.ACCESSIBLE ->
                        if (!isAccessibleEverything(clause)) {
                            throw UnsupportedFeatureException(
                                "unsupported: accessible clause (read frames are not modeled; " +
                                    "only `accessible \\everything` is accepted)",
                                clause.range.orElse(null)
                            )
                        }

                    else -> {}
                }
            }
        }
        for (contract in loopContracts) {
            for (clause in contract.clauses) {
                if (!isModeledLoopClause(clause.kind.value)) {
                    throw UnsupportedFeatureException(
                        "unsupported: loop contract clause `${clause.kind.value.jmlSymbol}` is " +
                            "not modeled; a loop contract supports assignable/modifies, " +
                            "loop_invariant/maintaining, decreases/decreasing, breaks, " +
                            "continues and returns (diverges true / accessible " +
                            "\\\\everything are accepted as no-ops)",
                        clause.range.orElse(null)
                    )
                }
            }
        }
    }

    /** Whether [node] carries a JML loop contract (the loop statement kinds). */
    private fun isLoopNode(node: Any?): Boolean =
        node is WhileStmt || node is ForStmt || node is DoStmt || node is ForEachStmt

    /** The loop-contract clause kinds the [invariantLoop] encoding models.
     *  `returns` is modeled at an in-loop `return` (see [LoopFrame.returns]);
     *  `diverges true`/`accessible \everything` are accepted as no-ops. */
    private fun isModeledLoopClause(kind: JmlClauseKeyword): Boolean =
        kind in ASSIGNABLE || kind in LOOP_INVARIANTS || kind in LOOP_VARIANTS ||
            kind in BREAKS || kind in CONTINUES || kind in RETURNS ||
            kind == JmlClauseKeyword.DIVERGES || kind == JmlClauseKeyword.DIVERGES_REDUNDANTLY ||
            kind == JmlClauseKeyword.ACCESSIBLE

    /** `diverges true` only: exactly one literal `true` (and the same for
     *  `diverges_redundantly true`). */
    private fun isDivergesTrue(clause: JmlMultiExprClause): Boolean =
        clause.expressions.size == 1 &&
            (clause.expressions.single() as? BooleanLiteralExpr)?.value == true

    /** `accessible \everything` only: exactly one `\everything` name. */
    private fun isAccessibleEverything(clause: JmlMultiExprClause): Boolean =
        clause.expressions.size == 1 &&
            (clause.expressions.single() as? NameExpr)?.nameAsString == "\\everything"

    /** The instance initializer bodies and field-initializer expressions that
     *  `runInstanceInitializers` executes for a constructor. They are siblings of
     *  the callable, not part of its AST subtree, so [validateSupported] must walk
     *  them explicitly; otherwise a lambda or a JML keyword inside an initializer
     *  would bypass the P3.2 diagnostics and fail with an unrelated NPE/resolver
     *  error. Empty for methods. Keep the member walk in sync with
     *  [runInstanceInitializers]. */
    private fun initializerScopes(): List<Node> {
        if (ctx.callable !is ConstructorDeclaration) return emptyList()
        return ctx.enclosingType.members.flatMap { member ->
            when (member) {
                is InitializerDeclaration ->
                    if (member.isStatic) emptyList() else listOf(member.body)

                is FieldDeclaration ->
                    if (member.isStatic) {
                        emptyList()
                    } else {
                        member.variables.mapNotNull { it.initializer.orElse(null) }
                    }

                else -> emptyList()
            }
        }
    }

    private fun validateRefiningBlocks(root: Node = ctx.callable) {
        for (region in root.findAll(JmlRefiningStmt::class.java)) {
            for (contract in region.contracts) {
                contract.behavior.ifPresent { behavior ->
                    if (behavior.value != JmlBehaviorKeyword.NONE) {
                        throw UnsupportedFeatureException(
                            "unsupported: refining behaviour `${behavior.value}`; " +
                                "only plain refining contracts with requires/ensures are modelled",
                            behavior.range.orElse(null)
                        )
                    }
                }
                if (contract.subContracts.isNotEmpty()) {
                    throw UnsupportedFeatureException(
                        "unsupported: nested contracts inside a refining block",
                        contract.subContracts[0].range.orElse(null)
                    )
                }
                for (clause in contract.clauses) {
                    val supported = when (clause) {
                        is JmlSimpleExprClause -> clause.kind.value in REQUIRES || clause.kind.value in ENSURES
                        is JmlMultiExprClause -> clause.kind.value in REQUIRES || clause.kind.value in ENSURES
                        is JmlLabeledClause -> clause.kind.value in REQUIRES || clause.kind.value in ENSURES
                        else -> false
                    }
                    if (!supported) {
                        throw UnsupportedFeatureException(
                            "unsupported: refining clause `${clause.kind.value.jmlSymbol}`; " +
                                "only requires/ensures clauses are modelled",
                            clause.range.orElse(null)
                        )
                    }
                    val forbidden =
                        clause.findAll(MethodCallExpr::class.java)
                            .map { it.nameAsString }
                            .firstOrNull { it == "\\old" || it == "\\result" }
                            ?: clause.findAll(NameExpr::class.java)
                                .map { it.nameAsString }
                                .firstOrNull { it == "\\old" || it == "\\result" }
                    if (forbidden != null) {
                        throw UnsupportedFeatureException(
                            "unsupported: `$forbidden` in a refining clause; " +
                                "refining contracts are evaluated at the block boundary " +
                                "(no method-entry snapshot is modelled)",
                            clause.range.orElse(null)
                        )
                    }
                }
            }
        }
    }

    private fun checkSupported(node: Node) {
        val what: String? = when (node) {
            is ForEachStmt ->
                if (isArrayForEach(node.iterable)) {
                    null
                } else {
                    // The normal form desugars only array for-each
                    // (`for (T x : arr)` → an index loop over `arr.length`/`arr[i]`).
                    // An `Iterable`/collection operand would be mis-desugared into
                    // non-existent `length`/`[]` members, and iteration through
                    // `iterator()`/`hasNext()`/`next()` is not modeled (library
                    // calls with mutable cursor state).
                    "for-each over a non-array iterable (`Iterable`/`Collection`/`List`/`Set`):" +
                        " only array for-each is modeled" +
                        " (iteration through iterator()/hasNext()/next() is not executed)"
                }

            is LambdaExpr -> "lambda expressions"

            is MethodReferenceExpr -> "method references"

            is ObjectCreationExpr ->
                if (node.anonymousClassBody.isPresent) "anonymous classes" else null

            is NameExpr -> unsupportedJmlKeyword(node.nameAsString)

            is MethodCallExpr -> unsupportedJmlKeyword(node.nameAsString)

            is JmlQuantifiedExpr ->
                if (node.variables.any { it is JmlQuantifiedVariable }) {
                    // #83 core introduced element/range-domain bindings
                    // (`\forall int e : a; …`); the VCG has no desugaring for the
                    // domain, so rejecting loudly beats silently dropping it
                    // (encoding the body over the *whole* index type is unsound).
                    "element/range-domain quantifier bindings (`\\forall int e : a; …`)" +
                        " (the VCG models only classic binder forms with a declared integer range)"
                } else if (node.binder is JmlDefaultBinder &&
                    (
                        node.binder == JmlDefaultBinder.FORALL ||
                        node.binder == JmlDefaultBinder.EXISTS ||
                        node.binder == JmlDefaultBinder.SUM ||
                        node.binder == JmlDefaultBinder.SEQDEF
                    )
                ) {
                    null
                } else {
                    "JML quantifier binder ${node.binder.jmlSymbol()}" +
                        " (only \\forall, \\exists, \\sum and \\seq_def are modeled)"
                }

            else -> null
        }
        if (what != null) {
            throw UnsupportedFeatureException(
                "unsupported: $what ${describe(node)}",
                node.range.orElse(null)
            )
        }
        for (child in node.childNodes) checkSupported(child)
    }

    /**
     * Whether [iterable] is an array — the only for-each operand the normal form
     * can lower (`for (T x : arr)` becomes an index loop over
     * `arr.length`/`arr[i]`). The resolved static type decides when the symbol
     * solver is available. Otherwise the syntactic declaration type of a plain
     * name or field access is used, so an array parameter/local/field on a
     * detached AST is still recognized; an operand that cannot be shown to be an
     * array is rejected rather than mis-desugared.
     */
    private fun isArrayForEach(iterable: Expression): Boolean {
        val resolved = try {
            iterable.calculateResolvedType()
        } catch (e: Exception) {
            null
        }
        if (resolved != null) return resolved is ResolvedArrayType
        var target: Expression = iterable
        while (target is EnclosedExpr) target = target.inner
        if (target is ArrayCreationExpr || target is ArrayInitializerExpr) return true
        val declaration = try {
            when (target) {
                is NameExpr -> target.resolve()
                is FieldAccessExpr -> target.resolve()
                else -> return false
            }
        } catch (e: Exception) {
            return false
        }
        val declaredType: Type? = declaration.toAst(VariableDeclarator::class.java)
            .map { it.type }.orElse(null)
            ?: declaration.toAst(Parameter::class.java).map { it.type }.orElse(null)
            ?: declaration.toAst(FieldDeclaration::class.java)
                .map { field -> field.variables.firstOrNull { it.nameAsString == declaration.name }?.type }
                .orElse(null)
        return declaredType is ArrayType
    }

    private fun unsupportedJmlKeyword(name: String): String? =
        if (name.startsWith("\\") && name !in SUPPORTED_JML_KEYWORDS) "JML keyword $name" else null

    //endregion
    //region entry point

    /**
     * Runs the condition generator on [VcgContext.callable] and returns the query and
     * its verification conditions.
     *
     * **The callable's AST is rewritten in place.** [Normalizer] converts the live
     * `MethodDeclaration`/`ConstructorDeclaration` body into its three-address normal
     * form: single-statement branches become blocks, `instanceof` pattern conditions
     * are replaced by the equivalent test (`setCondition`) and their bindings are
     * materialized as declarations (`if (o instanceof P p) { … }` becomes
     * `if (o instanceof P) { P p = (P) o; … }`), and array initializers are replaced
     * by the equivalent `new T[]{...}` creation. A loop or switch condition is
     * otherwise left in place; its selectors are atomized when the statement is
     * executed. Callers must not assume the declaration is unchanged after this call.
     *
     * The rewrite is deliberate: the normalizer keeps the nodes attached to their
     * compilation unit because symbol resolution (`calculateResolvedType`,
     * `resolve`) is what supplies field sorts, call targets and cast types. A
     * clone-based variant (`normalize(body.clone())`) was measured against the whole
     * `:tools:vcg:test` suite: every clone is detached, so resolution fails and the
     * generated queries change (pattern switches, `instanceof` statements, array
     * initializers, contract callees, field maps — dozens of tests and every loop
     * golden drift). Making `verify()` non-destructive therefore needs a resolution
     * side-table for the detached tree, not a clone; the limitation is documented
     * here and in `tools/vcg/README.md` instead of being papered over.
     */
    fun verify(): VcgResult {
        validateSupported()
        query.addCommand(term.command("set-logic", term.symbol("ALL")))
        // the base sorts T/U must be declared before datatypes can reference them
        setupTypeHierarchy()
        setupDatatypes()
        collectNonNullArrayLocs()
        setupContext()
        assumeRequires()
        val cd = ctx.callable as? ConstructorDeclaration
        // JLS 12.5: instance field initializers and instance initializer blocks run
        // before the constructor body. Execute them here so constructor
        // postconditions may rely on them; methods and static initializers must
        // not (see runInstanceInitializers).
        val normalizer = Normalizer()
        if (cd != null) {
            // JLS 8.3.3/12.5: before the initializers run, every instance field has
            // its default value (0/false/null). Pinning constants at entry would be
            // unsound for a forward reference: `int a = this.b + 1; int b = 5;` reads
            // the default 0, not the eventual 5.
            assumeInstanceFieldDefaults()
            // constructor initializers are part of the constructor's own heap
            // effects, so their writes are checked against its assignable frame
            trackHeapWrites = true
            runInstanceInitializers(normalizer)
        }
        val md = ctx.callable as? MethodDeclaration
        val body: BlockStmt = when {
            md != null -> md.body.orElseThrow {
                IllegalArgumentException("Method has no body: ${md.nameAsString}")
            }

            cd != null -> cd.body.get()

            else -> throw IllegalArgumentException("Unsupported callable: ${ctx.callable}")
        }
        val nf = normalizer.normalize(body)
        // Track the verified body's direct heap writes (plus a constructor's
        // instance-initializer writes, already enabled above); inlined callee
        // bodies are excluded by inlineDepth in recordHeapWriteAt.
        trackHeapWrites = true
        val endGuard = exec(nf, term.makeTrue(), Mode.Real)
        trackHeapWrites = false
        checkPostcondition(term.makeTrue(), completionGuard = endGuard)
        checkExceptionalInvariant(Mode.Real)
        checkSignals()
        checkAssignable()
        emitVcs()
        return VcgResult(query, obligations.toList())
    }

    /**
     * Declares the `\datatype` sorts, constructors and selectors found in the
     * compilation unit. Runs once per query, before any contract translation.
     */
    private fun setupDatatypes() {
        val cu = ctx.callable.findAncestor(CompilationUnit::class.java).orElse(null) ?: return
        val index = JmlDatatypeIndex.of(cu)
        if (index.all().isEmpty()) return
        val encoder = DatatypeEncoder(index, query, translator) { e, bindings ->
            translatorOf(e, envOverride = bindings).tr(e)
        }
        datatypeEncoder = encoder
        encoder.declareAll()
        encoder.declareFunctions()
    }

    /**
     * Declares the reference/type-hierarchy encoding:
     *   - sorts `T` (types) and `U` (references),
     *   - `typeof: U -> T`, `subtype: TT -> Bool`, `instanceof: U T -> Bool`, `cast`,
     *   - one sort constant per user type in the compilation unit and the boxed
     *     primitive sorts, together with their subtype edges (class hierarchy).
     * Reference values (`this`, object parameters, fields) are `U`-sorted constants.
     */
    private fun setupTypeHierarchy() {
        query.addCommand(term.command("declare-sort", term.symbol("T"), term.intValue(0)))
        query.addCommand(term.command("declare-sort", term.symbol("U"), term.intValue(0)))
        fun fun1(name: String, arg: String, ret: String) =
            query.addCommand(
                term.command(
                    "declare-fun", term.symbol(name),
                    SList(null, null, listOf(term.symbol(arg))), term.symbol(ret)
                )
            )
        fun1("typeof", "U", "T")
        fun2("subtype", "T", "T", "Bool")
        fun2("instanceof", "U", "T", "Bool")
        fun2("exactinstanceof", "U", "T", "Bool")
        // cast: U T -> U
        query.addCommand(
            term.command(
                "declare-fun", term.symbol("cast"),
                SList(null, null, listOf(term.symbol("U"), term.symbol("T"))),
                term.symbol("U")
            )
        )
        // special reference constant `null`
        query.addCommand(term.command("declare-const", term.symbol("null"), term.symbol("U")))

        // collect all user types reachable from the compilation unit
        val allTypes = LinkedHashSet<String>()
        val cu = ctx.callable.findAncestor(com.github.javaparser.ast.CompilationUnit::class.java)
            .orElse(null)
        if (cu != null) {
            // declare the user types under the symbol solver's qualified name so a
            // resolved catch/cast/pattern sort constant always has a declaration
            // (nested types would otherwise be declared under their simple name only)
            cu.findAll(com.github.javaparser.ast.body.TypeDeclaration::class.java)
                .forEach { declaration ->
                    val name = try {
                        declaration.resolve().qualifiedName
                    } catch (e: Exception) {
                        declaration.fullyQualifiedName.orElse(declaration.nameAsString)
                    }
                    allTypes.add(name)
                }
        }
        allTypes.addAll(
            setOf(
                "java.lang.Object",
                "java.lang.String",
                "java.lang.Exception",
                "java.lang.RuntimeException",
                "java.lang.ArithmeticException",
                "java.lang.NullPointerException",
                "java.lang.ArrayIndexOutOfBoundsException",
            )
        )

        for (t in allTypes) {
            val sort = typeSortName(t)
            query.addCommand(term.command("declare-const", term.symbol(sort), term.symbol("T")))
        }
        declaredTypeSorts.addAll(allTypes)
        // object is the root of the (non-null) hierarchy
        val objSort = typeSortName("java.lang.Object")
        for (t in allTypes) {
            if (t != "java.lang.Object") {
                // every user type is a subtype of Object
                query.addAssert(
                    term.list(
                        null, SmtType.BOOL, term.symbol("subtype"),
                        term.symbol(typeSortName(t)), term.symbol(objSort)
                    )
                )
            }
        }
        // exceptions are part of `allTypes`, so their Object-subtype edges are asserted
        // above like any other type; `subtype` and `instanceof` are independent
        // uninterpreted predicates (no axiom links them), so nothing is inferred here
    }

    /**
     * Declares a `T`-sort constant for a type not declared in [setupTypeHierarchy]
     * (e.g. a library class used only as a cast/creation target) and records its
     * subtype edge to `java.lang.Object`.
     */
    private fun ensureTypeSort(qualified: String) {
        if (!declaredTypeSorts.add(qualified)) return
        val sort = typeSortName(qualified)
        query.addCommand(term.command("declare-const", term.symbol(sort), term.symbol("T")))
        query.addAssert(
            term.list(
                null, SmtType.BOOL, term.symbol("subtype"),
                term.symbol(sort), term.symbol(typeSortName("java.lang.Object"))
            )
        )
    }

    /** The arithmetic sort used for a Java `int` in the current mode. */
    private val intSort: SmtType by lazy {
        if (options.mode == VerificationMode.UNBOUNDED) {
            SmtType.INT
        } else {
            SmtType.BV32
        }
    }

    /** Declares `stringLength : U -> int` once; the model read behind `String.length()`.
     *  In UNBOUNDED mode the runtime length is the native `(seq.len (strContent s))`
     *  term instead, so this function is never declared. */
    private fun ensureStringLengthFn() {
        if (options.mode == VerificationMode.UNBOUNDED) return
        if (stringLengthDeclared) return
        stringLengthDeclared = true
        query.addCommand(
            term.command(
                "declare-fun", term.symbol("stringLength"),
                SList(null, null, listOf(term.symbol("U"))),
                term.type(intSort)
            )
        )
    }

    /** `(stringLength s)`, the runtime length of a `String`-like reference. The
     *  function is declared lazily at first use, so queries that never touch the
     *  string model (P3.3: `checkStringIndex` is part of the default policy) stay
     *  free of the declaration. */
    private fun stringLengthOf(s: SExpr): SExpr {
        if (options.mode == VerificationMode.UNBOUNDED) {
            // native: the sequence's length (non-negativity is a sequence-theory
            // fact, so no `stringNonnegDeclared`-style axiom is needed)
            return term.list(null, intSort, term.symbol("seq.len"), strContentOf(s))
        }
        ensureStringLengthFn()
        return term.list(null, intSort, term.symbol("stringLength"), s)
    }

    /** The U-mode native string sort: `(Seq Int)` over the mode's arithmetic sort. */
    private val stringSeqType: SmtType by lazy { SmtType.Seq(intSort) }

    /** Declares `strContent : U -> (Seq Int)` once (U-mode native string model). */
    private fun ensureStringContentFn() {
        if (stringContentDeclared) return
        stringContentDeclared = true
        query.addCommand(
            term.command(
                "declare-fun", term.symbol("strContent"),
                SList(null, null, listOf(term.symbol("U"))),
                term.type(stringSeqType)
            )
        )
    }

    /** `(strContent s)`: the character-code sequence of reference `s` (U mode). */
    private fun strContentOf(s: SExpr): SExpr {
        ensureStringContentFn()
        return term.list(null, stringSeqType, term.symbol("strContent"), s)
    }

    /** `(as seq.empty (Seq Int))` — the native empty string (U mode). */
    private fun emptySeqTerm(): SExpr =
        SList(stringSeqType, null, listOf(term.symbol("as"), term.symbol("seq.empty"), term.type(stringSeqType)))

    /** U-mode string-result constant: a fresh non-null reference whose content is
     *  bound by a ground `(= (strContent c) content)` equality — the native
     *  replacement for the quantified `strcat`/`strsub`/`strsub2` wrapper axioms
     *  (see [anonStringCounter]). */
    private fun freshStringConst(content: SExpr): SExpr {
        val v = freshStringRef()
        query.addAssert(
            term.equality(
                term.list(null, stringSeqType, term.symbol("strContent"), v),
                content
            )
        )
        return v
    }

    /** A fresh non-null `String`-like reference constant. Like [freshStringConst],
     *  but with no content binding, for result terms that bind their own content
     *  (`String + char` in BOUNDED mode binds length and `strval` instead). */
    private fun freshStringRef(): SExpr {
        val name = "str\$c${anonStringCounter.incrementAndGet()}"
        query.addCommand(term.command("declare-const", term.symbol(name), term.symbol("U")))
        val v = term.variable(SmtType.JAVA_OBJECT, null, name)
        query.addAssert(term.nonNull(v))
        return v
    }

    /** The one-character string for a `char` operand of `String +` (P4.3):
     *  the native `(seq.unit c)` in UNBOUNDED mode; in BOUNDED mode a fresh
     *  reference whose length is 1 and whose only content position is `c`, so the
     *  `strcat` length/content axioms see a proper string. */
    private fun charStringOf(c: SExpr): SExpr {
        val code = if (c.smtType === SmtType.BV16) convertTo(c, intSort) else c
        if (options.mode == VerificationMode.UNBOUNDED) {
            return freshStringConst(
                term.list(null, stringSeqType, term.symbol("seq.unit"), code)
            )
        }
        ensureStringModel("charAt")
        val v = freshStringRef()
        query.addAssert(term.equality(stringLengthOf(v), translator.makeInt(1L)))
        query.addAssert(
            term.equality(
                term.list(
                    null, intSort, term.symbol("strval"), v,
                    translator.makeInt(java.math.BigInteger.ZERO)
                ),
                code
            )
        )
        return v
    }

    /** The `String` methods modeled as abstract-string reads under the
     *  string-index feature (P4.3): char-level reads and concatenation, plus
     *  substring/startsWith/replace, both `indexOf` overloads (the
     *  single-character search `strindex` and the `String` substring search
     *  `strfind`), `isEmpty` (length zero) and `contains` (substring search).
     *  All other `String` methods stay on the unrefined/contract paths. */
    private val stringModeledOps =
        setOf(
            "equals", "charAt", "codePointAt", "concat", "indexOf", "substring",
            "startsWith", "replace", "isEmpty", "contains"
        )

    /**
     * P4.3 abstract-string model: a per-position character-code view `strval`,
     * extensional equality `steq`, concatenation `strcat`, the searches
     * `strindex`/`strfind` and the substring/prefix/replace functions over the
     * reference universe. Each modeled operation declares its function and its
     * length-bounded axioms once, lazily, per operation, behind
     * `--check-string-index` — a charAt-only query never pays for the
     * steq/strcat/strindex/strfind axioms. The functions follow the mode's
     * arithmetic sort (like `stringLength`), so `strval`/`strindex`/`strfind`
     * are `U x int -> int`/`U x U -> int`.
     */
    private fun ensureStringModel(op: String) {
        if (!stringAxiomsDeclared.add(op)) return
        if (options.mode == VerificationMode.UNBOUNDED) {
            ensureStringModelNative(op)
            return
        }
        ensureStringLengthFn()
        if (!stringNonnegDeclared) {
            stringNonnegDeclared = true
            val sN = term.variable(SmtType.JAVA_OBJECT, null, "s\$n")
            query.addAssert(
                term.forall(
                    listOf(term.binder(SmtType.JAVA_OBJECT, "s\$n")),
                    withPattern(
                        term.lessOrEquals(
                            translator.makeInt(java.math.BigInteger.ZERO),
                            term.list(null, intSort, term.symbol("stringLength"), sN),
                            true
                        ),
                        listOf(term.list(null, intSort, term.symbol("stringLength"), sN))
                    )
                )
            )
        }
        val isort = term.type(intSort)
        val u = term.symbol("U")
        fun ensureFun(name: String, domain: List<SExpr>, range: SExpr) {
            if (!stringFunsDeclared.add(name)) return
            query.addCommand(term.command("declare-fun", term.symbol(name), SList(null, null, domain), range))
        }
        when (op) {
            "charAt", "codePointAt" -> ensureFun("strval", listOf(u, isort), isort)

            "equals" -> {
                ensureFun("strval", listOf(u, isort), isort)
                ensureFun("steq", listOf(u, u), term.type(SmtType.BOOL))
                // `steq` is exactly extensional equality, cut by the runtime
                // lengths (both directions, so equal results imply equal
                // content and vice versa).
                val p = stringAxiomParams(bindB = true)
                val lenA = term.list(null, intSort, term.symbol("stringLength"), p.a)
                val lenB = term.list(null, intSort, term.symbol("stringLength"), p.b)
                val inRangeA: (SExpr) -> SExpr = { x ->
                    term.and(term.lessOrEquals(p.zero, x, true), term.lessThan(x, lenA))
                }
                val contentEq: (SExpr, SExpr) -> SExpr = { x, y ->
                    term.forall(
                        listOf(p.binderI),
                        term.impl(
                            inRangeA(p.i),
                            term.equality(
                                term.list(null, intSort, term.symbol("strval"), x, p.i),
                                term.list(null, intSort, term.symbol("strval"), y, p.i)
                            )
                        )
                    )
                }
                val steq: (SExpr, SExpr) -> SExpr = { x, y ->
                    term.list(null, SmtType.BOOL, term.symbol("steq"), x, y)
                }
                query.addAssert(
                    p.outer(term.impl(term.and(term.equality(lenA, lenB), contentEq(p.a, p.b)), steq(p.a, p.b)))
                )
                query.addAssert(p.outer(term.impl(steq(p.a, p.b), term.and(term.equality(lenA, lenB), contentEq(p.a, p.b)))))
            }

            "concat" -> {
                ensureFun("strval", listOf(u, isort), isort)
                ensureFun("strcat", listOf(u, u), u)
                // the concatenation's length is the sum of the parts; its content
                // is the prefix of the first argument followed by the second
                val p = stringAxiomParams(bindB = true)
                val lenA = term.list(null, intSort, term.symbol("stringLength"), p.a)
                val lenB = term.list(null, intSort, term.symbol("stringLength"), p.b)
                val cat = term.list(null, SmtType.JAVA_OBJECT, term.symbol("strcat"), p.a, p.b)
                val inRangeA: (SExpr) -> SExpr = { x ->
                    term.and(term.lessOrEquals(p.zero, x, true), term.lessThan(x, lenA))
                }
                // the result is a proper non-null string, so dereferencing a
                // chained result (`s.concat(t).length()`) discharges its nullcheck
                query.addAssert(p.outer(term.nonNull(cat)))
                query.addAssert(
                    p.outer(
                        term.equality(
                            term.list(null, intSort, term.symbol("stringLength"), cat),
                            term.add(lenA, lenB)
                        )
                    )
                )
                query.addAssert(
                    p.outer(
                        term.forall(
                            listOf(p.binderI),
                            term.impl(
                                inRangeA(p.i),
                                term.equality(
                                    term.list(null, intSort, term.symbol("strval"), cat, p.i),
                                    term.list(null, intSort, term.symbol("strval"), p.a, p.i)
                                )
                            )
                        )
                    )
                )
                query.addAssert(
                    p.outer(
                        term.forall(
                            listOf(p.binderI),
                            term.impl(
                                term.and(
                                    term.lessOrEquals(lenA, p.i, true),
                                    term.lessThan(p.i, term.add(lenA, lenB))
                                ),
                                term.equality(
                                    term.list(null, intSort, term.symbol("strval"), cat, p.i),
                                    term.list(null, intSort, term.symbol("strval"), p.b, term.subtract(p.i, lenA))
                                )
                            )
                        )
                    )
                )
            }

            "indexOf" -> {
                ensureFun("strval", listOf(u, isort), isort)
                ensureFun("strindex", listOf(u, isort), isort)
                // a non-negative result is a content position holding the
                // character; -1 means no position holds it; the result is the
                // first such position (minimality), and every other result
                // collapses to -1 (completeness). The axioms bind only the
                // variables they read and carry explicit patterns, so Z3
                // decides even near-trivial checks quickly.
                val p = stringAxiomParams(bindC = true)
                val lenA = term.list(null, intSort, term.symbol("stringLength"), p.a)
                val k = term.list(null, intSort, term.symbol("strindex"), p.a, p.c)
                val strvalOfA: (SExpr, SExpr) -> SExpr = { s, idx ->
                    term.list(null, intSort, term.symbol("strval"), s, idx)
                }
                val inRangeA: (SExpr) -> SExpr = { x ->
                    term.and(term.lessOrEquals(p.zero, x, true), term.lessThan(x, lenA))
                }
                val patK = term.list(null, intSort, term.symbol("strindex"), p.a, p.c)
                val patV = strvalOfA(p.a, p.i)
                // absence and minimality are flattened to a single universal
                // level and carry a multi-pattern over `strindex` *and* `strval`:
                // they fire only when a ground content term is present, so pure
                // search queries (no ground `strval`) keep Z3's satisfiability
                // check instant instead of churning in model-based instantiation
                val flatOuter: (SExpr) -> SExpr = { body ->
                    term.forall(
                        listOf(
                            term.binder(SmtType.JAVA_OBJECT, "s\$a"),
                            term.binder(intSort, "s\$c"),
                            p.binderI
                        ),
                        body
                    )
                }
                val patKV = listOf(patK, patV)
                query.addAssert(
                    p.outer(
                        withPattern(
                            term.or(term.lessOrEquals(p.zero, k, true), term.equality(k, p.minus1)),
                            listOf(patK)
                        )
                    )
                )
                query.addAssert(
                    p.outer(
                        withPattern(
                            term.impl(
                                term.lessOrEquals(p.zero, k, true),
                                term.and(
                                    term.lessThan(k, lenA),
                                    term.equality(strvalOfA(p.a, k), p.c)
                                )
                            ),
                            listOf(patK)
                        )
                    )
                )
                query.addAssert(
                    flatOuter(
                        withPattern(
                            // -1 means no in-range position holds the character
                            term.impl(
                                term.and(term.equality(k, p.minus1), inRangeA(p.i)),
                                term.not(term.equality(strvalOfA(p.a, p.i), p.c))
                            ),
                            patKV
                        )
                    )
                )
                query.addAssert(
                    flatOuter(
                        withPattern(
                            // minimality: everything strictly before the reported
                            // index holds a different character
                            term.impl(
                                term.and(term.lessOrEquals(p.zero, p.i, true), term.lessThan(p.i, k)),
                                term.not(term.equality(strvalOfA(p.a, p.i), p.c))
                            ),
                            patKV
                        )
                    )
                )
            }

            "indexOfString" -> {
                // `strfind s t`: the first position where `t` occurs in `s`, or
                // `-1` if it never does (`indexOf(String)`). This is substring
                // search, distinct from the single-character `strindex`; the
                // axioms reuse the substring/prefix model so matches flow through
                // prefix relations (`strpre (strsub s k) t`) — never through
                // arithmetic-shifted indices, which the indexOf spike showed
                // churn model-based instantiation. All five axioms carry explicit
                // patterns; the two position-wise ones (absence/minimality) bind
                // the position and fire only when ground `(strsub s k)` /
                // `(strpre (strsub s k) t)` terms exist, keeping satisfiability
                // checks without such terms instant.
                ensureFun("strfind", listOf(u, u), isort)
                ensureFun("strsub", listOf(u, isort), u)
                ensureFun("strpre", listOf(u, u), term.type(SmtType.BOOL))
                val p = stringAxiomParams(bindB = true)
                val lenA = term.list(null, intSort, term.symbol("stringLength"), p.a)
                val lenB = term.list(null, intSort, term.symbol("stringLength"), p.b)
                val find = term.list(null, intSort, term.symbol("strfind"), p.a, p.b)
                val patF = term.list(null, intSort, term.symbol("strfind"), p.a, p.b)
                val strsubAt: (SExpr) -> SExpr = { idx ->
                    term.list(null, SmtType.JAVA_OBJECT, term.symbol("strsub"), p.a, idx)
                }
                val strpreAt: (SExpr) -> SExpr = { idx ->
                    term.list(null, SmtType.BOOL, term.symbol("strpre"), strsubAt(idx), p.b)
                }
                // F1: the result is either -1 or an in-range position where the
                // needle fits — nothing outside `[-1, len(s) - len(t)]` is reported
                query.addAssert(
                    p.outer(
                        withPattern(
                            term.or(
                                term.equality(find, p.minus1),
                                term.and(
                                    term.lessOrEquals(p.zero, find, true),
                                    term.lessOrEquals(term.add(find, lenB), lenA, true)
                                )
                            ),
                            listOf(patF)
                        )
                    )
                )
                // F2: a non-negative result pins the match: the suffix from that
                // position starts with the needle
                query.addAssert(
                    p.outer(
                        withPattern(
                            term.impl(
                                term.lessOrEquals(p.zero, find, true),
                                strpreAt(find)
                            ),
                            listOf(patF)
                        )
                    )
                )
                // F3: -1 means no in-range position starts with the needle;
                // F4: minimality — nothing strictly before the reported position
                // starts with it. Both bind the position at a single universal
                // level with a multi-pattern, so they fire only when a ground
                // `(strsub ...)` / `(strpre (strsub ...) ...)` term is present
                // (query-created via requires/asserts).
                val sK = term.variable(intSort, null, "s\$k")
                val bK = term.binder(intSort, "s\$k")
                val subK = strsubAt(sK)
                val preK = strpreAt(sK)
                val patSubK = term.list(null, intSort, term.symbol("strsub"), p.a, sK)
                val patPreK = term.list(null, intSort, term.symbol("strpre"), subK, p.b)
                query.addAssert(
                    term.forall(
                        listOf(
                            term.binder(SmtType.JAVA_OBJECT, "s\$a"),
                            term.binder(SmtType.JAVA_OBJECT, "s\$b"),
                            bK
                        ),
                        withPattern(
                            term.impl(
                                term.and(
                                    term.equality(find, p.minus1),
                                    term.lessOrEquals(p.zero, sK, true),
                                    term.lessOrEquals(sK, lenA, true)
                                ),
                                term.not(preK)
                            ),
                            listOf(patF, patSubK)
                        )
                    )
                )
                query.addAssert(
                    term.forall(
                        listOf(
                            term.binder(SmtType.JAVA_OBJECT, "s\$a"),
                            term.binder(SmtType.JAVA_OBJECT, "s\$b"),
                            bK
                        ),
                        withPattern(
                            term.impl(
                                term.and(
                                    term.lessOrEquals(p.zero, sK, true),
                                    term.lessThan(sK, find)
                                ),
                                term.not(preK)
                            ),
                            listOf(patF, patPreK)
                        )
                    )
                )
                // F5: the empty needle always matches at position 0
                query.addAssert(
                    p.outer(
                        withPattern(
                            term.impl(
                                term.equality(lenB, p.zero),
                                term.equality(find, p.zero)
                            ),
                            listOf(patF, term.list(null, intSort, term.symbol("stringLength"), p.b))
                        )
                    )
                )
            }

            "substring" -> {
                // `strsub`/`strsub2`: the two `substring` overloads. The result is a
                // non-null slice whose runtime length is the slice width and whose
                // content is the receiver's content shifted by the start index
                // (position-wise, exactly like strcat) — so suffix/slice content
                // reads tickle the same strval model. The call-site bounds
                // obligations come from the string-index feature.
                ensureFun("strval", listOf(u, isort), isort)
                ensureFun("strsub", listOf(u, isort), u)
                ensureFun("strsub2", listOf(u, isort, isort), u)
                val lens: (SExpr) -> SExpr = { x ->
                    term.list(null, intSort, term.symbol("stringLength"), x)
                }
                val zero = translator.makeInt(java.math.BigInteger.ZERO)
                val strvalOf: (SExpr, SExpr) -> SExpr = { x, idx ->
                    term.list(null, intSort, term.symbol("strval"), x, idx)
                }
                val sA = term.variable(SmtType.JAVA_OBJECT, null, "s\$a")
                val sK = term.variable(intSort, null, "s\$k")
                val sL = term.variable(intSort, null, "s\$l")
                val sJ = term.variable(intSort, null, "s\$j")
                val bA = term.binder(SmtType.JAVA_OBJECT, "s\$a")
                val bK = term.binder(intSort, "s\$k")
                val bL = term.binder(intSort, "s\$l")
                val bJ = term.binder(intSort, "s\$j")
                // one-argument substring: the suffix from start index k. The
                // content axiom is flattened to a *single* universal level over
                // (s$a, s$k, s$j) with the `(strval (strsub s$a s$k) s$j)` pattern —
                // a nested index quantifier whose RHS index is the arithmetic
                // `(+ s$k s$j)` cannot be E-matched, so Z3 falls back to the slow
                // model-based instantiation even for satisfiability-only checks
                // (the substringLen bounds obligation alone blew the watchdog).
                val sub1 = term.list(null, SmtType.JAVA_OBJECT, term.symbol("strsub"), sA, sK)
                val pat1 = term.list(null, intSort, term.symbol("strsub"), sA, sK)
                // the length/content axioms apply only to *in-range* starts:
                // for 0 <= k <= len(s) the suffix is a well-defined (non-negative
                // length) slice; out-of-range arguments stay unconstrained, so the
                // model can never derive a negative runtime length for a slice and
                // the search axioms cannot be contradicted via degenerate strings
                val inBounds1: SExpr =
                    term.and(
                        term.lessOrEquals(zero, sK, true),
                        term.lessOrEquals(sK, lens(sA), true)
                    )
                val inSlice1: (SExpr) -> SExpr = { x ->
                    term.and(
                        term.lessOrEquals(zero, x, true),
                        term.lessThan(x, term.subtract(lens(sA), sK))
                    )
                }
                query.addAssert(
                    term.forall(listOf(bA, bK), withPattern(term.nonNull(sub1), listOf(pat1)))
                )
                query.addAssert(
                    term.forall(
                        listOf(bA, bK),
                        withPattern(
                            term.impl(
                                inBounds1,
                                term.equality(lens(sub1), term.subtract(lens(sA), sK))
                            ),
                            listOf(pat1)
                        )
                    )
                )
                query.addAssert(
                    term.forall(
                        listOf(bA, bK, bJ),
                        withPattern(
                            term.impl(
                                term.and(inBounds1, inSlice1(sJ)),
                                term.equality(strvalOf(sub1, sJ), strvalOf(sA, term.add(sK, sJ)))
                            ),
                            listOf(strvalOf(sub1, sJ))
                        )
                    )
                )
                // two-argument substring: the slice [k, l)
                val sub2 = term.list(null, SmtType.JAVA_OBJECT, term.symbol("strsub2"), sA, sK, sL)
                val pat2 = term.list(null, intSort, term.symbol("strsub2"), sA, sK, sL)
                val inBounds2: SExpr =
                    term.and(
                        term.lessOrEquals(zero, sK, true),
                        term.lessOrEquals(sK, sL, true),
                        term.lessOrEquals(sL, lens(sA), true)
                    )
                val inSlice2: (SExpr) -> SExpr = { x ->
                    term.and(
                        term.lessOrEquals(zero, x, true),
                        term.lessThan(x, term.subtract(sL, sK))
                    )
                }
                query.addAssert(
                    term.forall(listOf(bA, bK, bL), withPattern(term.nonNull(sub2), listOf(pat2)))
                )
                query.addAssert(
                    term.forall(
                        listOf(bA, bK, bL),
                        withPattern(
                            term.impl(
                                inBounds2,
                                term.equality(lens(sub2), term.subtract(sL, sK))
                            ),
                            listOf(pat2)
                        )
                    )
                )
                query.addAssert(
                    term.forall(
                        listOf(bA, bK, bL, bJ),
                        withPattern(
                            term.impl(
                                term.and(inBounds2, inSlice2(sJ)),
                                term.equality(strvalOf(sub2, sJ), strvalOf(sA, term.add(sK, sJ)))
                            ),
                            listOf(strvalOf(sub2, sJ))
                        )
                    )
                )
            }

            "startsWith" -> {
                // `strpre`: the prefix relation — `s.startsWith(p)` holds iff `p`
                // is at most as long as `s` and agrees with `s` on every position
                // below its length (both directions, mirroring the steq axioms).
                // The forward directions are flattened to a single universal level
                // with patterns that keep them inert until a ground `strpre` (and,
                // for the content consequence, a ground `strval`) application
                // appears; the converse direction keeps its nested index quantifier
                // because it fires only on ground `(strpre ...)` terms, where the
                // length facts discharge directly.
                ensureFun("strval", listOf(u, isort), isort)
                ensureFun("strpre", listOf(u, u), term.type(SmtType.BOOL))
                val lens: (SExpr) -> SExpr = { x ->
                    term.list(null, intSort, term.symbol("stringLength"), x)
                }
                val zero = translator.makeInt(java.math.BigInteger.ZERO)
                val sA = term.variable(SmtType.JAVA_OBJECT, null, "s\$a")
                val sB = term.variable(SmtType.JAVA_OBJECT, null, "s\$b")
                val sI = term.variable(intSort, null, "s\$i")
                val bA = term.binder(SmtType.JAVA_OBJECT, "s\$a")
                val bB = term.binder(SmtType.JAVA_OBJECT, "s\$b")
                val bI = term.binder(intSort, "s\$i")
                val pre = term.list(null, SmtType.BOOL, term.symbol("strpre"), sA, sB)
                val pat = term.list(null, intSort, term.symbol("strpre"), sA, sB)
                val valA: SExpr = term.list(null, intSort, term.symbol("strval"), sA, sI)
                val valB: SExpr = term.list(null, intSort, term.symbol("strval"), sB, sI)
                val lenA = lens(sA)
                val lenB = lens(sB)
                val inB: SExpr =
                    term.and(term.lessOrEquals(zero, sI, true), term.lessThan(sI, lenB))
                // pre -> the prefix is no longer than the receiver
                query.addAssert(
                    term.forall(
                        listOf(bA, bB),
                        withPattern(
                            term.impl(pre, term.lessOrEquals(lenB, lenA, true)),
                            listOf(pat)
                        )
                    )
                )
                // pre -> the prefix and receiver agree below the prefix length.
                // The multi-pattern `(strpre ...)` + `(strval s$a s$i)` keeps the
                // axiom inert unless a ground content read is present.
                query.addAssert(
                    term.forall(
                        listOf(bA, bB, bI),
                        withPattern(
                            term.impl(pre, term.impl(inB, term.equality(valA, valB))),
                            listOf(pat, valA)
                        )
                    )
                )
                // the converse: at-most-length plus position-wise agreement
                // implies the prefix relation
                val contentEq: SExpr = term.forall(
                    listOf(bI),
                    term.impl(inB, term.equality(valA, valB))
                )
                query.addAssert(
                    term.forall(
                        listOf(bA, bB),
                        withPattern(
                            term.impl(
                                term.and(term.lessOrEquals(lenB, lenA, true), contentEq),
                                pre
                            ),
                            listOf(pat)
                        )
                    )
                )
            }

            "replace" -> {
                // `strrep`: the character-replacement overload `replace(char, char)`.
                // The result is a non-null string of the same runtime length whose
                // content matches the receiver everywhere except where the receiver
                // holds the replaced character, which maps to the replacement.
                ensureFun("strval", listOf(u, isort), isort)
                ensureFun("strrep", listOf(u, isort, isort), u)
                val lens: (SExpr) -> SExpr = { x ->
                    term.list(null, intSort, term.symbol("stringLength"), x)
                }
                val zero = translator.makeInt(java.math.BigInteger.ZERO)
                val sA = term.variable(SmtType.JAVA_OBJECT, null, "s\$a")
                val sC = term.variable(intSort, null, "s\$c")
                val sD = term.variable(intSort, null, "s\$d")
                val sI = term.variable(intSort, null, "s\$i")
                val bA = term.binder(SmtType.JAVA_OBJECT, "s\$a")
                val bC = term.binder(intSort, "s\$c")
                val bD = term.binder(intSort, "s\$d")
                val bI = term.binder(intSort, "s\$i")
                val rep = term.list(null, SmtType.JAVA_OBJECT, term.symbol("strrep"), sA, sC, sD)
                val pat = term.list(null, intSort, term.symbol("strrep"), sA, sC, sD)
                val strvalOf: (SExpr, SExpr) -> SExpr = { x, idx ->
                    term.list(null, intSort, term.symbol("strval"), x, idx)
                }
                query.addAssert(
                    term.forall(listOf(bA, bC, bD), withPattern(term.nonNull(rep), listOf(pat)))
                )
                query.addAssert(
                    term.forall(
                        listOf(bA, bC, bD),
                        withPattern(term.equality(lens(rep), lens(sA)), listOf(pat))
                    )
                )
                query.addAssert(
                    term.forall(
                        listOf(bA, bC, bD, bI),
                        withPattern(
                            term.impl(
                                term.and(term.lessOrEquals(zero, sI, true), term.lessThan(sI, lens(sA))),
                                term.equality(
                                    strvalOf(rep, sI),
                                    iteTerm(term.equality(strvalOf(sA, sI), sC), sD, strvalOf(sA, sI))
                                )
                            ),
                            listOf(strvalOf(rep, sI))
                        )
                    )
                )
            }
        }
    }

    /**
     * U-mode native string model (P4.3 pivot): `strContent : U -> (Seq Int)` is the
     * single content view; length/char/equals/concat/substring/startsWith and
     * `indexOf(String)` are direct native sequence terms, so only the two
     * operations the native sequence theory cannot express stay axiom-based:
     *
     *  * the single-character search `strindex` — its content lemmas
     *    (`indexof(s, c) = k >= 0 => s[k] = c` and `indexof(s, c) = -1 =>
     *    s[k] != c`) do not derive from `seq.indexof` natively (`-1 => content !=`
     *    is satisfiable to Z3 and `=> charAt` churns), so the search keeps its
     *    three axioms, with `strval` macroed to `(seq.nth (strContent s) i)`;
     *  * `replace(char, char)` — `seq.replace_all` has no `(Seq Int)` instance,
     *    so `strrep` stays uninterpreted with non-null, length-preservation and
     *    the position-wise content map as axioms.
     *
     * The `strindex`/`strrep` axioms quantify only over their own declared
     * functions, so queries that use neither stay free of quantified string axioms
     * (e.g. `stringIndexOfWrong`: charAt/length/indexOf(String) only) — and their
     * satisfiability checks answer instantly instead of churning in MBQI.
     */
    private fun ensureStringModelNative(op: String) {
        // every native string model term reads `strContent`, so the function
        // must precede them (the direct native ops never get here otherwise)
        ensureStringContentFn()
        val u = term.symbol("U")
        val isort = term.type(intSort)
        fun ensureFun(name: String, domain: List<SExpr>, range: SExpr) {
            if (!stringFunsDeclared.add(name)) return
            query.addCommand(term.command("declare-fun", term.symbol(name), SList(null, null, domain), range))
        }
        when (op) {
            // direct native terms — nothing to declare or axiomatize
            "charAt", "codePointAt", "equals", "concat", "indexOfString", "substring", "startsWith" -> Unit

            "indexOf" -> {
                ensureFun("strindex", listOf(u, isort), isort)
                val sA = term.variable(SmtType.JAVA_OBJECT, null, "s\$a")
                val sC = term.variable(intSort, null, "s\$c")
                val sK = term.variable(intSort, null, "s\$k")
                val bA = term.binder(SmtType.JAVA_OBJECT, "s\$a")
                val bC = term.binder(intSort, "s\$c")
                val bK = term.binder(intSort, "s\$k")
                val contentA = term.list(null, stringSeqType, term.symbol("strContent"), sA)
                val lenA = term.list(null, intSort, term.symbol("seq.len"), contentA)
                val idx = term.list(null, intSort, term.symbol("strindex"), sA, sC)
                val patIdx = term.list(null, intSort, term.symbol("strindex"), sA, sC)
                val patNth = term.list(null, intSort, term.symbol("seq.nth"), contentA, sK)
                val zero = translator.makeInt(java.math.BigInteger.ZERO)
                val minus1 = translator.makeInt(-1L)
                val inA: (SExpr) -> SExpr = { x ->
                    term.and(term.lessOrEquals(zero, x, true), term.lessThan(x, lenA))
                }
                // the result is -1 or a position in range
                query.addAssert(
                    term.forall(
                        listOf(bA, bC),
                        withPattern(term.or(term.equality(idx, minus1), inA(idx)), listOf(patIdx))
                    )
                )
                // a non-negative result is a position holding the character
                query.addAssert(
                    term.forall(
                        listOf(bA, bC),
                        withPattern(
                            term.impl(
                                term.lessOrEquals(zero, idx, true),
                                term.equality(
                                    term.list(null, intSort, term.symbol("seq.nth"), contentA, idx),
                                    sC
                                )
                            ),
                            listOf(patIdx)
                        )
                    )
                )
                // -1 means no in-range position holds the character (multi-pattern
                // over `strindex` *and* `seq.nth`, so the axiom stays inert for
                // pure search queries without ground content terms)
                query.addAssert(
                    term.forall(
                        listOf(bA, bC, bK),
                        withPattern(
                            term.impl(
                                term.and(term.equality(idx, minus1), inA(sK)),
                                term.not(term.equality(term.list(null, intSort, term.symbol("seq.nth"), contentA, sK), sC))
                            ),
                            listOf(patIdx, patNth)
                        )
                    )
                )
            }

            "replace" -> {
                ensureFun("strrep", listOf(u, isort, isort), u)
                val sA = term.variable(SmtType.JAVA_OBJECT, null, "s\$a")
                val sC = term.variable(intSort, null, "s\$c")
                val sD = term.variable(intSort, null, "s\$d")
                val sI = term.variable(intSort, null, "s\$i")
                val bA = term.binder(SmtType.JAVA_OBJECT, "s\$a")
                val bC = term.binder(intSort, "s\$c")
                val bD = term.binder(intSort, "s\$d")
                val bI = term.binder(intSort, "s\$i")
                val rep = term.list(null, SmtType.JAVA_OBJECT, term.symbol("strrep"), sA, sC, sD)
                val pat = term.list(null, intSort, term.symbol("strrep"), sA, sC, sD)
                val contentA = term.list(null, stringSeqType, term.symbol("strContent"), sA)
                val lenA = term.list(null, intSort, term.symbol("seq.len"), contentA)
                val contentRep = term.list(null, stringSeqType, term.symbol("strContent"), rep)
                val lenRep = term.list(null, intSort, term.symbol("seq.len"), contentRep)
                val zero = translator.makeInt(java.math.BigInteger.ZERO)
                query.addAssert(
                    term.forall(listOf(bA, bC, bD), withPattern(term.nonNull(rep), listOf(pat)))
                )
                query.addAssert(
                    term.forall(
                        listOf(bA, bC, bD),
                        withPattern(term.equality(lenRep, lenA), listOf(lenRep))
                    )
                )
                query.addAssert(
                    term.forall(
                        listOf(bA, bC, bD, bI),
                        withPattern(
                            term.impl(
                                term.and(term.lessOrEquals(zero, sI, true), term.lessThan(sI, lenA)),
                                term.equality(
                                    term.list(null, intSort, term.symbol("seq.nth"), contentRep, sI),
                                    iteTerm(
                                        term.equality(term.list(null, intSort, term.symbol("seq.nth"), contentA, sI), sC),
                                        sD,
                                        term.list(null, intSort, term.symbol("seq.nth"), contentA, sI)
                                    )
                                )
                            ),
                            listOf(term.list(null, intSort, term.symbol("seq.nth"), contentRep, sI))
                        )
                    )
                )
            }
        }
    }

    /** Shared scaffolding for the quantified model axioms: the `s$...` parameter
     *  terms (bound by the outer universal schema) and the inner index binder. */
    private class StringAxiomParams(
        val a: SExpr,
        val b: SExpr,
        val c: SExpr,
        val binderI: SExpr,
        val i: SExpr,
        val zero: SExpr,
        val minus1: SExpr,
        val outer: (SExpr) -> SExpr,
    )

    /** Builds [StringAxiomParams]. The fixed names `s$a`/`s$b`/`s$c`/`s$i`
     *  cannot collide with program symbols: `$` cannot occur in Java identifiers
     *  and the internal `\$...` temporaries carry digits. [bindB]/[bindC]
     *  select which parameters the outer universal schema actually binds —
     *  patterns must cover exactly the bound variables, so axioms that never
     *  read a parameter (the character search reads only `a` and `c`) must not
     *  bind it, or Z3's E-matching gives up. Each axiom is an explicit
     *  universal schema over the parameters, since free constants would only
     *  constrain witness values. */
    private fun stringAxiomParams(bindB: Boolean = false, bindC: Boolean = false): StringAxiomParams {
        val outer: (SExpr) -> SExpr = { body ->
            val binders = mutableListOf<SExpr>(term.binder(SmtType.JAVA_OBJECT, "s\$a"))
            if (bindB) binders += term.binder(SmtType.JAVA_OBJECT, "s\$b")
            if (bindC) binders += term.binder(intSort, "s\$c")
            term.forall(binders, body)
        }
        return StringAxiomParams(
            term.variable(SmtType.JAVA_OBJECT, null, "s\$a"),
            term.variable(SmtType.JAVA_OBJECT, null, "s\$b"),
            term.variable(intSort, null, "s\$c"),
            term.binder(intSort, "s\$i"),
            term.variable(intSort, null, "s\$i"),
            translator.makeInt(java.math.BigInteger.ZERO),
            translator.makeInt(-1L),
            outer,
        )
    }

    /** SMT `(! term :pattern (...))` — an explicit quantifier pattern so Z3's
     *  E-matching (not the slower model-based instantiation) drives the model
     *  axioms; without it the nested quantified axioms can make even trivial
     *  satisfiability checks time out. [patterns] may hold several terms (a
     *  multi-pattern that triggers only when all terms have ground instances —
     *  used to keep absence/minimality inert for searches without content
     *  terms). */
    private fun withPattern(formula: SExpr, patterns: List<SExpr>): SExpr =
        SList(
            SmtType.BOOL, null,
            listOf(
                term.symbol("!"), formula,
                term.symbol(":pattern"), SList(null, null, patterns)
            )
        )

    /** `(strval s i)`: the character code of `s` at position `i` (P4.3) — the
     *  native `(seq.nth (strContent s) i)` macro in UNBOUNDED mode. */
    private fun strvalOf(s: SExpr, i: SExpr): SExpr {
        if (options.mode == VerificationMode.UNBOUNDED) {
            return term.list(null, intSort, term.symbol("seq.nth"), strContentOf(s), i)
        }
        ensureStringModel("charAt")
        return term.list(null, intSort, term.symbol("strval"), s, i)
    }

    /** `(steq s t)`: extensional string equality (P4.3) — native content-sequence
     *  equality in UNBOUNDED mode (the null-guard lives at the call site). */
    private fun steqOf(s: SExpr, t: SExpr): SExpr {
        if (options.mode == VerificationMode.UNBOUNDED) {
            return term.equality(strContentOf(s), strContentOf(t))
        }
        ensureStringModel("equals")
        return term.list(null, SmtType.BOOL, term.symbol("steq"), s, t)
    }

    /** `(strcat s t)`: the concatenation of `s` and `t` (P4.3); [jret] is the
     *  call's resolved return type (`java.lang.String`). In UNBOUNDED mode the
     *  result is a fresh reference whose content is `(seq.++ ...)` natively. */
    private fun strcatOf(s: SExpr, t: SExpr, jret: ResolvedType?): SExpr {
        if (options.mode == VerificationMode.UNBOUNDED) {
            return freshStringConst(
                term.list(null, stringSeqType, term.symbol("seq.++"), strContentOf(s), strContentOf(t))
            )
        }
        ensureStringModel("concat")
        return term.list(jret, SmtType.JAVA_OBJECT, term.symbol("strcat"), s, t)
    }

    /** `(strindex s c)`: the first position of character code `c` in `s`, or
     *  `-1` if absent (P4.3). */
    private fun strindexOf(s: SExpr, c: SExpr): SExpr {
        ensureStringModel("indexOf")
        return term.list(null, intSort, term.symbol("strindex"), s, c)
    }

    /** The resolved Java type name of [e], with structural fallbacks for the JML
     *  clause path, where a detached/enclosed node may not resolve through the
     *  symbol solver. `null` when the type is unknown. */
    private fun operandTypeName(e: Expression): String? = when (e) {
        is StringLiteralExpr, is TextBlockLiteralExpr -> "java.lang.String"

        is CharLiteralExpr -> "char"

        is NullLiteralExpr -> "null"

        is EnclosedExpr -> operandTypeName(e.inner)

        is BinaryExpr ->
            if (e.operator == BinaryExpr.Operator.PLUS) {
                val l = operandTypeName(e.left)
                val r = operandTypeName(e.right)
                if (l == "java.lang.String" || r == "java.lang.String") {
                    "java.lang.String"
                } else {
                    resolvedTypeName(e) ?: l ?: r
                }
            } else {
                resolvedTypeName(e)
            }

        else -> resolvedTypeName(e)
    }

    private fun resolvedTypeName(e: Expression): String? = try {
        e.calculateResolvedType().describe()
    } catch (ex: Exception) {
        null
    }

    /** True if [e] is a Java string concatenation: a `+` whose resolved type is
     *  `java.lang.String` or with at least one `String` operand. */
    private fun isStringConcat(e: BinaryExpr): Boolean =
        e.operator == BinaryExpr.Operator.PLUS &&
            (
                resolvedTypeName(e) == "java.lang.String" ||
                    operandTypeName(e.left) == "java.lang.String" ||
                    operandTypeName(e.right) == "java.lang.String"
                )

    /** The operand types `String +` can model without a `String.valueOf`
     *  decimal/`toString` theory. */
    private val stringConcatOperandTypes = setOf("java.lang.String", "char", "null")

    /** Lowers a Java `String + …` concatenation to the abstract-string model.
     *  Returns `null` when [e] is not a string concatenation. Supported are
     *  `String`, `char` and the `null` literal operands; any other operand type
     *  (int, long, boolean, objects, `char[]`, …) needs Java's `String.valueOf`
     *  conversion, which the model does not have, so it is rejected with a
     *  source-anchored diagnostic instead of reaching the numeric translator's
     *  ill-sorted `+`. Without `--check-string-index` the same node is rejected
     *  loudly rather than silently mis-modeled. The result is always a non-null
     *  fresh/model reference (Java `+` never returns `null`). */
    private fun stringConcatTerm(e: BinaryExpr, translate: (Expression) -> SExpr): SExpr? {
        if (!isStringConcat(e)) return null
        val leftType = operandTypeName(e.left) ?: "unknown"
        val rightType = operandTypeName(e.right) ?: "unknown"
        if (!options.checkStringIndex) {
            throw UnsupportedFeatureException(
                "unsupported: String concatenation `+` requires the string model (--check-string-index); " +
                    "operands are $leftType + $rightType; at: $e",
                e.range.orElse(null)
            )
        }
        for ((operand, type) in listOf(e.left to leftType, e.right to rightType)) {
            if (type !in stringConcatOperandTypes) {
                throw UnsupportedFeatureException(
                    "unsupported: String concatenation `+` with a $type operand " +
                        "(only String, char and null operands are modeled; " +
                        "other types need String.valueOf conversion); at: $e",
                    operand.range.orElse(e.range.orElse(null))
                )
            }
        }
        val left = stringConcatOperandOf(translate(e.left), leftType)
        val right = stringConcatOperandOf(translate(e.right), rightType)
        return strcatOf(left, right, tryExprType(e))
    }

    /** Maps a validated `String +` operand to its string-model term: references
     *  as-is, `char` through [charStringOf], and a `null` literal through the
     *  literal `"null"` reference (Java renders `null` as `"null"`). */
    private fun stringConcatOperandOf(value: SExpr, type: String): SExpr =
        when (type) {
            "char" -> charStringOf(value)
            "null" -> stringLiteralAllocator.term("null")
            else -> value
        }

    /** `(strfind s t)`: the first position where `t` occurs in `s`, or `-1` if
     *  it never does — `indexOf(String)` (P4.3 indexOfString). In UNBOUNDED mode
     *  this is the native `(seq.indexof (strContent s) (strContent t) 0)` term.
     *  In BOUNDED mode the axioms reference the substring/prefix functions, so
     *  their models are ensured alongside the search. */
    private fun strfindOf(s: SExpr, t: SExpr): SExpr {
        if (options.mode == VerificationMode.UNBOUNDED) {
            return term.list(
                null, intSort, term.symbol("seq.indexof"),
                strContentOf(s), strContentOf(t), translator.makeInt(java.math.BigInteger.ZERO)
            )
        }
        ensureStringModel("indexOfString")
        ensureStringModel("substring")
        ensureStringModel("startsWith")
        return term.list(null, intSort, term.symbol("strfind"), s, t)
    }

    /** `(strsub s i)`: the suffix of `s` from position `i` (P4.3 substring) — a
     *  fresh native reference whose content is `(seq.extract ...)`. */
    private fun strsubOf(s: SExpr, i: SExpr): SExpr {
        if (options.mode == VerificationMode.UNBOUNDED) {
            val content = strContentOf(s)
            val len = term.list(null, intSort, term.symbol("seq.len"), content)
            return freshStringConst(
                term.list(null, stringSeqType, term.symbol("seq.extract"), content, i, term.subtract(len, i))
            )
        }
        ensureStringModel("substring")
        return term.list(null, SmtType.JAVA_OBJECT, term.symbol("strsub"), s, i)
    }

    /** `(strsub2 s i j)`: the slice `s[i, j)` (P4.3 substring) — a fresh native
     *  reference whose content is `(seq.extract ...)`. */
    private fun strsub2Of(s: SExpr, i: SExpr, j: SExpr): SExpr {
        if (options.mode == VerificationMode.UNBOUNDED) {
            return freshStringConst(
                term.list(
                    null, stringSeqType, term.symbol("seq.extract"),
                    strContentOf(s), i, term.subtract(j, i)
                )
            )
        }
        ensureStringModel("substring")
        return term.list(null, SmtType.JAVA_OBJECT, term.symbol("strsub2"), s, i, j)
    }

    /** `(strpre s t)`: true iff `t` is a prefix of `s` (P4.3 startsWith) — the
     *  native `(seq.prefixof (strContent t) (strContent s))` in UNBOUNDED mode. */
    private fun strpreOf(s: SExpr, t: SExpr): SExpr {
        if (options.mode == VerificationMode.UNBOUNDED) {
            return term.list(null, SmtType.BOOL, term.symbol("seq.prefixof"), strContentOf(t), strContentOf(s))
        }
        ensureStringModel("startsWith")
        return term.list(null, SmtType.BOOL, term.symbol("strpre"), s, t)
    }

    /** `(strrep s a b)`: `s` with every occurrence of character `a` replaced by
     *  character `b` (P4.3 replace(char, char)). */
    private fun strrepOf(s: SExpr, a: SExpr, b: SExpr): SExpr {
        ensureStringModel("replace")
        return term.list(null, SmtType.JAVA_OBJECT, term.symbol("strrep"), s, a, b)
    }

    /**
     * Declares the reference constant for a distinct string literal (the allocator
     * adds the `declare-const`): the literal is a *non-null* object and, under
     * `--check-string-index`, its runtime length/content is bound.
     */
    private fun bindStringLiteral(v: SExpr, value: String) {
        query.addAssert(term.nonNull(v))
        if (options.checkStringIndex) {
            if (options.mode == VerificationMode.UNBOUNDED) {
                // bind the literal's whole content natively: a unit chain over
                // `seq.empty` (a single ground equality, no strval declarations)
                var content: SExpr = emptySeqTerm()
                for (ch in value) {
                    content = term.list(
                        null, stringSeqType, term.symbol("seq.++"),
                        content,
                        term.list(
                            null, stringSeqType, term.symbol("seq.unit"),
                            translator.makeInt(java.math.BigInteger.valueOf(ch.code.toLong()))
                        )
                    )
                }
                query.addAssert(equality(strContentOf(v), content))
            } else {
                query.addAssert(equality(stringLengthOf(v), translator.makeInt(value.length.toLong())))
                // bind the literal's per-position content so literal-based proofs
                // (`s.startsWith("ab")`, `"ab".charAt(i) == 'a'`, slice reads, ...)
                // discharge through the model's char reads
                ensureStringModel("charAt")
                for ((i, c) in value.withIndex()) {
                    query.addAssert(
                        equality(
                            term.list(
                                null, intSort, term.symbol("strval"), v,
                                translator.makeInt(java.math.BigInteger.valueOf(i.toLong()))
                            ),
                            translator.makeInt(java.math.BigInteger.valueOf(c.code.toLong()))
                        )
                    )
                }
            }
        }
    }

    private fun fun2(name: String, a: String, b: String, ret: String) =
        query.addCommand(
            term.command(
                "declare-fun", term.symbol(name),
                SList(null, null, listOf(term.symbol(a), term.symbol(b))), term.symbol(ret)
            )
        )

    private fun typeSortName(qualified: String): String = "sort_" + qualified.replace('.', '_').lowercase()

    /** True if the SMT type denotes a reference (object) value of the Java hierarchy. */
    private fun isRefType(t: SmtType): Boolean = t === SmtType.JAVA_OBJECT

    /** Declares a reference-typed constant with the `U` sort of the hierarchy. */
    private fun declareRef(name: String, key: String, jType: ResolvedType?): SExpr {
        query.addCommand(
            term.command("declare-const", term.symbol(name), term.symbol("U"))
        )
        val v = term.variable(SmtType.JAVA_OBJECT, jType, name)
        env[key] = v
        envTypes[key] = SmtType.JAVA_OBJECT
        envJavaTypes[key] = jType
        return v
    }

    /** Declares parameters, `this` and the member variables. */
    private fun datatypeSortOrNull(type: com.github.javaparser.ast.type.Type): SmtType? =
        if (type is JmlLogicType || type.asString().startsWith("\\")) {
            logicSort(type, type)
        } else {
            datatypeEncoder?.takeIf { it.isDatatypeType(type) }?.sortOf(type)
        }

    /**
     * The SMT sort of a JML logic type: `\seq` is the sequence sort of
     * [JmlSeqState] (integer elements) and `\bigint` the mathematical integers.
     * Both need UNBOUNDED mode; the other logic types are not modeled.
     */
    private fun logicSort(type: com.github.javaparser.ast.type.Type, at: Node): SmtType {
        // the parser keeps a ghost field's `\seq` as a class type named `\seq`
        val logic = (type as? JmlLogicType)?.type
            ?: JmlLogicType.Primitive.entries.firstOrNull { it.jmlSymbol() == type.asString() }
        val unbounded = options.mode == VerificationMode.UNBOUNDED
        return when {
            logic == JmlLogicType.Primitive.SEQ && unbounded -> {
                seqState.ensureDeclared(query)
                JmlSeqState.SORT
            }

            logic == JmlLogicType.Primitive.BIGINT && unbounded -> SmtType.INT

            else -> throw UnsupportedFeatureException(
                "unsupported: type `$type`" +
                    if (logic != null && !unbounded) " in BOUNDED mode (use --mode unbounded)" else "",
                at.range.orElse(null)
            )
        }
    }

    private fun setupContext() {
        val callable = ctx.callable
        val isStatic = callable.isStatic
        if (!isStatic) {
            declareRef("this", "this", null)
            query.addAssert(term.nonNull(term.makeThis()))
        }
        for (p in callable.parameters) {
            val key = p.nameAsString
            declaredLocals.add(key)
            val datatypeSort = datatypeSortOrNull(p.type)
            val jType = if (datatypeSort == null) resolveType(p.type) else null
            val sType = datatypeSort ?: safeType(jType)
            if (isRefType(sType)) {
                declareRef(key, key, jType)
            } else {
                query.declareConst(key, sType)
                env[key] = term.variable(sType, jType, key)
                envTypes[key] = sType
                envJavaTypes[key] = jType
            }
        }
        // P2.2: constant field initializers. `foldFieldConstants` folds the
        // enclosing type's initializers in declaration order (JLS 8.3.3: an
        // initializer sees only *earlier*-declared fields). `static final`
        // constants are pinned to their slot at entry, and `final` instance
        // constants for methods. Constructors pin no instance slot: their fields
        // start at the JLS defaults and the initializers are then executed (P2.3,
        // `assumeInstanceFieldDefaults` + `runInstanceInitializers`), so a forward
        // reference reads the default instead of the eventual value.
        val fieldConsts = foldFieldConstants()
        for (field in ctx.enclosingType.fields + ghostFields) {
            for (v in field.variables) {
                val key = if (field.isStatic) v.nameAsString else "this." + v.nameAsString
                val datatypeSort = datatypeSortOrNull(v.type)
                val jType = if (datatypeSort == null) resolveType(v.type) else null
                val sType = datatypeSort ?: safeType(jType)
                if (isRefType(sType)) {
                    declareRef(key, key, jType)
                } else {
                    query.declareConst(key, sType)
                    env[key] = term.variable(sType, jType, key)
                    envTypes[key] = sType
                    envJavaTypes[key] = jType
                }
                if (field.isStatic) {
                    // make the field also visible under its bare name
                    env[v.nameAsString] = env[key]!!
                    envTypes[v.nameAsString] = sType
                }
                val c = fieldConsts[v.nameAsString]
                if (c != null && bindFieldConstant(field, sType)) {
                    // pin the slot's entry value where the language guarantees it:
                    // `static final` constants for every callable, `final` instance
                    // constants for methods (constructors execute the initializers
                    // instead of pinning, see runInstanceInitializers)
                    val valTerm = when (c) {
                        is FieldConst.Bool ->
                            if (sType === SmtType.BOOL) term.makeBoolean(c.value) else null

                        is FieldConst.Num -> fieldNumTerm(c, jType, sType)
                    }
                    if (valTerm != null) query.addAssert(equality(env[key]!!, valTerm))
                }
            }
        }
        // return flag and result variable
        env[ExprTranslator.RET] = term.makeFalse()
        env[ExprTranslator.EXC] = term.makeFalse()
        env[ExprTranslator.EXCVAL] = term.makeNull()
        envTypes[ExprTranslator.EXC] = SmtType.BOOL
        envTypes[ExprTranslator.EXCVAL] = SmtType.JAVA_OBJECT
        val returnType = checkedReturnType(callable)
        if (returnType != null) {
            val sType = safeType(returnType)
            declareSmtConst(ExprTranslator.RESULT, sType)
            env[ExprTranslator.RESULT] = term.variable(sType, returnType, ExprTranslator.RESULT)
            envTypes[ExprTranslator.RESULT] = sType
        }
        // P4.2: array references are nullable by default; `non_null`-declared
        // parameters are the caller's implicit `requires a != null`, and non-null
        // fields are the type invariant — both are assumed at entry. In a
        // constructor the instance fields inherit the *parent class* invariants
        // only; this class's own non-null fields must be established by the body.
        val assumeInstanceFields = ctx.callable !is ConstructorDeclaration
        for (key in nonNullEntryKeys) {
            if (key.startsWith("this.") && !assumeInstanceFields) continue
            val slot = env[key] ?: continue
            if (slot.smtType is SmtType.Array) query.addAssert(nonNullArray(slot))
        }
        for (v in env.values.toList()) {
            if (v.smtType is SmtType.Array) assumeLengthNonNeg(v)
        }
        oldEnv.putAll(env)
    }

    /**
     * Asserts the JLS default value of every instance field at constructor entry.
     * Fields are default-initialized (JLS 8.3.3/12.5) before the instance field
     * initializers and initializer blocks run, so a forward reference reads `0` /
     * `false` / `null`, not the eventual initializer value. This is also what makes
     * a constructor's `requires f == 0` meaningful instead of contradicted by a
     * constant pin.
     *
     * Datatype/record-sorted fields have no modelled default value, so they stay
     * unconstrained (a sound over-approximation).
     */
    private fun assumeInstanceFieldDefaults() {
        for (field in ctx.enclosingType.fields) {
            if (field.isStatic) continue
            for (v in field.variables) {
                val slot = env["this." + v.nameAsString] ?: continue
                val zero =
                    when (val type = slot.smtType) {
                        is SmtType.BitVec -> term.makeBitvector(type.width, BigInteger.ZERO)
                        SmtType.INT -> translator.makeInt(BigInteger.ZERO)
                        SmtType.FP32, SmtType.FP64 -> term.fpZero(type)
                        SmtType.BOOL -> term.makeBoolean(false)
                        SmtType.JAVA_OBJECT -> term.makeNull()
                        is SmtType.Array -> nullArrayValue(type)
                        else -> null
                    } ?: continue
                query.addAssert(equality(slot, zero))
            }
        }
    }

    /**
     * Executes the enclosing type's *instance* field initializers and instance
     * initializer blocks in textual declaration order (JLS 12.5), immediately
     * before the constructor body. Only constructors run these: an ordinary method
     * may observe a receiver built by any constructor (which can overwrite the
     * fields afterwards), and static initializer blocks are not modeled at all —
     * both stay sound over-approximations.
     *
     * [normalizer] is shared with the constructor body so synthetic loop/break IDs
     * (`$brkN`, `$cntN`) cannot collide across the two normalisation passes.
     */
    private fun runInstanceInitializers(normalizer: Normalizer) {
        for (member in ctx.enclosingType.members) {
            when (member) {
                is FieldDeclaration -> {
                    if (member.isStatic) continue
                    for (v in member.variables) {
                        val init = v.initializer.orElse(null) ?: continue
                        val target = NfField("this", "this." + v.nameAsString)
                        exec(listOf(NfAssign(target, init)).withOrigin(v), term.makeTrue(), Mode.Real)
                    }
                }

                is InitializerDeclaration -> {
                    if (member.isStatic) continue
                    exec(normalizer.normalize(member.body), term.makeTrue(), Mode.Real)
                }

                else -> {}
            }
        }
    }

    //region constant field initializers (P2.2)
    /** A constant-folded value of a field initializer (P2.2): only JLS-style
     *  constant expressions and same-class references into earlier-declared
     *  constant fields are folded; everything else (method calls, non-constant
     *  reads, casts, forward references) stays unconstrained — the folder never
     *  approximates an unmodeled value. */
    private sealed interface FieldConst {
        /** A numeric constant. [asLong] marks an expression of JLS `long` type
         *  (operands promote to 64-bit arithmetic, JLS 5.6.2); 32-bit semantics
         *  apply otherwise. The value always lies in the signed range of its type:
         *  every intermediate operation is checked, so the folded value never
         *  wraps — it is the exact Java value (also in BOUNDED mode, where the
         *  bit-vector encoding would wrap differently). */
        data class Num(val value: BigInteger, val asLong: Boolean) : FieldConst

        data class Bool(val value: Boolean) : FieldConst
    }

    /** Folds the enclosing type's field initializers in textual declaration order.
     *  Only *earlier*-declared fields are visible to the fold (JLS 8.3.3 runs
     *  initializers textually), so a forward reference never leaks a value that
     *  Java would still see as the default. */
    private fun foldFieldConstants(): Map<String, FieldConst> {
        val consts = LinkedHashMap<String, FieldConst>()
        for (field in ctx.enclosingType.fields) {
            for (v in field.variables) {
                val init = v.initializer.orElse(null) ?: continue
                val c = foldFieldConst(init) { name -> consts[name] }
                if (c != null) consts[v.nameAsString] = c
            }
        }
        return consts
    }

    private fun foldFieldConst(e: Expression, lookup: (String) -> FieldConst?): FieldConst? =
        when (e) {
            is IntegerLiteralExpr -> intLiteralConst(e)

            is LongLiteralExpr -> longLiteralConst(e)

            is CharLiteralExpr -> FieldConst.Num(BigInteger.valueOf(e.asChar().code.toLong()), false)

            is BooleanLiteralExpr -> FieldConst.Bool(e.value)

            is UnaryExpr -> foldUnaryConst(e, lookup)

            is BinaryExpr -> foldBinaryConst(e, lookup)

            is NameExpr -> lookup(e.nameAsString)

            is EnclosedExpr -> foldFieldConst(e.inner, lookup)

            // `this.f` in an instance initializer names the same field as `f`
            is FieldAccessExpr ->
                if (e.scope is ThisExpr) lookup(e.nameAsString) else null

            else -> null
        }

    /** Parses an `int` literal with JLS 3.10.1 typing: decimal literals are
     *  non-negative and `long` when the value exceeds 2^31-1; hex/octal/binary
     *  literals fit 32 bits (two's complement) as `int`, else 64 bits as `long`. */
    private fun intLiteralConst(n: IntegerLiteralExpr): FieldConst.Num? {
        val text = n.value.replace("_", "")
        val decimal: Boolean
        val radix: Int
        val digits: String
        when {
            text.startsWith("0x", ignoreCase = true) -> {
                decimal = false; radix = 16; digits = text.substring(2)
            }

            text.startsWith("0b", ignoreCase = true) -> {
                decimal = false; radix = 2; digits = text.substring(2)
            }

            text.length > 1 && text.startsWith("0") -> {
                decimal = false; radix = 8; digits = text.substring(1)
            }

            else -> {
                decimal = true; radix = 10; digits = text
            }
        }
        val v = try { BigInteger(digits, radix) } catch (e: NumberFormatException) { return null }
        return if (decimal) {
            when {
                v <= I32_MAX -> FieldConst.Num(v, false)
                v <= I64_MAX -> FieldConst.Num(v, true)
                else -> null
            }
        } else {
            when {
                v.bitLength() <= 32 -> FieldConst.Num(twosComplement(v, 32), false)
                v.bitLength() <= 64 -> FieldConst.Num(twosComplement(v, 64), true)
                else -> null
            }
        }
    }

    /** Parses a `long` literal: the digits fit 64 bits and are interpreted in
     *  two's complement (so `0xffffffffffffffffL` is `-1L`). */
    private fun longLiteralConst(n: LongLiteralExpr): FieldConst.Num? {
        var text = n.value.replace("_", "")
        if (text.endsWith("l", ignoreCase = true)) text = text.dropLast(1)
        val radix: Int
        val digits: String
        when {
            text.startsWith("0x", ignoreCase = true) -> {
                radix = 16; digits = text.substring(2)
            }

            text.startsWith("0b", ignoreCase = true) -> {
                radix = 2; digits = text.substring(2)
            }

            text.length > 1 && text.startsWith("0") -> {
                radix = 8; digits = text.substring(1)
            }

            else -> {
                radix = 10; digits = text
            }
        }
        val v = try { BigInteger(digits, radix) } catch (e: NumberFormatException) { return null }
        if (v.bitLength() > 64) return null
        return FieldConst.Num(twosComplement(v, 64), true)
    }

    private fun foldUnaryConst(e: UnaryExpr, lookup: (String) -> FieldConst?): FieldConst? {
        val inner = foldFieldConst(e.expression, lookup) ?: return null
        return when (e.operator) {
            UnaryExpr.Operator.PLUS -> inner as? FieldConst.Num

            UnaryExpr.Operator.MINUS -> {
                val n = inner as? FieldConst.Num ?: return null
                val v = n.value.negate()
                if (fitsKind(n.asLong, v)) FieldConst.Num(v, n.asLong) else null
            }

            UnaryExpr.Operator.LOGICAL_COMPLEMENT ->
                (inner as? FieldConst.Bool)?.let { FieldConst.Bool(!it.value) }

            UnaryExpr.Operator.BITWISE_COMPLEMENT -> {
                val n = inner as? FieldConst.Num ?: return null
                val v = n.value.not()
                if (fitsKind(n.asLong, v)) FieldConst.Num(v, n.asLong) else null
            }

            else -> null
        }
    }

    private fun foldBinaryConst(e: BinaryExpr, lookup: (String) -> FieldConst?): FieldConst? {
        // `>>>` is refused: its result differs between the untouched mathematical
        // encoding (UNBOUNDED) and Java's 32-bit pattern (BOUNDED)
        if (e.operator == BinaryExpr.Operator.UNSIGNED_RIGHT_SHIFT) return null
        val l = foldFieldConst(e.left, lookup) ?: return null
        val r = foldFieldConst(e.right, lookup) ?: return null
        if (l is FieldConst.Bool && r is FieldConst.Bool) {
            return when (e.operator) {
                BinaryExpr.Operator.AND -> FieldConst.Bool(l.value && r.value)
                BinaryExpr.Operator.OR -> FieldConst.Bool(l.value || r.value)
                BinaryExpr.Operator.EQUALS -> FieldConst.Bool(l.value == r.value)
                BinaryExpr.Operator.NOT_EQUALS -> FieldConst.Bool(l.value != r.value)
                else -> null
            }
        }
        if (l !is FieldConst.Num || r !is FieldConst.Num) return null
        // binary numeric promotion (JLS 5.6.2): long wins over int/narrow
        val asLong = l.asLong || r.asLong
        val x = l.value
        val y = r.value
        fun fits(v: BigInteger) = fitsKind(asLong, v)
        fun num(v: BigInteger) = if (fits(v)) FieldConst.Num(v, asLong) else null
        return when (e.operator) {
            BinaryExpr.Operator.PLUS -> num(x.add(y))
            BinaryExpr.Operator.MINUS -> num(x.subtract(y))
            BinaryExpr.Operator.MULTIPLY -> num(x.multiply(y))
            BinaryExpr.Operator.DIVIDE -> if (y.signum() == 0) null else num(x.divide(y))
            BinaryExpr.Operator.REMAINDER -> if (y.signum() == 0) null else num(x.remainder(y))
            BinaryExpr.Operator.LEFT_SHIFT -> shiftConst(x, y, asLong, left = true)
            BinaryExpr.Operator.SIGNED_RIGHT_SHIFT -> shiftConst(x, y, asLong, left = false)
            BinaryExpr.Operator.BINARY_AND -> num(x.and(y))
            BinaryExpr.Operator.BINARY_OR -> num(x.or(y))
            BinaryExpr.Operator.XOR -> num(x.xor(y))
            BinaryExpr.Operator.LESS -> FieldConst.Bool(x < y)
            BinaryExpr.Operator.LESS_EQUALS -> FieldConst.Bool(x <= y)
            BinaryExpr.Operator.GREATER -> FieldConst.Bool(x > y)
            BinaryExpr.Operator.GREATER_EQUALS -> FieldConst.Bool(x >= y)
            BinaryExpr.Operator.EQUALS -> FieldConst.Bool(x == y)
            BinaryExpr.Operator.NOT_EQUALS -> FieldConst.Bool(x != y)
            else -> null
        }
    }

    /** Java `<<` / `>>` on a constant: the shift distance is masked to 31 (int) or
     *  63 (long, JLS 15.19), and the exact mathematical result is kept only when
     *  it still fits the operand's signed range — a wrapping shift like `1 << 31`
     *  is left unconstrained instead of being pinned to a mode-dependent value. */
    private fun shiftConst(x: BigInteger, y: BigInteger, asLong: Boolean, left: Boolean): FieldConst.Num? {
        val mask = if (asLong) 63 else 31
        val n = (y.longValueExact() and mask.toLong()).toInt()
        val v = if (left) x.shiftLeft(n) else x.shiftRight(n)
        return if (fitsKind(asLong, v)) FieldConst.Num(v, asLong) else null
    }

    private fun fitsKind(asLong: Boolean, v: BigInteger): Boolean =
        if (asLong) v in I64_MIN..I64_MAX else v in I32_MIN..I32_MAX

    /** Two's-complement interpretation of a [bits]-bit pattern ([v] is non-negative). */
    private fun twosComplement(v: BigInteger, bits: Int): BigInteger {
        val width = BigInteger.ONE.shiftLeft(bits)
        return if (v.testBit(bits - 1)) v.subtract(width) else v
    }

    /**
     * Whether a folded field constant is bound at entry. The entry value is only
     * pinned where *every* legal execution reaches the entry state with that
     * value:
     *  - `static final` constants hold for any callable (the class initializer
     *    runs before every use and `final` prevents later writes);
     *  - a `final` instance constant holds for every instance method (no
     *    constructor can rewrite a `final`-with-initializer field);
     *  - constructors pin *no* instance field: fields start at the JLS defaults
     *    (see [assumeInstanceFieldDefaults]) and the instance initializers are then
     *    executed in textual order (see [runInstanceInitializers]). A pin here
     *    would be unsound for a forward reference (`int a = this.b + 1; int b = 5`
     *    reads the default 0, not 5);
     *  - mutable static fields are never bound (another method may have written
     *    them before entry); mutable instance fields are never bound in methods (a
     *    competing constructor may have overwritten them); reference-typed fields
     *    stay unconstrained.
     */
    private fun bindFieldConstant(field: com.github.javaparser.ast.body.FieldDeclaration, sType: SmtType): Boolean {
        if (sType === SmtType.JAVA_OBJECT) return false // reference slots stay unconstrained
        return when {
            field.isStatic -> field.isFinal

            // Instance fields are default-initialized at constructor entry and then
            // run through `runInstanceInitializers`; pinning the eventual constant
            // here would be unsound for forward references (`int a = this.b + 1;
            // int b = 5` reads the default 0, not 5).
            ctx.callable is ConstructorDeclaration -> false

            field.isFinal -> !ctx.callable.isStatic

            else -> false
        }
    }

    /** The SMT literal for a folded numeric constant, matching the slot's sort;
     *  `null` when the value cannot be represented in the field's declared type
     *  (defensive: valid Java never produces such a constant initializer). */
    private fun fieldNumTerm(c: FieldConst.Num, jType: ResolvedType?, sType: SmtType?): SExpr? {
        val p = jType as? ResolvedPrimitiveType ?: return null
        val inRange = when (p) {
            ResolvedPrimitiveType.BYTE -> c.value in I8_MIN..I8_MAX
            ResolvedPrimitiveType.SHORT -> c.value in I16_MIN..I16_MAX
            ResolvedPrimitiveType.CHAR -> c.value >= BigInteger.ZERO && c.value <= U16_MAX
            ResolvedPrimitiveType.INT -> c.value in I32_MIN..I32_MAX
            ResolvedPrimitiveType.LONG -> c.value in I64_MIN..I64_MAX
            else -> false
        }
        if (!inRange) return null
        return when (sType) {
            is SmtType.BitVec -> term.makeBitvector(sType.width, c.value)
            SmtType.INT -> term.makeInt(c.value.toString())
            else -> null
        }
    }
    //endregion

    private fun isBoxedType(t: ResolvedType): Boolean {
        val id = try {
            (t as? com.github.javaparser.resolution.types.ResolvedReferenceType)?.qualifiedName
        } catch (e: Exception) {
            null
        }
        return id in setOf(
            "java.lang.Integer", "java.lang.Long", "java.lang.Boolean", "java.lang.Character",
            "java.lang.Short", "java.lang.Byte", "java.lang.Float", "java.lang.Double"
        )
    }

    /**
     * Returns the callable's resolved result type, rejecting boxed types with the
     * same structured diagnostic used for boxed parameters/locals/fields — for a
     * directly verified callable and, with [CallStrategy.INLINE], a spliced
     * callee. Constructors have no result.
     */
    private fun checkedReturnType(callable: CallableDeclaration<*>): ResolvedType? {
        val returnType = returnTypeOf(callable) ?: return null
        val range = if (callable is MethodDeclaration) {
            callable.type.range.orElse(callable.range.orElse(null))
        } else {
            callable.range.orElse(null)
        }
        rejectBoxed(returnType, range)
        return returnType
    }

    private fun returnTypeOf(callable: CallableDeclaration<*>): ResolvedType? {
        if (callable is MethodDeclaration) {
            return try {
                callable.type.resolve()
            } catch (e: Exception) {
                null
            }
        }
        return null // constructors have no result
    }

    private fun describeType(t: ResolvedType): String = try {
        t.describe()
    } catch (e: Exception) {
        t.toString()
    }

    private fun resolveType(t: com.github.javaparser.ast.type.Type): ResolvedType? = try {
        t.resolve()
    } catch (e: Exception) {
        null
    }

    private fun safeType(jType: ResolvedType?): SmtType {
        val t = try {
            // fall back to the mode's `int` encoding: BV32 in BOUNDED, Int in
            // UNBOUNDED — the raw SmtType.INT sort is ill-sorted next to BV32
            if (jType != null) translator.getType(jType) else translator.getType(ResolvedPrimitiveType.INT)
        } catch (e: Exception) {
            translator.getType(ResolvedPrimitiveType.INT)
        }
        if (t is SmtType.Array) ensureLengthFn(t)
        return t
    }

    /** The mode's integer sort used for array indices/dimensions (BV32 in BOUNDED). */
    private fun modelIntSort(): SmtType = translator.getType(ResolvedPrimitiveType.INT)

    /** Promotes an array index/size expression to the model's int sort (JLS array
     *  index unary promotion; byte/short/char become BV32 in BOUNDED mode). */
    private fun promoteToModelInt(v: SExpr): SExpr {
        val target = modelIntSort()
        if (v.smtType == target) return v
        return try {
            translator.convert(v, target)
        } catch (e: Exception) {
            v
        }
    }

    /** The zero literal of [like]'s own integer sort, so comparisons with wide
     *  (long/BV64) or narrow operands stay well-sorted. */
    private fun zeroLike(like: SExpr): SExpr = when (val t = like.smtType) {
        is SmtType.BitVec -> term.makeBitvector(t.width, java.math.BigInteger.ZERO)
        SmtType.INT -> translator.makeInt(java.math.BigInteger.ZERO)
        else -> translator.makeInt(java.math.BigInteger.ZERO)
    }

    /**
     * Java numeric conversion of [v] to the bit-vector width of [target]
     * (JLS 5.1.2 widening / 5.1.3 narrowing): widening sign-extends — `char`
     * zero-extends, it is unsigned — and narrowing keeps the low-order bits, the
     * Java wrap-around (`(byte) 300 == 44`). The IEEE-754 `float`/`double`
     * conversions are delegated to the arithmetic translator (see
     * [ArithmeticTranslator.convert]): `int`/`long` → FP rounds, `float` →
     * `double` is exact, and FP → integer saturates. Non-numeric targets
     * (booleans, references, arrays) pass through unchanged.
     */
    private fun convertTo(v: SExpr, target: SmtType?): SExpr {
        if (target == null) return v
        return translator.convert(v, target)
    }

    /**
     * Guard for a store into an array-typed location: the flat model keeps array
     * slots as SMT arrays, so the already-translated right-hand side must be an
     * array value (or the literal `null`, mapped to the per-sort null-array
     * constant). A `U`-sorted reference — e.g. `data = (int[]) o`, whose cast is a
     * `cast` application over the object universe — cannot be related to the SMT
     * array without an unsound model, and emitting the equality would be
     * ill-sorted. Reject it with a source-anchored diagnostic instead.
     */
    private fun requireArraySortedArrayStore(
        target: SmtType?,
        v: SExpr,
        origin: com.github.javaparser.ast.Node?,
        rhs: com.github.javaparser.ast.expr.Expression,
    ) {
        if (target !is SmtType.Array) return
        if ((v as? SAtom)?.value == "null") return
        if (v.smtType is SmtType.Array) return
        throw UnsupportedFeatureException(
            "assigning a non-array-sorted reference to an array location is not modeled: '$rhs'",
            origin?.range?.orElse(null)
        )
    }

    /** SMT-level print of an array sort: element/index sorts whose value universe
     *  is the reference hierarchy print as `U` (the declared `U` sort), everything
     *  else through the generic type printer — `term.type` alone would emit the
     *  never-declared `Object` placeholder for reference-typed elements. */
    private fun arraySortTerm(t: SmtType.Array): SExpr = SList(
        null, null,
        listOf(term.symbol("Array"), arraySortComponent(t.from), arraySortComponent(t.to))
    )

    private fun arraySortComponent(t: SmtType): SExpr =
        if (t is SmtType.Array) {
            arraySortTerm(t)
        } else if (t === SmtType.JAVA_OBJECT) {
            term.symbol("U")
        } else {
            term.type(t)
        }

    /** Content-sort tag for per-sort function names (`$arrayref_…`, `$null_array_…`,
     *  `bv$length_…`): distinct array element sorts get distinct signatures. */
    private fun tagOf(arr: SmtType.Array): String =
        arr.toString().filter { ch: Char -> ch.isLetterOrDigit() }

    /** The per-sort array-length function name: the bare `int$length`/`bv$length`
     *  keeps int arrays stable, other element sorts (e.g. `U` for `Box[]`) get a
     *  distinct `_<tag>` signature because SMT-LIB forbids overloading. */
    private fun lengthFnName(arr: SmtType.Array): String {
        val unbounded = options.mode == VerificationMode.UNBOUNDED
        val base = if (unbounded) "int\$length" else "bv\$length"
        val to = arr.to
        val isIntArray = (unbounded && to === SmtType.INT) || (!unbounded && to === SmtType.BV32)
        return if (isIntArray) base else base + "_" + tagOf(arr)
    }

    private val lengthFns = HashSet<String>()

    /** Per-verification counter for anonymous array constants: fresh per [Vcg]
     *  instance so identical inputs produce identical queries (deterministic
     *  goldens) while names stay unique within the query text. */
    private val anonArrayCounter = java.util.concurrent.atomic.AtomicInteger()

    private val nonNegLengthTerms = HashSet<String>()

    /** Declares the array-length function for [arr]'s element sort once per sort,
     *  together with its `length >= 0` axiom. Called eagerly for every array-typed
     *  location so the function precedes any use in the query stream, and on demand
     *  from [arrayLengthOf].
     *
     *  Java array lengths are always non-negative; without this the bit-vector
     *  length may take a huge negative value that passes `len <= 4` under signed
     *  comparison, turning e.g. a binary search bound into nonsense. This is a
     *  guarded-free quantifier that E-matching instantiates only on `length`
     *  terms, so it stays cheap (unlike a quantified store-preservation axiom,
     *  which made the solver answer `unknown` on simple queries). */
    private fun ensureLengthFn(arr: SmtType.Array) {
        val name = lengthFnName(arr)
        if (!lengthFns.add(name)) return
        val unbounded = options.mode == VerificationMode.UNBOUNDED
        val ret = if (unbounded) SmtType.INT else SmtType.BV32
        query.addCommand(
            term.command(
                "declare-fun",
                term.symbol(name),
                SList(null, null, listOf(arraySortTerm(arr))),
                term.type(ret)
            )
        )
    }

    /** Asserts `length(arr) >= 0` for an existing array value. The former global
     *  axiom over all array values contradicted a fresh `new T[negativeDim]`
     *  binding and made every following obligation vacuous; non-negativity is now
     *  assumed per array location (a fresh creation gets it from its own dimension
     *  equality only when the dimension is non-negative). */
    private fun assumeLengthNonNeg(arr: SExpr) {
        val a = arr.smtType as? SmtType.Array ?: return
        if (arr.toString().startsWith("fld$")) return
        // Field maps are encoded with the same SMT array sort shape but their
        // index is the reference sort U, not the model integer sort of a Java
        // array: never apply the array-length function to them.
        if (a.from === SmtType.JAVA_OBJECT) return
        val key = arr.toString()
        if (!nonNegLengthTerms.add(key)) return
        val zero = if (options.mode == VerificationMode.UNBOUNDED) {
            translator.makeInt(java.math.BigInteger.ZERO)
        } else {
            term.makeBitvector(32, java.math.BigInteger.ZERO)
        }
        ensureLengthFn(a)
        query.addAssert(term.greaterOrEquals(arrayLengthOf(arr), zero, true))
    }

    /** Length term of [arr]: `bv$length`/`int$length` on int arrays, the per-sort
     *  `_<tag>` variant otherwise (object arrays have a distinct signature).
     *
     *  The declared length function is used directly in both modes. A BOUNDED
     *  `\sum` query used to fold an array symbol's length into an implicit
     *  `$len_<symbol>` constant, but that constant was not declared (Z3 reports
     *  `unknown constant` and drops every assertion that mentions it) and was at
     *  best tied only to `>= 0`, so a sum bounded by `a.length` could not use the
     *  known length. The fold is gone: the function application is the real
     *  length and the array/length constraints already in the query apply to it. */
    private fun arrayLengthOf(arr: SExpr): SExpr {
        val a = arr.smtType as? SmtType.Array
        if (a == null) return translator.arrayLength(arr)
        ensureLengthFn(a)
        val unbounded = options.mode == VerificationMode.UNBOUNDED
        val ret = if (unbounded) SmtType.INT else SmtType.BV32
        return term.list(null, ret, term.symbol(lengthFnName(a)), arr)
    }

    /**
     * Declared heap selector functions for instance fields, keyed by field name.
     * Each is `(declare-fun <Class>.<field> (U) <ret>)`, applied to an arbitrary
     * receiver to read `o.field` (see [fieldRead]).
     */
    private val instanceFieldSelectors = HashMap<String, String>()

    /** The field-selector function name for an instance field, declaring it lazily.
     *  [declaringType] is the resolved declaring class qualified name: same-named,
     *  same-sort fields hidden in a subclass must map to distinct selectors (a
     *  selector is a storage slot on the declaring type, not on the field's value
     *  type). */
    private fun fieldSelector(
        fieldName: String,
        retType: SmtType,
        jType: ResolvedType?,
        declaringType: String? = null,
    ): String {
        val qualifier = declaringType ?: try {
            (jType as? ResolvedReferenceType)?.qualifiedName ?: jType?.describe()
        } catch (e: Exception) {
            null
        } ?: retType.toString()
        val key = "$fieldName|$qualifier|$retType"
        instanceFieldSelectors[key]?.let { return it }
        val safeQualifier = qualifier.replace(Regex("[^A-Za-z0-9_]"), "_")
        val fn = "\$field__${safeQualifier}_$fieldName"
        query.addCommand(
            term.command(
                "declare-fun", term.symbol(fn),
                SList(null, null, listOf(term.symbol("U"))),
                if (retType === SmtType.JAVA_OBJECT) term.symbol("U") else term.type(retType)
            )
        )
        instanceFieldSelectors[key] = fn
        return fn
    }

    /** The declaring class qualified name of `receiver.field`, preferring the
     *  resolved receiver static type (so `Base.x` and `Sub.x` on the same receiver
     *  get distinct selectors). */
    private fun fieldDeclaringQualifier(receiver: SExpr, scopeText: String, field: String): String? {
        val ref = receiver.javaType as? ResolvedReferenceType
        val declaration = try {
            if (ref != null) {
                ref.typeDeclaration.orElse(null)?.getField(field) ?: fieldDeclarationOf(ref, field)
            } else if (scopeText == "this") {
                ctx.enclosingType.resolve().getField(field)
            } else {
                null
            }
        } catch (e: Exception) {
            null
        }
        return try {
            declaration?.declaringType()?.qualifiedName
        } catch (e: Exception) {
            null
        }
    }

    /** Per-case requires terms, translated against the *entry* (pre-state)
     *  environment in [assumeRequires] and reused as the per-case guards in
     *  [checkPostcondition], so the guards always speak about the values that held
     *  at method entry (never the post-body, post-havoc state). */
    private var entryCaseRequires: List<List<SExpr>> = emptyList()

    private fun assumeRequires() {
        // Multiple spec cases are disjunctive (JML): the method is only obliged to be
        // well-behaved when the caller picks some case, so the entry assumption is the
        // disjunction of the per-case requires (`R_1 \/ R_2 \/ ...`); a spec case
        // without a requires clause is `true` and makes the disjunction trivial. The
        // per-case postcondition obligations are then guarded by their own requires
        // (see [checkPostcondition]).
        entryCaseRequires = ctx.contracts.map { case ->
            clauseExprs(case, REQUIRES).map { translatorOf(it).tr(it) }
        }
        // A spec case without a requires clause is `true`, so the disjunction over
        // all cases is trivially true: add NO global assumption at all. Dropping the
        // empty case instead would silently assert the remaining cases' requires
        // and make the body vacuous for callers that select the empty case.
        if (entryCaseRequires.isNotEmpty() && entryCaseRequires.all { it.isNotEmpty() }) {
            val disjunction = entryCaseRequires
                .map { r -> r.reduce { a, b -> term.and(a, b) } }
                .reduce { a, b -> term.or(a, b) }
            query.addAssert(disjunction)
        }
        assumeClassInvariant()
    }

    /**
     * JML entry semantics: a non-helper instance method may assume the
     * statically-visible class invariants of the enclosing instance
     * (`\invariant_for(this)`). Constructors assume nothing (fields are not yet
     * initialized) and static methods have no enclosing instance.
     */
    private fun assumeClassInvariant() {
        if (isHelper || ctx.callable.isStatic || ctx.callable is ConstructorDeclaration) return
        invariantForThisTerm()?.let { query.addAssert(it) }
    }

    private fun checkPostcondition(
        guard: SExpr,
        mode: Mode = Mode.Real,
        requireRet: Boolean = false,
        completionGuard: SExpr? = null,
    ) {
        // JML visible-state semantics: a non-helper instance method (like every
        // constructor, which must *establish* the invariants) preserves the class
        // invariants — `\invariant_for(this)` holds at method exit — so the folded
        // invariant joins the postcondition it must satisfy.
        val invariant =
            if (!isHelper && !ctx.callable.isStatic) invariantForThisTerm() else null
        val callable = ctx.callable
        val m = callable as? MethodDeclaration
        val isVoid = m == null || m.type.toString() == "void"
        val ret = flag(ExprTranslator.RET)
        // A JML `ensures` is a *normal-completion* postcondition: it constrains only
        // executions that return normally. `$exc` is the abrupt exceptional exit, so
        // the obligation is guarded by `!$exc` in addition to `$ret` (a non-void
        // callable falls off its end only through `return`; a void one never sets
        // `$ret`, and without the `!$exc` conjunct a throwing path asserted its
        // postcondition unconditionally).
        val exc = flag(ExprTranslator.EXC)
        // Multiple spec cases are verified *separately*: for case i the obligation is
        // `guard /\ requires_i (/\ ret) ==> ensures_i`, i.e. the callee must satisfy
        // every case whenever that case's own requires held at entry. A case without
        // requires must always hold.
        for ((i, case) in ctx.contracts.withIndex()) {
            var post = term.makeTrue()
            var hasPost = false
            for (e in clauseExprs(case, ENSURES)) {
                post = term.and(post, translatorOf(e).tr(e))
                hasPost = true
            }
            if (invariant != null) {
                post = term.and(post, invariant)
                hasPost = true
            }
            if (!hasPost) continue
            var ante = guard
            for (r in entryCaseRequires.getOrElse(i) { emptyList() }) {
                ante = term.and(ante, r)
            }
            // `!$exc` is a real conjunct only when an exceptional exit is possible;
            // the literal `false` flag is the straight-line case, where adding
            // `(not false)` would only churn every postcondition obligation
            val normal = term.not(exc)
            if (!triviallyTrue(normal)) ante = term.and(ante, normal)
            if (!isVoid || requireRet) {
                ante = term.and(ante, ret)
            } else if (completionGuard != null && !triviallyTrue(completionGuard)) {
                // a void/constructor callable completes either through an explicit
                // `return;` ($ret true) or by falling off the end under the final
                // active path guard (e.g. a loop's exit guard)
                val completes = when {
                    isFalseTerm(ret) -> completionGuard
                    else -> term.or(ret, completionGuard)
                }
                ante = term.and(ante, completes)
            }
            addObligation("postcondition", "postcondition", term.impl(ante, post), mode, callable)
        }
    }

    /** JML visible-state semantics require a non-helper instance method's class
     *  invariant to hold at *every* exit, including abrupt termination via an
     *  exception. `checkPostcondition` only constrains normal completion (its
     *  obligations are guarded by `!$exc`), so this emits the exceptional-exit
     *  invariant obligation per spec case (guarded by that case's entry requires).
     *  Constructors only have to establish the invariant on normal completion (a
     *  throwing constructor never hands out the object). */
    private fun checkExceptionalInvariant(mode: Mode) {
        if (isHelper || ctx.callable.isStatic || ctx.callable is ConstructorDeclaration) return
        val inv = invariantForThisTerm() ?: return
        val exc = flag(ExprTranslator.EXC)
        if (isFalseTerm(exc)) return
        val cases = ctx.contracts
        if (cases.isEmpty()) {
            addObligation(
                "invariant", "class invariant on exceptional exit",
                term.impl(exc, inv), mode, ctx.callable
            )
            return
        }
        for ((i, case) in cases.withIndex()) {
            // A `normal_behavior` case forbids exceptional completion by definition;
            // requiring the invariant under `$exc` there would ask the solver to prove
            // the abrupt path unreachable through the whole body, which for quantified
            // invariants (e.g. ClassicQuickHeap#pop) is needlessly expensive. The
            // ordinary and `exceptional_behavior` cases still carry the exit check.
            if (case.behavior.orElse(null)?.value == JmlBehaviorKeyword.NORMAL) continue
            var ante = exc
            for (r in entryCaseRequires.getOrElse(i) { emptyList() }) ante = term.and(ante, r)
            addObligation(
                "invariant", "class invariant on exceptional exit",
                term.impl(ante, inv), mode, ctx.callable
            )
        }
    }

    /**
     * Self-verifies the verified callable's own JML exceptional postconditions.
     * The normal form has executed the body, so the abrupt-completion flags
     * `$exc`/`$excval` and the final environment are live; these obligations are
     * therefore *guarded by `$exc` instead of `$ret`* (cf. [checkPostcondition]).
     *
     * For every spec case with entry requires `ante`:
     *  * `signals (E e) P;` becomes `ante /\ $exc /\ typeMatch($excval, E) ==> P[e := $excval]`
     *    (one obligation per clause; a union parameter is a disjunction of matches).
     *  * `signals_only T1, T2, ...;` becomes `ante /\ $exc ==> \/ typeMatch($excval, Ti)`.
     *    Several `signals_only` clauses are combined by taking the union of their
     *    listed types (JML also permits them per clause; the union is the weaker,
     *    still sound reading used here).
     *
     * `\nothing` in either clause makes the type test unsatisfiable (skip for
     * `signals`, `false` for `signals_only`); `\everything` removes the restriction.
     *
     * This method checks only the callable under verification. A *callee's*
     * `signals`/`signals_only` clauses are assumed at contract call sites (see
     * [contractCall] and [constructorContract]); an inlined callee's `$exc`/`$excval`
     * flow back into the caller so try/catch and signals clauses observe them.
     */
    private fun checkSignals() {
        val exc = flag(ExprTranslator.EXC)
        val excval = flag(ExprTranslator.EXCVAL)
        for ((i, case) in ctx.contracts.withIndex()) {
            var ante = term.makeTrue()
            for (r in entryCaseRequires.getOrElse(i) { emptyList() }) {
                ante = term.and(ante, r)
            }
            if (case.behavior.orElse(null)?.value == JmlBehaviorKeyword.NORMAL && !isFalseTerm(exc)) {
                // A normal_behavior case promises normal completion: an exceptional
                // exit under its requires violates the contract. This is checked
                // directly (instead of only through the invariant implication), so a
                // method that breaks the invariant and throws cannot verify. A body
                // with a literal-false exceptional flag stays free of a vacuous check.
                addObligation(
                    "normal-behavior",
                    "normal_behavior forbids an exceptional exit",
                    term.impl(term.and(ante, exc), term.makeFalse()),
                    Mode.Real,
                    ctx.callable,
                )
            }
            for (clause in case.clauses.filterIsInstance<JmlSignalsClause>()) {
                if (clause.kind.value !in SIGNALS_KINDS) continue
                val type = clause.parameter.type
                // `signals (\nothing e) P` can never match an escaping exception: the
                // obligation would be vacuous, so no condition is emitted.
                if (isJmlKeywordType(type, "\\nothing")) continue
                val typeGuard =
                    if (isJmlKeywordType(type, "\\everything")) {
                        term.makeTrue()
                    } else {
                        typeMatch(excval, type)
                    }
                // bind the clause's exception parameter to the thrown value; `\old`
                // still resolves through the separate pre-state environment
                val bound = env + (clause.parameter.nameAsString to excval)
                val post = translatorOf(envOverride = bound).tr(clause.expression)
                addObligation(
                    "signals",
                    "signals clause ${describe(clause)}",
                    term.impl(term.and(ante, exc, typeGuard), post),
                    Mode.Real,
                    clause,
                )
            }
            val onlyClauses = case.clauses.filterIsInstance<JmlSignalsOnlyClause>()
                .filter { it.kind.value in SIGNALS_ONLY_KINDS }
            if (onlyClauses.isEmpty()) continue
            // the union of every listed type is the permitted exception set
            var allowed: SExpr? = null // null = the empty set
            var unbounded = false
            for (clause in onlyClauses) {
                for (type in clause.types) {
                    if (isJmlKeywordType(type, "\\everything")) {
                        unbounded = true
                    } else if (!isJmlKeywordType(type, "\\nothing")) {
                        val m = typeMatch(excval, type)
                        allowed = if (allowed == null) m else term.or(allowed, m)
                    }
                }
            }
            if (unbounded) continue
            // one obligation per spec case, anchored at the case's first clause
            val node = onlyClauses.first()
            addObligation(
                "signals-only",
                "signals_only clause ${describe(node)}",
                term.impl(term.and(ante, exc), allowed ?: term.makeFalse()),
                Mode.Real,
                node,
            )
        }
    }

    /** A parsed `assignable` frame entry of one spec case. */
    private sealed interface FrameEntry {
        /** `\everything` (or no frame clause at all): every write is covered. */
        data object Everything : FrameEntry

        /** `\nothing` / `\strictly_nothing`: no write is covered. */
        data object Nothing : FrameEntry

        /** A field location; [keys] holds the normalized key(s) the entry covers
         *  (a bare static field name stays bare, a bare instance field name is
         *  normalized to `this.f`). */
        data class Field(val keys: Set<String>) : FrameEntry

        /** An array element frame: [baseKey] is the normalized array location,
         *  [wildcard] a `a[*]` entry, otherwise [index] is the assignable index. */
        data class ArrayEntry(val baseKey: String, val wildcard: Boolean, val index: SExpr?) : FrameEntry

        /** An array range frame `a[lo .. hi]`: the elements `lo <= k <= hi` (none
         *  when `hi < lo`), bounds evaluated in the pre-state. */
        data class ArrayRange(val baseKey: String, val lo: SExpr, val hi: SExpr) : FrameEntry
    }

    /**
     * Checks the verified method's direct heap writes against its own
     * `assignable` frame, the heap-write counterpart of [checkPostcondition].
     *
     * For every recorded [HeapWrite] and every applicable spec case the
     * obligation is
     * `caseRequires /\ writeGuard ==> supported-by-some-frame-entry`, where:
     *  - a case without an `assignable` clause (JML default `\everything`) and a
     *    case with `\everything` impose no check,
     *  - `\nothing` / `\strictly_nothing` cover no write, so a direct write is a
     *    falsifiable obligation,
     *  - field entries (`this.f`, bare `f`, `o.f`, `C.f`) cover a write whose
     *    normalized key matches,
     *  - an array entry `a[*]` covers every element write to `a`, while `a[i]`
     *    covers only a write to the same index (`written == assignable` is part
     *    of the coverage condition, so a different index stays falsifiable) and
     *    `a[lo .. hi]` the indices in that range; indices and bounds are read in
     *    the pre-state.
     *
     * A contract call's array element and range frame entries are recorded as
     * writes too (an arbitrary index of the entry), so the callee's frame must lie
     * within the caller's; its field entries are not checked. Unsupported frame shapes abort generation with a
     * structured [UnsupportedFeatureException] instead of being read as
     * `\everything`.
     */
    private fun checkAssignable() {
        // Parse and validate every frame unconditionally: unsupported frame shapes
        // must reject even when the verified body makes no heap writes at all.
        val preTranslator = translatorOf(envOverride = oldEnv, oldOverride = oldEnv)
        val frames: List<List<FrameEntry>?> = ctx.contracts.map { case ->
            val clauses = clauseExprs(case, ASSIGNABLE)
            if (clauses.isEmpty()) {
                null
            } else {
                clauses.map { frameEntry(it, preTranslator) }
            }
        }
        if (heapWrites.isEmpty()) return
        for ((i, entries0) in frames.withIndex()) {
            val entries = entries0 ?: continue
            if (entries.any { it is FrameEntry.Everything }) continue
            val requires = entryCaseRequires.getOrElse(i) { emptyList() }
            for (write in heapWrites) {
                var covered: SExpr = write.fresh ?: term.makeFalse()
                for (entry in entries) covered = term.or(covered, covers(entry, write))
                var ante = write.guard
                for (r in requires) ante = term.and(ante, r)
                addObligation(
                    "assignable",
                    "assignable frame covers ${describeWrite(write)} ${describe(write.node ?: ctx.callable)}",
                    term.impl(ante, covered),
                    Mode.Real,
                    write.node
                )
            }
        }
    }

    /** Parses one frame expression into a [FrameEntry], rejecting shapes the
     *  self-check cannot reason about. Casts and parentheses are normalized away;
     *  a static field `C.f` normalizes to its bare key; nested/conditional receiver
     *  shapes and local/parameter object names are rejected explicitly. */
    private fun frameEntry(e: Expression, tr: ExprTranslator = translatorOf()): FrameEntry {
        val u = unwrapFrameExpr(e)
        if (u !== e) return frameEntry(u, tr)
        return when (u) {
            is NameExpr ->
                when (u.nameAsString) {
                    "\\everything" -> FrameEntry.Everything

                    "\\nothing", "\\strictly_nothing" -> FrameEntry.Nothing

                    else -> {
                        val name = u.nameAsString
                        if (isLocalOrParameterName(name)) {
                            val jType = localJavaType(name)
                            val sType = envTypes[name] ?: jType?.let { safeType(it) }
                            when {
                                sType is SmtType.Array || jType?.isArray == true ->
                                    FrameEntry.ArrayEntry(localKey(name), true, null)

                                jType?.isPrimitive == true || (sType != null && sType !== SmtType.JAVA_OBJECT) ->
                                    FrameEntry.Nothing

                                else -> throw unsupportedFrame(
                                    u,
                                    "bare name `$name` denotes a local/parameter object, not a heap location"
                                )
                            }
                        } else if (isStaticFieldOfEnclosing(name)) {
                            FrameEntry.Field(setOf(name))
                        } else if (isFieldOfEnclosing(name) || env.containsKey("this.$name")) {
                            FrameEntry.Field(setOf("this.$name"))
                        } else {
                            throw unsupportedFrame(u, "bare name `$name` is not a field of the enclosing type")
                        }
                    }
                }

            is FieldAccessExpr -> {
                val scope = unwrapFrameExpr(u.scope)
                when (scope) {
                    is ThisExpr -> FrameEntry.Field(setOf("this.${u.nameAsString}"))

                    is NameExpr -> {
                        val resolved = try {
                            u.resolve() as? ResolvedFieldDeclaration
                        } catch (ex: Exception) {
                            null
                        }
                        if (resolved != null && resolved.isStatic()) {
                            FrameEntry.Field(setOf(u.nameAsString))
                        } else if (
                            scope.nameAsString == ctx.enclosingType.nameAsString &&
                            isStaticFieldOfEnclosing(u.nameAsString)
                        ) {
                            FrameEntry.Field(setOf(u.nameAsString))
                        } else {
                            FrameEntry.Field(setOf("${scope.nameAsString}.${u.nameAsString}"))
                        }
                    }

                    else -> throw unsupportedFrame(
                        u,
                        "nested or conditional receiver selector `$u` is not modeled"
                    )
                }
            }

            is ArrayAccessExpr -> {
                val base = unwrapFrameExpr(u.name)
                val baseKey = when (base) {
                    is NameExpr -> {
                        val n = base.nameAsString
                        if (isLocalOrParameterName(n)) {
                            localKey(n)
                        } else if (isStaticFieldOfEnclosing(n)) {
                            n
                        } else if (isFieldOfEnclosing(n) || env.containsKey("this.$n")) {
                            "this.$n"
                        } else {
                            localKey(n)
                        }
                    }

                    is FieldAccessExpr -> {
                        val entry = frameEntry(base, tr)
                        (entry as? FrameEntry.Field)?.keys?.firstOrNull()
                            ?: throw unsupportedFrame(u, "array frame base `${u.name}` is not a heap field")
                    }

                    else -> throw unsupportedFrame(
                        u,
                        "array frame base `${u.name}` is not a supported location"
                    )
                }
                val index = u.index
                val range = rangeOf(index)
                if (index is NameExpr && index.nameAsString == "*") {
                    FrameEntry.ArrayEntry(baseKey, true, null)
                } else if (range != null) {
                    FrameEntry.ArrayRange(baseKey, tr.tr(range.left), tr.tr(range.right))
                } else {
                    FrameEntry.ArrayEntry(baseKey, false, tr.tr(index))
                }
            }

            else -> throw unsupportedFrame(u, frameShape(u))
        }
    }

    private fun isLocalOrParameterName(name: String): Boolean =
        name in declaredLocals || ctx.callable.parameters.any { it.nameAsString == name }

    private fun localJavaType(name: String): ResolvedType? =
        envJavaTypes[name] ?: env[name]?.javaType ?: try {
            ctx.callable.parameters.firstOrNull { it.nameAsString == name }?.type?.resolve()
        } catch (e: Exception) {
            null
        }

    /** Coverage of [write] by one [entry] as a boolean term (may mention the
     *  written and the assignable index). */
    private fun covers(entry: FrameEntry, write: HeapWrite): SExpr =
        if (write.everything) {
            if (entry is FrameEntry.Everything) term.makeTrue() else term.makeFalse()
        } else {
            when (entry) {
            FrameEntry.Everything -> term.makeTrue()

            FrameEntry.Nothing -> term.makeFalse()

            is FrameEntry.Field ->
                if (write.isArray) {
                    term.makeFalse()
                } else {
                    term.makeBoolean(write.key in entry.keys)
                }

            is FrameEntry.ArrayRange -> {
                val written = write.index
                if (!write.isArray || write.key != entry.baseKey || written == null) {
                    term.makeFalse()
                } else {
                    inRange(written, entry.lo, entry.hi)
                }
            }

            is FrameEntry.ArrayEntry ->
                if (!write.isArray || write.key != entry.baseKey) {
                    term.makeFalse()
                } else if (entry.wildcard) {
                    term.makeTrue()
                } else {
                    val written = write.index
                    val assignable = entry.index
                    if (written != null && assignable != null) {
                        term.equality(written, assignable)
                    } else {
                        term.makeFalse()
                    }
                }
        }
        }

    private fun describeWrite(write: HeapWrite): String =
        when {
            write.everything -> "write to any location (callee frame \\everything)"
            write.isArray -> "write to ${write.key}[...]"
            else -> "write to ${write.key}"
        }

    /** A human-readable shape name for an unsupported frame expression. */
    private fun frameShape(e: Expression): String =
        when (e) {
            is ConditionalExpr -> "conditional expression"
            is CastExpr -> "cast expression"
            is MethodCallExpr -> "method call `${e.nameAsString}(...)`"
            is EnclosedExpr -> "parenthesized expression"
            is BinaryExpr -> "binary expression"
            is UnaryExpr -> "unary expression"
            is JmlExpression -> "JML expression"
            else -> e.javaClass.simpleName
        }

    private fun unsupportedFrame(e: Expression, shape: String): UnsupportedFeatureException =
        UnsupportedFeatureException(
            "unsupported: assignable frame expression `$e` ($shape) is not modeled; " +
                "supported frame entries are \\everything, \\nothing, field names " +
                "(this.f, f, o.f, C.f) and array element ranges (a[*], a[i])",
            e.range.orElse(null)
        )

    /** `helper` methods neither assume nor preserve the class invariants. */
    private val isHelper: Boolean by lazy {
        try {
            ctx.callable.hasModifier(Modifier.DefaultKeyword.JML_HELPER)
        } catch (e: Exception) {
            false
        }
    }

    /**
     * The folded, translated `\invariant_for(this)` of the enclosing instance —
     * the statically-visible class invariants, joined by [InvariantFold.fold] —
     * or `null` when no invariant is in scope.
     */
    private fun invariantForThisTerm(): SExpr? {
        val invs = InvariantFold.invariantsOf(ctx.enclosingType)
        if (invs.isEmpty()) return null
        return translatorOf().tr(InvariantFold.fold(invs))
    }

    /** Whether [decl] is a JML `\helper` (exempt from the visible-state invariant
     *  discipline: helpers may break and need not preserve the invariants). */
    private fun isHelperCallee(decl: com.github.javaparser.ast.body.MethodDeclaration): Boolean =
        try {
            decl.hasModifier(Modifier.DefaultKeyword.JML_HELPER)
        } catch (e: Exception) {
            false
        }

    /**
     * P4.1: whether calling [decl] on [scope] is a *visible state* that must
     * discharge its receiver's class invariant — a non-helper instance callee
     * whose receiver's class has statically-visible invariants in the CU.
     * `this` (implicit or explicit) falls back to the enclosing type's set; an
     * explicit receiver resolves its static type. Used both to decide whether an
     * early receiver evaluation is needed and (with the receiver term) to build
     * the check/assume terms.
     */
    private fun callNeedsInvariant(scope: Expression?, decl: com.github.javaparser.ast.body.MethodDeclaration?): Boolean {
        if (decl == null || decl.isStatic) return false
        if (isHelperCallee(decl)) return false
        if (scope == null || scope is ThisExpr) return invariantForThisTerm() != null
        val qn = try {
            scope.calculateResolvedType().asReferenceType().qualifiedName
        } catch (e: Exception) {
            return false
        }
        val t = findTypeInCu(qn) ?: return false
        return InvariantFold.invariantsOf(t).isNotEmpty()
    }

    /**
     * P4.1: the folded invariant term that must hold at the call to [decl] on
     * [scope] — `\invariant_for(this)` for the enclosing instance, otherwise the
     * receiver's statically-visible set bound to it — or `null` when the call is
     * exempt. Translated against the *current* environment, so a pre-call
     * translation reads the pre-call state and a post-call translation the
     * havocked/propagated state.
     */
    private fun callInvariantTerm(
        scope: Expression?,
        receiver: SExpr?,
        decl: com.github.javaparser.ast.body.MethodDeclaration,
    ): SExpr? {
        if (decl.isStatic) return null
        if (isHelperCallee(decl)) return null
        if (scope == null || scope is ThisExpr) return invariantForThisTerm()
        val t = targetTypeForInvariant(receiver, scope) ?: return null
        if (InvariantFold.invariantsOf(t).isEmpty()) return null
        return invariantForTerm(receiver, scope, false)
    }

    /**
     * Expands a literal `\invariant_for(...)` / `\static_invariant_for(...)`
     * expression: the statically-visible invariants of the argument's class are
     * gathered and folded, then translated against the current state. A non-`this`
     * receiver is bound as the invariants' `this` (`\invariant_for(o)` evaluates
     * `o`'s invariants about `o`). Recognized names always expand — an unresolved
     * target folds to `true` (vacuously) rather than being misread as a call.
     */
    private fun invariantForTerm(receiver: SExpr?, receiverExpr: Expression?, isStatic: Boolean): SExpr {
        val type = targetTypeForInvariant(receiver, receiverExpr) ?: return term.makeTrue()
        // `\static_invariant_for` folds only the static invariants: the instance
        // clauses read `this`, which is not declared inside a static method.
        val fold = InvariantFold.fold(InvariantFold.invariantsOf(type, staticOnly = isStatic))
        val bound =
            if (receiverExpr is ThisExpr || (receiver != null && receiver === env["this"])) {
                null
            } else if (receiver != null) {
                bindInvariantReceiver(receiver, type)
            } else {
                null
            }
        return (if (bound == null) translatorOf() else translatorOf(envOverride = bound)).tr(fold)
    }

    /** The type whose invariants a `\invariant_for`/`\static_invariant_for`
     *  argument denotes, or `null` when it cannot be established. The receiver
     *  term's resolved type wins (a callee-view `this` may be a bound argument);
     *  a literal `this` falls back to the enclosing type; a `ClassExpr`
     *  (`\static_invariant_for(T.class)`) resolves its class type. */
    private fun targetTypeForInvariant(receiver: SExpr?, receiverExpr: Expression?): TypeDeclaration<*>? {
        val qn = try {
            (receiver?.javaType as? ResolvedReferenceType)?.qualifiedName
        } catch (e: Exception) {
            null
        }
        if (qn != null) return findTypeInCu(qn)
        if (receiverExpr is ThisExpr) return ctx.enclosingType
        val qn2 = when (receiverExpr) {
            is ClassExpr -> try {
                receiverExpr.type.resolve().asReferenceType().qualifiedName
            } catch (e: Exception) {
                null
            }

            else -> try {
                receiverExpr?.calculateResolvedType()?.asReferenceType()?.qualifiedName
            } catch (e: Exception) {
                null
            }
        }
        if (qn2 != null) findTypeInCu(qn2)?.let { return it }
        return if (receiver != null && receiver === env["this"]) ctx.enclosingType else null
    }

    /** Finds the class declaration of qualified name [qn] in the verification CU. */
    private fun findTypeInCu(qn: String): TypeDeclaration<*>? {
        val cu = ctx.callable.findAncestor(CompilationUnit::class.java).orElse(null) ?: return null
        return cu.findAll(ClassOrInterfaceDeclaration::class.java).firstOrNull {
            try {
                it.resolve().qualifiedName == qn
            } catch (e: Exception) {
                false
            }
        }
    }

    /**
     * Receiver-bound view of the environment for translating `\invariant_for(o)`:
     * `this` denotes `o`, and every scalar/object field of `o`'s class that lives
     * in an identity-keyed field map is exposed again as `this.<field>` (select of
     * the map at `o`), so bare-field and `this.f` reads in the invariants observe
     * the receiver's map entry. Fields without a live map stay unconstrained —
     * sound, since no fact is then assumed.
     */
    private fun bindInvariantReceiver(receiver: SExpr, type: TypeDeclaration<*>): Map<String, SExpr> {
        val m = HashMap(env)
        m.keys.removeAll(patternOverlayKeys)
        m["this"] = receiver
        m.keys.removeAll { it.startsWith("this.") }
        val cls = type as? ClassOrInterfaceDeclaration ?: return m
        for (fd in fieldsWithGhosts(cls)) {
            for (v in fd.variables) {
                val fname = v.nameAsString
                val sType = try {
                    envTypes["this.$fname"] ?: safeType(resolveType(v.type))
                } catch (e: Exception) {
                    continue
                }
                if (sType is SmtType.Array) continue
                val mv = env[fieldMapKey(fname, sType)] ?: continue
                m["this.$fname"] = term.select(sType, null, mv, receiver)
            }
        }
        return m
    }

    private fun emitVcs() {
        for ((i, vc) in obligations.withIndex()) {
            query.push()
            val named = SList(
                SmtType.COMMAND, null,
                listOf(
                    term.symbol("!"), term.not(vc.obligation),
                    // the `:named` symbol is SMT-safe and positional: the human-readable
                    // condition id lives on VerificationCondition and must not leak into
                    // the query (it would both break SMT-LIB symbol syntax and make the
                    // solver-result cache depend on names instead of content)
                    term.symbol(":named"), term.symbol("v${i + 1}")
                )
            )
            query.addAssert(named)
            query.checkSat()
            query.pop()
        }
    }
    //endregion

    //region clause helpers
    companion object {
        // P2.2: primitive value ranges for the constant-field folder
        val I8_MIN = BigInteger.valueOf(Byte.MIN_VALUE.toLong())
        val I8_MAX = BigInteger.valueOf(Byte.MAX_VALUE.toLong())
        val I16_MIN = BigInteger.valueOf(Short.MIN_VALUE.toLong())
        val I16_MAX = BigInteger.valueOf(Short.MAX_VALUE.toLong())
        val U16_MAX = BigInteger.valueOf(0xFFFFL)
        val I32_MIN = BigInteger.valueOf(Int.MIN_VALUE.toLong())
        val I32_MAX = BigInteger.valueOf(Int.MAX_VALUE.toLong())
        val I64_MIN = BigInteger.valueOf(Long.MIN_VALUE)
        val I64_MAX = BigInteger.valueOf(Long.MAX_VALUE)

        val REQUIRES = setOf(
            JmlClauseKeyword.REQUIRES, JmlClauseKeyword.REQUIRES_FREE, JmlClauseKeyword.PRE
        )
        val ENSURES = setOf(
            JmlClauseKeyword.ENSURES, JmlClauseKeyword.ENSURES_FREE, JmlClauseKeyword.POST
        )
        val LOOP_INVARIANTS = setOf(
            JmlClauseKeyword.LOOP_INVARIANT, JmlClauseKeyword.LOOP_INVARIANT_FREE,
            JmlClauseKeyword.MAINTAINING, JmlClauseKeyword.MAINTAINING_REDUNDANTLY,
            JmlClauseKeyword.INVARIANT
        )
        val LOOP_VARIANTS = setOf(
            JmlClauseKeyword.DECREASES, JmlClauseKeyword.DECREASING,
            JmlClauseKeyword.DECREASES_REDUNDANTLY, JmlClauseKeyword.MEASURED_BY
        )
        val ASSIGNABLE = setOf(
            JmlClauseKeyword.ASSIGNABLE, JmlClauseKeyword.ASSIGNABLE_FREE,
            JmlClauseKeyword.ASSIGNABLE_REDUNDANTLY,
            JmlClauseKeyword.MODIFIABLE, JmlClauseKeyword.MODIFIABLE_REDUNDANTLY,
            JmlClauseKeyword.MODIFIES
        )
        val BREAKS = setOf(JmlClauseKeyword.BREAKS, JmlClauseKeyword.BREAKS_REDUNDANTLY)
        val CONTINUES = setOf(JmlClauseKeyword.CONTINUES, JmlClauseKeyword.CONTINUES_REDUNDANTLY)
        val RETURNS = setOf(JmlClauseKeyword.RETURNS, JmlClauseKeyword.RETURNS_REDUNDANTLY)
        val SIGNALS_KINDS = setOf(JmlClauseKeyword.SIGNALS, JmlClauseKeyword.SIGNALS_REDUNDANTLY)
        val SIGNALS_ONLY_KINDS = setOf(JmlClauseKeyword.SIGNALS_ONLY)
        // Aliases used by the callee-contract call-site encoding.
        val SIGNALS = SIGNALS_KINDS
        val SIGNALS_ONLY = SIGNALS_ONLY_KINDS
    }

    private fun clauseExprs(contract: JmlContract, kinds: Set<JmlClauseKeyword>): List<Expression> {
        val res = mutableListOf<Expression>()
        for (c in contract.clauses) {
            when (c) {
                is JmlSimpleExprClause -> if (c.kind.value in kinds) res.add(c.expression)
                is JmlMultiExprClause -> if (c.kind.value in kinds) res.addAll(c.expressions)
                is JmlLabeledClause -> if (c.kind.value in kinds) res.add(c.expression)
                else -> {}
            }
        }
        return res
    }

    private fun loopContracts(loop: Any): List<JmlContract> {
        if (loop is NodeWithContracts<*>) {
            JMLUtils.unroll(loop.contracts)
            return loop.contracts.toList()
        }
        return emptyList()
    }

    private fun loopClauses(loop: Any, kinds: Set<JmlClauseKeyword>): List<Expression> =
        loopContracts(loop).flatMap { clauseExprs(it, kinds) }

    /** Whether a call resolves to an actual Java method (not a JML datatype term);
     *  datatype lookup is only a fallback when Java resolution fails. */
    private fun resolvesToJavaMethod(call: MethodCallExpr): Boolean = try {
        call.resolve()
        true
    } catch (e: Exception) {
        false
    }

    /** Pure translation of a method call appearing in a specification expression:
     *  no environment havoc and no top-level obligations may leak out of a contract
     *  clause. Only modeled string operations (and model/datatype calls, which are
     *  handled earlier) are accepted; anything else is rejected with a structured
     *  diagnostic rather than silently treated as unrefined. */
    private fun pureSpecCall(call: MethodCallExpr, translate: (Expression) -> SExpr): SExpr {
        val scope = call.scope.orElse(null)
        val name = call.nameAsString
        val receiverType = try {
            if (scope is ThisExpr) {
                ctx.enclosingType.resolve().qualifiedName
            } else {
                scope?.calculateResolvedType()?.asReferenceType()?.qualifiedName
            }
        } catch (e: Exception) {
            null
        }
        val isString = receiverType == "java.lang.String"
        val isBuilder = receiverType == "java.lang.StringBuilder" || receiverType == "java.lang.StringBuffer"
        if (options.checkStringIndex && (isString || (isBuilder && name == "length"))) {
            val recv = if (scope == null || scope is ThisExpr) term.makeThis() else translate(scope)
            val args = call.arguments.map(translate)
            fun fail(why: String): Nothing = throw UnsupportedFeatureException(
                "unsupported: string method `$call` in a specification expression $why",
                call.range.orElse(null)
            )
            fun paramTypes(): List<String> = try {
                val m = call.resolve()
                (0 until m.getNumberOfParams()).map { m.getParam(it).getType().describe() }
            } catch (e: Exception) {
                emptyList()
            }
            return when (name) {
                "length" -> if (args.isEmpty()) stringLengthOf(recv) else fail("takes no arguments")

                "isEmpty" -> if (args.isEmpty()) {
                    term.equality(stringLengthOf(recv), translator.makeInt(java.math.BigInteger.ZERO))
                } else {
                    fail("takes no arguments")
                }

                "charAt", "codePointAt" -> if (args.size == 1) {
                    strvalOf(recv, args[0])
                } else {
                    fail("expects one argument")
                }

                "equals" -> if (args.size == 1) {
                    term.and(term.nonNull(args[0]), steqOf(recv, args[0]))
                } else {
                    fail("expects one argument")
                }

                "concat" -> if (args.size == 1) strcatOf(recv, args[0], tryExprType(call)) else fail("expects one argument")

                "indexOf" -> if (args.size == 1) {
                    val p0 = paramTypes().firstOrNull()
                    when (p0) {
                        "int", "char" -> strindexOf(recv, if (args[0].smtType === SmtType.BV16) convertTo(args[0], intSort) else args[0])
                        "java.lang.String" -> strfindOf(recv, args[0])
                        else -> fail("has an unsupported overload")
                    }
                } else {
                    fail("expects one argument")
                }

                "substring" -> when (call.arguments.size) {
                    1 -> strsubOf(recv, args[0])
                    2 -> strsub2Of(recv, args[0], args[1])
                    else -> fail("expects one or two arguments")
                }

                "startsWith" -> if (args.size == 1 && paramTypes() == listOf("java.lang.String")) {
                    strpreOf(recv, args[0])
                } else {
                    fail("has an unsupported overload")
                }

                "replace" -> if (args.size == 2 && paramTypes().all { it == "char" }) {
                    val a = if (args[0].smtType === SmtType.BV16) convertTo(args[0], intSort) else args[0]
                    val b = if (args[1].smtType === SmtType.BV16) convertTo(args[1], intSort) else args[1]
                    strrepOf(recv, a, b)
                } else {
                    fail("has an unsupported overload")
                }

                "contains" -> if (args.size == 1 && paramTypes().firstOrNull() in listOf("java.lang.CharSequence", "java.lang.String")) {
                    term.lessOrEquals(
                        translator.makeInt(java.math.BigInteger.ZERO),
                        strfindOf(recv, args[0]),
                        true
                    )
                } else {
                    fail("has an unsupported overload")
                }

                else -> fail("is not part of the abstract-string model")
            }
        }
        throw UnsupportedFeatureException(
            "unsupported: method call `$call` in a specification expression is not a pure modeled " +
                "function (side-effecting or unrefined calls are not allowed in contracts)",
            call.range.orElse(null)
        )
    }

    /** Temporarily overlays pattern bindings into the body environment while an
     *  arm expression is translated through the guarded atom path. */
    private fun <T> withPatternBindings(bindings: Map<String, SExpr>, body: () -> T): T {
        if (bindings.isEmpty()) return body()
        val savedEnv = HashMap<String, SExpr?>()
        val savedTypes = HashMap<String, SmtType?>()
        val savedJava = HashMap<String, ResolvedType?>()
        val savedOverlay = HashSet(patternOverlayKeys)
        for ((name, value) in bindings) {
            savedEnv[name] = env[name]
            savedTypes[name] = envTypes[name]
            savedJava[name] = envJavaTypes[name]
            env[name] = value
            envTypes[name] = value.smtType ?: SmtType.INT
            envJavaTypes[name] = value.javaType
            patternOverlayKeys.add(name)
        }
        return try {
            body()
        } finally {
            for (name in bindings.keys) {
                val old = savedEnv[name]
                if (old == null) env.remove(name) else env[name] = old
                val oldType = savedTypes[name]
                if (oldType == null) envTypes.remove(name) else envTypes[name] = oldType
                val oldJava = savedJava[name]
                if (oldJava == null) envJavaTypes.remove(name) else envJavaTypes[name] = oldJava
            }
            patternOverlayKeys.clear()
            patternOverlayKeys.addAll(savedOverlay)
        }
    }

    private fun translatorOf(
        e: Expression? = null, envOverride: Map<String, SExpr>? = null,
                            oldOverride: Map<String, SExpr>? = null,
                            arrayEqualityImpliesContent: Boolean = false,
                            exprGuard: SExpr? = null,
                            exprMode: Mode? = null,
    ): ExprTranslator {
        val e1 = envOverride ?: env
        val encoder = datatypeEncoder
        val callGuard = exprGuard ?: term.makeTrue()
        val callMode = exprMode ?: Mode.Real
        return ExprTranslator(
            query, translator, e1,
            oldOverride ?: oldEnv,
            callHandler = { call -> handleCall(call, callGuard, callMode) },
            unknownHandler = { n -> declareUnknown(n.nameAsString) },
            fieldAccessHandler = { active, receiver, field, scopeText -> fieldReadFor(active, receiver, field, scopeText) },
            thisFieldRead = { m, thisVal, field -> fieldReadFor(m, thisVal, field, "this") },
            arrayRefHandler = { v -> arrayRef(v) },
            arrayMayBeNull = { e -> arrayMayBeNull(e) },
            arrayNullTerm = { v -> (v.smtType as? SmtType.Array)?.let { nullArrayValue(it) } },
            arrayLengthHandler = { arr -> arrayLengthOf(arr) },
            invariantForHandler = { recv, recvExpr, isStatic -> invariantForTerm(recv, recvExpr, isStatic) },
            anonArrayCounter = anonArrayCounter,
            sumState = sumState,
            seqState = seqState,
            modelMethodLookup = { call -> modelMethodOf(call) },
            datatypeHandler = { call, tr ->
                if (resolvesToJavaMethod(call)) {
                    null
                } else {
                    encoder?.let {
                        it.constructorTerm(call, tr) ?: it.selectorTerm(call, tr) ?: it.functionTerm(call, tr)
                    }
                }
            },
            matchHandler = { match, tr -> encoder?.matchTerm(match, tr) },
            stringPlusHandler = { n, tr -> stringConcatTerm(n, tr) },
            overlayKeys = patternOverlayKeys,
            typeQualifier = { name ->
                val q = qualifyType(name)
                ensureTypeSort(q)
                q
            },
            arrayEqualityImpliesContent = arrayEqualityImpliesContent,
            stringLiteralHandler = { value -> stringLiteralAllocator.term(value) },
            switchSelectorEvaluator = exprGuard?.let { g ->
                { sel: Expression -> atom(sel, g, exprMode ?: Mode.Real) }
            },
            switchArmEvaluator = exprGuard?.let { g ->
                { expr: Expression, binds: Map<String, SExpr>, armGuard: SExpr ->
                    withPatternBindings(binds) {
                        atom(expr, term.and(g, armGuard), exprMode ?: Mode.Real)
                    }
                }
            },
            pureCallHandler = if (exprGuard == null) {
                { call, translate -> pureSpecCall(call, translate) }
            } else {
                null
            },
            staticFieldHandler = { fieldAccess, field -> staticFieldRead(fieldAccess, field) },
        )
    }

    /**
     * Resolves `receiver.field` in [activeEnv]. For the concrete `this` receiver the
     * flat constant is used (the receiver may be rebound per call site via the `this`
     * entry of the active environment); for arbitrary receivers a previous assignment
     * (write-versioned `scope.field`) is preferred, otherwise a per-field heap
     * selector application is returned.
     */
    private fun fieldReadFor(
        activeEnv: Map<String, SExpr>,
        receiver: SExpr,
        field: String,
        scopeText: String,
    ): SExpr {
        val thisRepr = activeEnv["this"]
        if (thisRepr != null && (receiver === thisRepr || scopeText == "this")) {
            // `this`-receiver reads go through the identity-keyed field map whenever
            // it is live, so a write through an alias of `this` (`Box b = this;
            // b.value = 5`) is observable as `this.value`; otherwise the flat
            // per-path slot (also the `\old` view, which never carries map keys).
            val (jType, sType) = fieldSelectorType(thisRepr, "this", field)
            val activeMap = if (field in ghostFieldSorts) null else activeEnv[fieldMapKey(field, sType)]
            if (activeMap != null) return term.select(sType, jType, activeMap, thisRepr)
            return activeEnv["this.$field"] ?: declareUnknownField(field)
        }
        // The field's SMT sort must come from the *receiver's* type (not the
        // enclosing class): an `int` field of a referenced object is a bit-vector
        // in BOUNDED mode, so a selector typed as `Int` would be ill-sorted.
        val (jType, sType) = fieldSelectorType(receiver, scopeText, field)
        if (sType is SmtType.Array) {
            // array-typed fields keep the per-path/selector model (whole-array SSA)
            val versioned = activeEnv["$scopeText.$field"]
            if (versioned != null) return versioned
            val fn = fieldSelector(field, sType, jType, fieldDeclaringQualifier(receiver, scopeText, field))
            val read = term.list(jType, sType, term.symbol(fn), receiver)
            assumeLengthNonNeg(read)
            return read
        }
        // scalar/object fields of arbitrary receivers: read through the versioned
        // identity-keyed field map (alias-correct). A per-receiver slot (created by
        // contract-call assumptions or, historically, per-path writes) is preferred
        // only when the map is not live in the active view — e.g. `\old(o.f)` over
        // a flat-written field.
        val mapKey = fieldMapKey(field, sType)
        val legacy = activeEnv["$scopeText.$field"]
        val activeMap = activeEnv[mapKey]
        if (activeMap != null && legacy == null) {
            return term.select(sType, jType, activeMap, receiver)
        }
        if (legacy != null) return legacy
        if (env[mapKey] == null) declareFieldMap(mapKey, sType)
        return term.select(sType, jType, env[mapKey]!!, receiver)
    }

    /** Field-read term for `scope.name` given an already-translated [scopeTerm]; mirrors
     *  [io.github.jmltoolkit.vcg.ExprTranslator.visit] for `FieldAccessExpr`. */
    private fun fieldRead(scope: Expression, e: FieldAccessExpr, scopeTerm: SExpr): SExpr {
        if (e.nameAsString == "length") return arrayLengthOf(scopeTerm)
        fieldReadFor(env, scopeTerm, e.nameAsString, scope.toString()).let { return it }
    }

    /** Resolves the Java/SMT type of `scope.field` from the resolved receiver type. */
    private fun fieldSelectorType(
        receiver: SExpr, scopeText: String, field: String
    ): Pair<ResolvedType?, SmtType> {
        if (scopeText == "this") {
            ghostFieldSorts[field]?.let { return null to it }
            // own field, otherwise an inherited one (setupContext declares only the
            // enclosing type's own fields, but the hierarchy supplies the type)
            val declared = envJavaTypes["this.$field"] ?: enclosingFieldType(field)
            if (declared != null) return declared to (envTypes["this.$field"] ?: safeType(declared))
        }
        val resolved = receiver.javaType
        val fieldJType = (resolved as? com.github.javaparser.resolution.types.ResolvedReferenceType)
            ?.getFieldType(field)?.orElse(null)
        if (fieldJType != null) return fieldJType to safeType(fieldJType)
        // last resort: mode-appropriate scalar default
        val default = if (options.mode == VerificationMode.BOUNDED) SmtType.BV32 else SmtType.INT
        return null to (if (scopeText == "this") envTypes["this.$field"] ?: default else default)
    }

    /** SMT sort for writing `scope.field`, mirroring [fieldSelectorType]. */
    private fun fieldWriteType(t: NfField, key: String): SmtType {
        envTypes[key]?.let { return it }
        if (t.receiver == "this") {
            return enclosingFieldSmtType(t.key.substringAfterLast('.')) ?: locType(t)
        }
        val receiverExpr = env[t.receiver]
        val fieldName = t.key.substringAfterLast('.')
        if (receiverExpr != null) return fieldSelectorType(receiverExpr, t.receiver, fieldName).second
        return locType(t)
    }

    /** Declares an unknown field of `this` on first use (flat constant model). */
    private fun declareUnknownField(field: String): SExpr {
        val key = "this.$field"
        // An inherited field is not in envTypes; the hierarchy supplies its sort.
        val sType = envTypes[key]
            ?: enclosingFieldSmtType(field)
            ?: if (options.mode == VerificationMode.BOUNDED) SmtType.BV32 else SmtType.INT
        query.declareConst(key, sType)
        val v = term.variable(sType, envJavaTypes[key] ?: enclosingFieldType(field), key)
        env[key] = v
        envTypes[key] = sType
        if (v.javaType != null) envJavaTypes[key] = v.javaType
        return v
    }

    /** Reads a static field through a type qualifier (`C.f`, e.g. a user class
     *  named `Integer` whose `MAX_VALUE` is not `java.lang.Integer.MAX_VALUE`).
     *  The field is an SMT constant keyed by declaring type and field name with
     *  its resolved Java sort; mutable user statics are not modeled, so an
     *  unconstrained constant is a sound over-approximation (never an ill-sorted
     *  receiver field selection on the type name). */
    private fun staticFieldRead(
        e: FieldAccessExpr,
        field: ResolvedFieldDeclaration,
    ): SExpr? {
        val owner = try {
            field.declaringType().qualifiedName
        } catch (ex: Exception) {
            return null
        }
        val fieldName = try {
            field.name
        } catch (ex: Exception) {
            e.nameAsString
        }
        val jType = try {
            field.type
        } catch (ex: Exception) {
            null
        }
        val sType = jType?.let { safeType(it) }
            ?: if (options.mode == VerificationMode.BOUNDED) SmtType.BV32 else SmtType.INT
        val safeOwner = owner.replace(Regex("[^A-Za-z0-9_]"), "_")
        val name = "static_${safeOwner}_$fieldName"
        if (!query.isDeclared(name)) {
            declareSmtConst(name, sType)
        }
        return term.variable(sType, jType, name)
    }

    private fun declareUnknown(name: String): SExpr {
        val key = unknownKey(name)
        // An inherited field of the enclosing type is not declared by setupContext
        // (it iterates the type's own fields); resolve its declared type from the
        // supertype hierarchy so the slot gets the right sort instead of the
        // mode's default integer.
        val fieldType = if (key == "this.$name") enclosingFieldType(name) else null
        val sType = envTypes[key]
            ?: fieldType?.let { safeType(it) }
            ?: if (options.mode == VerificationMode.BOUNDED) SmtType.BV32 else SmtType.INT
        query.declareConst(key, sType)
        val v = term.variable(sType, envJavaTypes[key] ?: fieldType, key)
        env[key] = v
        envTypes[key] = sType
        if (v.javaType != null) envJavaTypes[key] = v.javaType
        return v
    }

    private fun unknownKey(name: String): String =
        if (env.containsKey("this.$name") || enclosingFieldType(name) != null) "this.$name" else "unk_" + name

    /**
     * The resolved type of a field visible on `this`: declared by the enclosing type
     * or inherited from a resolvable supertype. `null` when the hierarchy cannot be
     * resolved (the read then keeps the mode's default integer sort).
     */
    private fun enclosingFieldType(field: String): ResolvedType? =
        try {
            ctx.enclosingType.resolve().getAllFields().firstOrNull { it.name == field }?.type
        } catch (e: Exception) {
            null
        }

    private fun enclosingFieldSmtType(field: String): SmtType? =
        ghostFieldSorts[field] ?: enclosingFieldType(field)?.let { safeType(it) }
    //endregion

    //region reference identity (must-alias support)

    /**
     * Versioned map-typed locations whose SSA values are `(Array U <elem>)` heap
     * maps (instance fields of arbitrary receivers). Keys start with `fld$` so the
     * array-store frame loop ([execAssign]) never mistakes a field map for a Java
     * array value.
     */
    private fun isFieldMapKey(key: String): Boolean = key.startsWith("fld$")

    private val arrayRefFns = HashMap<String, String>()

    /**
     * Declares (once per element sort) and returns the `$arrayref_…` function whose
     * application to an array *value* yields the *reference identity* of that array
     * (a `U` constant). Java `==` on arrays compares identities — never contents —
     * and every element store to an array value `v1` is visible through any other
     * array value `v2` whose identity is provably equal. Identity is a plain
     * equality-theory sort, so the alias frames below are decided by the solver
     * without extensional (content) reasoning.
     */
    private fun arrayRefFn(contentType: SmtType.Array): String {
        val tag = tagOf(contentType)
        return arrayRefFns.getOrPut(tag) {
            val fn = "\$arrayref_$tag"
            query.addCommand(
                term.command(
                    "declare-fun", term.symbol(fn),
                    SList(null, null, listOf(arraySortTerm(contentType))),
                    term.symbol("U")
                )
            )
            fn
        }
    }

    /** The reference identity of an array-valued [SExpr], or `null` for non-arrays. */
    private fun arrayRef(v: SExpr): SExpr? {
        val arr = v.smtType as? SmtType.Array ?: return null
        if (v.toString().startsWith("fld$")) return null
        return term.list(null, SmtType.JAVA_OBJECT, term.symbol(arrayRefFn(arr)), v)
    }

    //region array reference nullability (P4.2)

    /**
     * P4.2: arrays are ordinary references — *nullable by default*. An array-typed
     * location (parameter, field, local) may hold `null` unless its declaration
     * carries the JML `non_null` modifier (then it never does, and the VCG admits
     * it as an implicit requires / type invariant). Dereferencing a (possibly)
     * null array (`a[i]`, `a.length`, an element store) is a runtime null-checks,
     * and `arr == null` / `arr != null` compare against the per-sort null-array
     * value below instead of folding to constant false/true.
     */
    private val nonNullArrayLocs = HashSet<String>()

    /** Subset of [nonNullArrayLocs] whose non-nullness is *assumed at entry*
     *  (implicit `requires a != null` for parameters, type invariants for fields).
     *  Non-nullness is never provable in the body unless the caller guarantees it
     *  or an earlier verified store/creation established it. */
    private val nonNullEntryKeys = HashSet<String>()

    private val nullArrayConsts = HashMap<String, String>()

    /**
     * Statically known runtime component types of arrays allocated directly in the
     * verified body, keyed by the normalized location key (`a`, `this.data`).
     *
     * Java arrays are covariant: `Object[] a = new String[1]` has runtime component
     * type `String`, so `a[0] = new Object()` compiles but throws an
     * `ArrayStoreException`. Entries are recorded only for a direct
     * `new T[...]`/`new T[]{...}` allocation into the same key and dropped on every
     * other write, under a non-trivial guard, on loop havoc, and across inlining.
     * Dropping knowledge is always sound: it merely suppresses the `array-store`
     * type-match obligation. A location without an entry (parameter, field, callee
     * result, alias, merged allocation) keeps the previous behavior.
     */
    private val arrayComponentTypes = LinkedHashMap<String, Type>()

    /** The per-sort `$null_array_<tag>` constant: the /null/ array reference value
     *  of an array sort, declared lazily on first use (queries without array null
     *  semantics — legacy callers of the translator — stay untouched). */
    private fun nullArrayConst(type: SmtType.Array): String {
        val tag = tagOf(type)
        return nullArrayConsts.getOrPut(tag) {
            val fn = "\$null_array_$tag"
            query.addCommand(
                term.command("declare-const", term.symbol(fn), arraySortTerm(type))
            )
            fn
        }
    }

    /** The `$null_array_<sort>` value for an array sort (a typed reference to the
     *  declared constant; declares it in the query on first use). */
    private fun nullArrayValue(type: SmtType.Array): SExpr {
        val v = term.variable(type, null, nullArrayConst(type))
        assumeLengthNonNeg(v)
        return v
    }

    /** `arr == null` as a real predicate (arrays are nullable references, P4.2). */
    private fun isNullArray(arr: SExpr): SExpr {
        val a = arr.smtType as? SmtType.Array ?: return term.makeFalse()
        return equality(arr, nullArrayValue(a))
    }

    /** `arr != null` as a real predicate (arrays are nullable references, P4.2). */
    private fun nonNullArray(arr: SExpr): SExpr {
        val a = arr.smtType as? SmtType.Array ?: return term.makeTrue()
        return term.not(equality(arr, nullArrayValue(a)))
    }

    /**
     * P4.2: decides whether an array-typed source expression may denote `null`.
     * Default true — arrays are nullable references. Never-null only for
     * `new T[...]` results and `non_null`-declared locations (parameters, fields,
     * locals — resolved by name; `this`-scoped fields). Other receivers default to
     * nullable, on the safe side.
     */
    private fun arrayMayBeNull(e: Expression): Boolean = when (e) {
        is ArrayCreationExpr -> false
        is NameExpr -> e.nameAsString !in nonNullArrayLocs
        is FieldAccessExpr -> !((e.scope is ThisExpr) && "this.${e.nameAsString}" in nonNullArrayLocs)
        else -> true
    }

    /**
     * Gathers the array locations declared `/*@ non_null @*/` (the only arrays that
     * are never null by declaration) and the subset whose non-nullness is assumed
     * at entry. Runs before [setupContext] so the entry assumptions can be emitted
     * against the declared slots.
     */
    private fun collectNonNullArrayLocs() {
        val callable = ctx.callable
        fun hasNonNullModifier(mods: NodeList<Modifier>): Boolean =
            mods.any {
                (it.keyword as? Modifier.DefaultKeyword) == Modifier.DefaultKeyword.JML_NON_NULL
            }
        for (p in callable.parameters) {
            if (p.type.isArrayType && hasNonNullModifier(p.getModifiers())) {
                nonNullArrayLocs.add(p.nameAsString)
                // the parameter's non-nullness is the caller's implicit `requires a != null`
                nonNullEntryKeys.add(p.nameAsString)
            }
        }
        for (f in ctx.enclosingType.fields) {
            if (!hasNonNullModifier(f.getModifiers())) continue
            for (v in f.variables) {
                if (!v.type.isArrayType) continue
                val key = if (f.isStatic) v.nameAsString else "this.${v.nameAsString}"
                nonNullArrayLocs.add(key)
                // bare-name reads (`data` for `this.data`) resolve to the same location
                nonNullArrayLocs.add(v.nameAsString)
                // fields are the type invariant — assumed at method entry
                nonNullEntryKeys.add(key)
            }
        }
        // locals: non-null is a *requirement* on every value stored into them —
        // comparisons fold and derefs skip the nullcheck, but each assignment is
        // obligated (see flatWrite).
        for (vde in callable.findAll(VariableDeclarationExpr::class.java)) {
            if (!hasNonNullModifier(vde.getModifiers())) continue
            for (v in vde.variables) {
                if (v.type.isArrayType) nonNullArrayLocs.add(v.nameAsString)
            }
        }
    }

    //endregion

    //region versioned identity-keyed field maps

    /**
     * Identity-keyed (versioned) field maps make writes to a scalar/object field of
     * an *arbitrary* receiver visible through every other reference that provably
     * denotes the same object (`b2 = b; b2.value = 5` ⇒ `b.value == 5`). For a field
     * `name` of SMT sort `elem`, the map value is a `(Array U <elem>)` heap map,
     * SSA-versioned under the key `fld$<tag>.<name>` exactly like a local variable:
     * a write is `map' = ite(g, store(map, receiver, v), map)`, a read is
     * `(select map receiver)`. Distinct objects (distinct `U` constants) never
     * observe each other's stores; the alias decision is left to the solver on `U`.
     *
     * `this`-receiver fields, array-typed fields and static fields keep the flat
     * per-path model — this model complements it for receivers that resolve to an
     * environment term (`params`, locals, `this.<field>` objects).
     */
    private fun fieldMapKey(field: String, elem: SmtType): String {
        val tag = when {
            elem === SmtType.JAVA_OBJECT -> "obj"
            elem === SmtType.INT -> "int"
            elem === SmtType.BOOL -> "bool"
            elem === SmtType.BV32 -> "bv32"
            else -> "t_" + elem.toString().filter { it.isLetterOrDigit() }
        }
        return "fld$$tag.$field"
    }

    /** The declared SMT sort `(Array U <elem>)` of a field map. */
    private fun fieldMapSort(elem: SmtType): SExpr = SList(
        null, null,
        listOf(
            term.symbol("Array"), term.symbol("U"),
            if (elem === SmtType.JAVA_OBJECT) term.symbol("U") else term.type(elem)
        )
    )

    private fun fieldMapType(elem: SmtType): SmtType = SmtType.Array(SmtType.JAVA_OBJECT, elem)

    /** Declares the base (unconstrained) version of a field map into the current env. */
    private fun declareFieldMap(mapKey: String, elem: SmtType) {
        // A map first touched inside a branch environment (e.g. a catch body) is
        // registered in that environment only; the enclosing environment then
        // re-declares it on its next read. Re-register the already declared base
        // constant instead of emitting a duplicate `declare-const` (which makes the
        // solver reject every condition of the query).
        fieldMapBase[mapKey]?.let { base ->
            env[mapKey] = base
            envTypes[mapKey] = fieldMapType(elem)
            continueFromCurrentValue(mapKey, elem, base)
            return
        }
        query.addCommand(term.command("declare-const", term.symbol(mapKey), fieldMapSort(elem)))
        val t = fieldMapType(elem)
        val base = term.variable(t, null, mapKey)
        fieldMapBase[mapKey] = base
        env[mapKey] = base
        envTypes[mapKey] = t
        // The `\old` view is a snapshot taken at callable entry (see [setupContext]):
        // a map first touched *after* that snapshot (a `requires` clause or a body
        // write) is unknown to it. Its pre-state is exactly the base, un-versioned
        // map — every later version is created by a write — so bind the base map in
        // the `\old` view too. Without this, `\old(o.f)` fell through to the *live*
        // map version and silently read the post-state.
        if (!oldEnv.containsKey(mapKey)) oldEnv[mapKey] = base
        // Anchor the base map's entry at `this` to the flat `this.<field>` slot so a
        // field read on an alias of `this` that issued before the map became live
        // (requires clauses, entry values) keeps its value once reads switch to the
        // map: `select(base, this)` equals the flat entry until a write through a
        // provably aliasing receiver actually stores into `this`'s slot.
        //
        // The anchor is only meaningful for a map declared from the *caller's* own
        // field: a receiver-derived declaration (a call through `o.m()` or a frame
        // entry `o.f`) takes its element sort from `o`'s type, and the caller's
        // same-named field may have a different sort (an `int` field of `o` next to
        // a `long` field of `this`). Equating the two is then ill-sorted and Z3
        // rejects the whole query, so skip the anchor unless the flat slot has
        // exactly the map's element sort.
        val field = mapKey.substringAfterLast('.')
        val thisRepr = env["this"]
        val flat = env["this.$field"]
        if (thisRepr != null && flat != null && thisRepr.smtType === SmtType.JAVA_OBJECT &&
            envTypes["this.$field"] == elem && flat.smtType == elem
        ) {
            // The base map is the *entry* state (it is also the `\old` view), so its
            // `this` entry is the entry value of the flat slot. A map first touched
            // after the field changed (a loop havoc, an earlier write) continues as a
            // version that stores the current value; anchoring the base at the
            // current value made `\old(f)` read the changed field.
            val entry = oldEnv["this.$field"]?.takeIf { it.smtType == elem } ?: flat
            query.addAssert(equality(term.select(elem, null, base, thisRepr), entry))
            continueFromCurrentValue(mapKey, elem, base)
        }
    }

    /** When the flat `this.<field>` slot no longer holds its entry value, the map
     *  [base] just (re-)registered for it continues as a version storing the current
     *  value at `this` (see [declareFieldMap]). */
    private fun continueFromCurrentValue(mapKey: String, elem: SmtType, base: SExpr) {
        val field = mapKey.substringAfterLast('.')
        val thisRepr = env["this"] ?: return
        val flat = env["this.$field"] ?: return
        if (thisRepr.smtType !== SmtType.JAVA_OBJECT || envTypes["this.$field"] != elem || flat.smtType != elem) return
        val entry = oldEnv["this.$field"]?.takeIf { it.smtType == elem } ?: flat
        if (entry === flat || sameSExpr(entry, flat)) return
        val next = freshFieldMapVersion(mapKey, elem)
        query.addAssert(equality(next, term.store(base, thisRepr, flat)))
    }

    /** Next SSA version of a field map, declared with the printable `(Array U …)` sort. */
    private fun freshFieldMapVersion(mapKey: String, elem: SmtType): SExpr {
        if (env[mapKey] == null) declareFieldMap(mapKey, elem)
        val name = nextName(mapKey)
        query.addCommand(term.command("declare-const", term.symbol(name), fieldMapSort(elem)))
        val t = fieldMapType(elem)
        val v = term.variable(t, null, name)
        env[mapKey] = v
        envTypes[mapKey] = t
        return v
    }

    /** [freshVersion] that knows the field-map keys (their sort cannot be printed by
     *  the generic `SmtType.Array` printer, which would emit the `Object` placeholder
     *  for the reference index). */
    private fun freshVersionFor(key: String, type: SmtType): SExpr =
        if (isFieldMapKey(key) && type is SmtType.Array) freshFieldMapVersion(key, type.to) else freshVersion(key, type)

    /** Declares a fresh havoc constant of [type] for [key] using the printable sort. */
    private fun declareHavocConst(key: String, type: SmtType): SExpr {
        val name = "\$havoc_${++uid}"
        if (isFieldMapKey(key) && type is SmtType.Array) {
            query.addCommand(term.command("declare-const", term.symbol(name), fieldMapSort(type.to)))
        } else if (type === SmtType.JAVA_OBJECT) {
            query.addCommand(term.command("declare-const", term.symbol(name), term.symbol("U")))
        } else {
            query.declareConst(name, type)
        }
        val v = term.variable(type, envJavaTypes[key], name)
        env[key] = v
        if (type is SmtType.Array && !isFieldMapKey(key)) assumeLengthNonNeg(v)
        return v
    }

    /** Strong update `map[receiver] := v` with phi-style framing by [g]. */
    private fun fieldMapStore(field: String, elem: SmtType, recvTerm: SExpr, v: SExpr, g: SExpr, mode: Mode) {
        val mapKey = fieldMapKey(field, elem)
        if (env[mapKey] == null) declareFieldMap(mapKey, elem)
        val prevMap = env[mapKey]!!
        val nextMap = freshFieldMapVersion(mapKey, elem)
        emitPhi(mode, equality(nextMap, phiIt(g, term.store(prevMap, recvTerm, v), prevMap)))
    }
    //endregion

    /** Declares a constant of [type] using the encoding's `U` sort for references
     *  (a bare `SmtType.JAVA_OBJECT` would print the placeholder sort `Object`). */
    private fun declareSmtConst(name: String, type: SmtType) {
        if (type === SmtType.JAVA_OBJECT) {
            query.addCommand(term.command("declare-const", term.symbol(name), term.symbol("U")))
        } else {
            query.declareConst(name, type)
        }
    }

    //region symbol table
    private fun nextName(key: String): String {
        val v = (versions[key] ?: 0) + 1
        versions[key] = v
        // A write to a location that already holds a value (a field/parameter
        // declared by [setupContext] or an earlier assignment) must get a fresh
        // `key$N` constant. Reusing the base name `key` — allowed only for the
        // write that actually *introduces* a location — would make a self-referential
        // first write such as `f = f + 1` assert `f = f + 1`, an unsatisfiable
        // context that silently turns every VC into a trivial proof.
        return if (v == 1 && !env.containsKey(key)) key else "$key\$$v"
    }

    private fun freshVersion(key: String, type: SmtType, javaType: ResolvedType? = null): SExpr {
        val name = nextName(key)
        if (type === SmtType.JAVA_OBJECT) {
            query.addCommand(
                term.command("declare-const", term.symbol(name), term.symbol("U"))
            )
        } else {
            query.declareConst(name, type)
        }
        val v = term.variable(type, javaType ?: envJavaTypes[key], name)
        env[key] = v
        envTypes[key] = type
        return v
    }

    private fun freshTemp(type: SmtType, javaType: ResolvedType? = null): SExpr {
        val name = "\$t${++uid}"
        if (type === SmtType.JAVA_OBJECT) {
            query.addCommand(
                term.command("declare-const", term.symbol(name), term.symbol("U"))
            )
        } else {
            query.declareConst(name, type)
        }
        val v = term.variable(type, javaType, name)
        if (type is SmtType.Array) assumeLengthNonNeg(v)
        return v
    }

    private fun flag(key: String): SExpr = env[key] ?: term.makeFalse()

    /** `ite` that tolerates missing java types (e.g. auxiliary boolean flags). */
    private fun iteTerm(cond: SExpr, then: SExpr, otherwise: SExpr): SExpr =
        SList(then.smtType ?: otherwise.smtType, then.javaType, listOf(term.symbol("ite"), cond, then, otherwise))

    /** `ite(cond, a, b)` that collapses to `a` when [cond] is the canonical `true`
     *  (a trivial [effectiveGuard]): straight-line assignments then bind `next`
     *  directly instead of emitting `(ite true v old)` phis, which measurably
     *  hurt the BV solver around the recursive `\sum` function (see effectiveGuard). */
    private fun phiIt(cond: SExpr, then: SExpr, otherwise: SExpr): SExpr =
        if (cond === term.makeTrue()) then else iteTerm(cond, then, otherwise)

    /** A location key for an [NfLocal]: local variable, or (implicit this-)field. */
    private fun localKey(name: String): String = when {
        // a declared local/parameter always owns the bare slot, even if the class
        // declares a field with the same name
        name in declaredLocals -> name

        isStaticFieldOfEnclosing(name) -> name

        isFieldOfEnclosing(name) -> "this.$name"

        env.containsKey("this.$name") -> "this.$name"

        else -> name
    }

    /** Registers a declaration target as a declared local before it is keyed. */
    private fun registerDeclaredLocal(l: NfLocation) {
        if (l is NfLocal && l.declaredType != null) declaredLocals.add(l.key)
    }

    /** Names of locals/blocks declared inside [stmts] (recursively). */
    private fun declaredLocalNames(stmts: List<NfStmt>): Set<String> {
        val out = HashSet<String>()
        fun loc(l: NfLocation) {
            if (l is NfLocal && l.declaredType != null) out.add(l.key)
        }
        fun go(l: List<NfStmt>) {
            for (s in l) {
                when (s) {
                    is NfAssign -> loc(s.target)

                    is NfHavoc -> loc(s.location)

                    is NfIf -> {
                        go(s.thenStmts); go(s.elseStmts)
                    }

                    is NfScope -> go(s.body)

                    is NfLoop -> {
                        go(s.prologue); go(s.condPrefix); go(s.body)
                    }

                    is NfTryCatch -> {
                        go(s.tryBody); s.catches.forEach { go(it.body) }; go(s.finallyBody)
                    }

                    is NfSwitch -> s.cases.forEach { go(it.body) }

                    else -> {}
                }
            }
        }
        go(stmts)
        return out
    }

    /** Drops branch/catch-scoped local keys from [map] and the type tables. */
    private fun dropLocalKeys(
        names: Set<String>,
        map: MutableMap<String, SExpr>,
        typesBefore: Map<String, SmtType>,
        javaBefore: Map<String, ResolvedType?>,
    ) {
        for (n in names) {
            map.remove(n)
            if (typesBefore.containsKey(n)) envTypes[n] = typesBefore[n]!! else envTypes.remove(n)
            if (javaBefore.containsKey(n)) envJavaTypes[n] = javaBefore[n] else envJavaTypes.remove(n)
            arrayComponentTypes.remove(n)
        }
    }

    /**
     * Executes a lexically scoped statement list and drops the locals it declared
     * when the scope exits, restoring any pre-scope environment entry of the same
     * key (a static field shadowed by a local) and the enclosing [declaredLocals].
     * [includeExisting] is false for loop bodies where a loop-control variable
     * (`$idx` of a foreach) was already declared before the loop and belongs to the
     * loop scope, not to one iteration.
     */
    private fun execScoped(
        stmts: List<NfStmt>,
        guard: SExpr,
        mode: Mode,
        includeExisting: Boolean = true,
    ): SExpr = withLocalScope(stmts, includeExisting) { exec(stmts, guard, mode) }

    /** Runs [body] while treating declarations in [scopeStmts] as a lexical scope:
     *  on exit the declared locals are dropped (or restored to their pre-scope
     *  environment entry), `declaredLocals`/type tables are restored. */
    private fun <T> withLocalScope(
        scopeStmts: List<NfStmt>,
        includeExisting: Boolean,
        body: () -> T,
    ): T {
        val declaredBefore = HashSet(declaredLocals)
        val envBefore = LinkedHashMap(env)
        val typesBefore = HashMap(envTypes)
        val javaBefore = HashMap(envJavaTypes)
        try {
            return body()
        } finally {
            val declared = declaredLocalNames(scopeStmts)
            val names = if (includeExisting) declared else declared.filterTo(HashSet()) { it !in declaredBefore }
            for (n in names) {
                if (envBefore.containsKey(n)) env[n] = envBefore[n]!! else env.remove(n)
                if (typesBefore.containsKey(n)) envTypes[n] = typesBefore[n]!! else envTypes.remove(n)
                if (javaBefore.containsKey(n)) envJavaTypes[n] = javaBefore[n] else envJavaTypes.remove(n)
                arrayComponentTypes.remove(n)
            }
            declaredLocals.clear()
            declaredLocals.addAll(declaredBefore)
        }
    }

    /**
     * Whether [name] denotes a field of the enclosing instance — its own field or
     * one inherited from a resolvable supertype. Bare writes/reads of such a name
     * denote `this.<name>`.
     */
    private fun isFieldOfEnclosing(name: String): Boolean =
        ctx.enclosingType.fields.any { f -> f.variables.any { it.nameAsString == name } } ||
            name in ghostFieldSorts ||
            enclosingFieldType(name) != null

    private fun isStaticFieldOfEnclosing(name: String): Boolean =
        (ctx.enclosingType.fields + ghostFields).any { f -> f.isStatic && f.variables.any { it.nameAsString == name } }

    private fun emit(mode: Mode, guard: SExpr, formula: SExpr) {
        val f = if (guard == term.makeTrue() && guard.toString() == "true") formula else term.impl(guard, formula)
        when (mode) {
            is Mode.Real -> query.addAssert(f)
            is Mode.Record -> mode.rec.conjuncts.add(f)
        }
    }

    /** Emits [formula] without wrapping it in the guard: used for phi-style bindings
     *  (`v' = ite(cond, new, old)`) whose guards re-appear inside the formula, so that
     *  dead paths (e.g. a `return` after an unrolled loop that never exits) still keep
     *  the previous value instead of leaving the new constant unconstrained. */
    private fun emitPhi(mode: Mode, formula: SExpr) {
        when (mode) {
            is Mode.Real -> query.addAssert(formula)
            is Mode.Record -> mode.rec.conjuncts.add(formula)
        }
    }

    private fun addObligation(kind: String, description: String, prop: SExpr, mode: Mode, node: com.github.javaparser.ast.Node? = null) {
        val ob =
            when (mode) {
                is Mode.Real -> prop

                is Mode.Record -> {
                    var premise = mode.rec.premise
                    for (c in mode.rec.conjuncts) premise = term.and(premise, c)
                    term.impl(premise, prop)
                }
            }
        val number = obligations.size + 1
        val loc = node?.range?.orElse(null)
        val id = "$vcPrefix#$kind-$number@${loc?.begin?.line ?: "-"}:${loc?.begin?.column ?: "-"}"
        obligations.add(VerificationCondition(id, description, ob, loc, kind))
    }
    //endregion

    //region statement execution (SP semantics)
    private fun exec(stmts: List<NfStmt>, guard: SExpr, mode: Mode): SExpr {
        var g = guard
        for (s in stmts) g = execStmt(s, g, mode)
        return g
    }

    /** Executes a statement; returns the path guard for the *following* statements. */
    private fun execStmt(s: NfStmt, guard: SExpr, mode: Mode): SExpr {
        when (s) {
            is NfAssign -> execAssign(s, guard, mode)

            is NfCall -> handleCall(s.call, effectiveGuard(guard, s), mode)

            is NfIf -> execIf(s, guard, mode)

            is NfScope -> return execScoped(s.body, guard, mode)

            is NfLoop -> {
                execLoop(s, guard, mode)
                return exitGuards[s.loopId] ?: guard
            }

            is NfThrow -> execThrow(s, guard, mode)

            is NfTryCatch -> return execTryCatch(s, guard, mode)

            is NfSwitch -> execSwitch(s, guard, mode)

            is NfReturn -> execReturn(s, guard, mode)

            is NfBreak -> {
                val g = effectiveGuard(guard, s)
                setFlag(ExprTranslator.BREAK + s.loopId, g, mode)
                // loop contract: the breaks clause holds when the loop is left via break
                val f = loopFrames.lastOrNull { it.loopId == s.loopId }
                if (f != null && f.strategy != LoopStrategy.UNROLL && f.breaks.isNotEmpty()) {
                    val brkT = translatorOf(envOverride = loopClauseEnv(env, f))
                    var clause = term.makeTrue()
                    for (b in f.breaks) clause = term.and(clause, brkT.tr(b))
                    addObligation("break-clause", "loop breaks clause ${describe(s.origin!!)}", term.impl(g, clause), mode)
                }
            }

            is NfContinue -> {
                val g = effectiveGuard(guard, s)
                setFlag(ExprTranslator.CONTINUE + s.loopId, g, mode)
                val f = loopFrames.lastOrNull { it.loopId == s.loopId }
                if (f != null && f.strategy != LoopStrategy.UNROLL) {
                    val contT = translatorOf(envOverride = loopClauseEnv(env, f))
                    var clause = term.makeTrue()
                    for (c in f.continues) clause = term.and(clause, contT.tr(c))
                    if (f.continues.isNotEmpty()) {
                        addObligation("continue-clause", "loop continues clause ${describe(s.origin!!)}", term.impl(g, clause), mode)
                    }
                    // a continue reaches the loop head, so the invariant must hold here
                    // (after an update part it is owed after the update instead, which
                    // the preserved check covers: the update clears the continue flag)
                    if (f.invariants.isNotEmpty() && !f.hasUpdate) {
                        var inv = term.makeTrue()
                        for (e in f.invariants) inv = term.and(inv, contT.tr(e))
                        addObligation("loop-invariant-continue", "loop invariant at continue ${describe(s.origin!!)}", term.impl(g, inv), mode)
                    }
                }
            }

            is NfAssume -> {
                var g = effectiveGuard(guard, s)
                s.guardNoBreakLoop?.let { id ->
                    g = term.and(g, term.not(flag(ExprTranslator.BREAK + id)))
                }
                emit(mode, g, translatorOf().tr(s.expr))
            }

            is NfAssert -> addObligation(
                "assert",
                "assert ${s.origin?.let { describe(it) } ?: ""}",
                term.impl(effectiveGuard(guard, s), translatorOf().tr(s.expr)), mode,
                s.origin
            )

            is NfHavoc -> {
                // A local declared without initializer must get the sort of its
                // *declared* type (e.g. BV32 in BOUNDED mode), not the Int fallback —
                // otherwise later assignments mix Int and bit-vector sorts.
                registerDeclaredLocal(s.location)
                val key = locationKey(s.location)
                // a fresh unconstrained value has an unknown runtime component type
                arrayComponentTypes.remove(key)
                val declared = (s.location as? NfLocal)?.declaredType?.let { tryResolve(it) }
                val type = envTypes[key] ?: declared?.let { safeType(it) } ?: locType(s.location)
                freshVersion(key, type)
            }
        }
        return guard
    }

    private fun describe(n: com.github.javaparser.ast.Node): String {
        val r = n.range.orElse(null)
        return "at line ${r?.begin?.line ?: "?"}"
    }

    /** Guard extended by the negation of the abrupt-completion flags that make the
     * statement unreachable (method return, thrown exception, breaks of enclosing
     * loops, continue of the innermost loop). */
    private fun effectiveGuard(guard: SExpr, s: NfStmt): SExpr {
        var g = term.and(guard, term.not(flag(ExprTranslator.RET)))
        g = term.and(g, term.not(flag(ExprTranslator.EXC)))
        for (id in enclosingBreakIds(s)) {
            g = term.and(g, term.not(flag(ExprTranslator.BREAK + id)))
        }
        innermostContinueId(s)?.let { id ->
            g = term.and(g, term.not(flag(ExprTranslator.CONTINUE + id)))
        }
        // A guard whose conjuncts are all literal `false` flags is statically `true`
        // (no abrupt completion has happened on this path). Normalizing it to the
        // canonical `true` keeps straight-line statements bit-free: `emit` then
        // asserts the formula bare instead of `(=> (and (not false) ...) φ)`, and
        // `phiIt` drops the `(ite true v old)` wrapper. With the recursive `\sum`
        // function around, those residual `=> true`/`ite true` forms stall the BV
        // solver's instantiation on the loop-step obligations (measured: ~1s vs
        // non-termination on KeyFor's invariant-preserved/variant checks).
        return if (triviallyTrue(g)) term.makeTrue() else g
    }

    /** Whether [e] is syntactically (and semantically) `true` under literal `false` flags:
     *  the `true` atom, `(not false)`, or a conjunction all of whose conjuncts are. */
    private fun triviallyTrue(e: SExpr): Boolean = when (e) {
        is SAtom -> e.value == "true"

        is SList -> {
            val head = e.get(0)
            when {
                head is SAtom && head.value == "not" && listArity(e) == 2 ->
                    (e.get(1) as? SAtom)?.value == "false"

                head is SAtom && head.value == "and" ->
                    (1 until listArity(e)).all { triviallyTrue(e.get(it)) }

                else -> false
            }
        }

        else -> false
    }

    /** Whether [e] is syntactically `false` under literal flags (`false`, `(not true)`,
     *  or an `and` with a `false` conjunct). */
    private fun syntacticallyFalse(e: SExpr): Boolean = when (e) {
        is SAtom -> e.value == "false"

        is SList -> {
            val head = e.get(0)
            when {
                head is SAtom && head.value == "not" && listArity(e) == 2 ->
                    (e.get(1) as? SAtom)?.value == "true"

                head is SAtom && head.value == "and" ->
                    (1 until listArity(e)).any { syntacticallyFalse(e.get(it)) }

                else -> false
            }
        }

        else -> false
    }

    /** Number of elements in the S-expression list [e] (SList exposes no size accessor). */
    private fun listArity(e: SList): Int {
        var i = 0
        while (true) {
            try {
                e.get(i)
                i++
            } catch (_: IndexOutOfBoundsException) {
                return i
            }
        }
    }

    private val loopContext = ArrayDeque<Pair<Int, Boolean>>() // (loopId, isSwitch?)

    /** Per-loop contract data used at break/continue points. */
    private class LoopFrame(
        val loopId: Int,
        val strategy: LoopStrategy,
        val invariants: List<Expression>,
        val breaks: List<Expression>,
        val continues: List<Expression>,
        val returns: List<Expression>,
        /** desugared `$idxN` variable of a `foreach` loop; KeY's `\index` keyword
         *  in the loop's clauses resolves to it. `null` for ordinary loops. */
        val indexVar: String? = null,
        /** the loop has a `for`/`foreach` update part: a `continue` reaches the
         *  loop head only after it, where the preserved check covers the invariant */
        val hasUpdate: Boolean = false,
    )

    private val loopFrames = ArrayDeque<LoopFrame>()

    private fun enclosingBreakIds(@Suppress("UNUSED_PARAMETER") s: NfStmt): List<Int> =
        loopContext.map { it.first }.toList()

    private fun innermostContinueId(@Suppress("UNUSED_PARAMETER") s: NfStmt): Int? =
        // a `continue` never targets a switch (the normalizer only pushes loop ids on
        // the continue stack); skip switch-like entries pushed by execSwitch
        loopContext.lastOrNull { !it.second }?.first

    private fun setFlag(key: String, guard: SExpr, mode: Mode) {
        val prev = env[key] ?: term.makeFalse()
        val f = freshVersion(key, SmtType.BOOL)
        // phi-style binding: `f = ite(guard, true, prev)`. Without it, `f` stays an
        // unconstrained fresh constant on paths where the guard is false, which lets
        // the solver spuriously take the abrupt-completion branch (`$break`/`$continue`)
        // later (e.g. in an unrolled loop's exit conditions) with unbound post values.
        emitPhi(mode, equality(f, phiIt(guard, term.makeTrue(), prev)))
    }

    /** Executes a `throw`; sets the exceptional completion flags, disabling normal
     * completion of the current path (effectiveGuard filters on `$exc` afterwards). */
    private fun execThrow(s: NfThrow, guard: SExpr, mode: Mode) {
        val g = effectiveGuard(guard, s)
        val v = atom(s.exception, g, mode)
        // exception value (fresh) and thrown flag, bound phi-style so a throw under a
        // dead guard keeps previous values instead of leaving fresh constants unconstrained
        val prevEv = env[ExprTranslator.EXCVAL] ?: term.makeNull()
        val ev = freshVersion(ExprTranslator.EXCVAL, SmtType.JAVA_OBJECT)
        emitPhi(mode, equality(ev, phiIt(g, v, prevEv)))
        val prevExc = env[ExprTranslator.EXC] ?: term.makeFalse()
        val exc = freshVersion(ExprTranslator.EXC, SmtType.BOOL)
        emitPhi(mode, equality(exc, phiIt(g, term.makeTrue(), prevExc)))
    }

    /**
     * Lowers `try/catch/finally`. The try body is executed; if it threw an exception
     * (`$exc`) whose runtime type matches a catch clause (via the `instanceof`
     * predicate of the reference encoding), the first matching catch body runs with
     * the bound variable equal to the thrown value. If `finally` is present it runs on
     * the handled and normal paths. The exception flag is reset so the enclosing path
     * continues normally whenever the exception was handled or none was thrown.
     */
    private fun execTryCatch(s: NfTryCatch, guard: SExpr, mode: Mode): SExpr {
        val g = effectiveGuard(guard, s)
        val preTry = LinkedHashMap(env)
        val declaredBeforeTry = HashSet(declaredLocals)
        val typesBeforeTry = HashMap(envTypes)
        val javaBeforeTry = HashMap(envJavaTypes)

        // (1) execute the try body
        exec(s.tryBody, g, mode)
        val afterTry = LinkedHashMap(env)
        val tryDeclared = declaredLocalNames(s.tryBody)
        dropLocalKeys(tryDeclared, afterTry, typesBeforeTry, javaBeforeTry)
        env = LinkedHashMap(afterTry)
        declaredLocals.clear()
        declaredLocals.addAll(declaredBeforeTry)
        val exc = flag(ExprTranslator.EXC)
        val excval = flag(ExprTranslator.EXCVAL)
        // Each clause records its post-body environment together with its clause
        // guard; the post-try merge then selects the *matching* clause's value.
        val clauseEnvs = ArrayList<Pair<SExpr, Map<String, SExpr>>>()

        // (2) run the first matching catch clause.
        //     Each catch `C_i` matches when an exception was thrown and (if C_i has a
        //     declared type) the thrown object is a subtype of that type, and no earlier
        //     clause already matched.
        env = LinkedHashMap(afterTry)
        val snapshot = LinkedHashMap(env)
        var handled = term.makeFalse()
        var anyCatch = false
        // exception state that survives the try/catch: the pending exception when
        // no clause handles it, or the state after the selected clause ran
        var resumeExc = exc
        for (c in s.catches) {
            val match =
                if (c.type != null) {
                    term.and(exc, typeMatch(excval, c.type))
                } else {
                    exc
                }
            // a clause matches when an exception is thrown and it matches and no
            // earlier clause already matched
            val cg = term.and(g, match, term.not(handled))
            // every clause's match (including the last one) must be part of
            // `handled`, which drives the post-try resume guard; a clause's own
            // guard still uses the pre-update `handled` for first-match semantics
            handled = term.or(handled, match)
            env = LinkedHashMap(snapshot)
            // a union catch type (`catch (A | B e)`) is a reference type, and an
            // unresolvable type must not fall back to the `safeType` int sort either:
            // binding the parameter to an int-sorted constant would make
            // `e == $excval` (a `U`-sorted value) ill-sorted
            val resolvedCatch =
                if (c.type == null || c.type is UnionType) null else tryResolve(c.type)
            val paramType =
                if (resolvedCatch == null) {
                    SmtType.JAVA_OBJECT
                } else {
                    safeType(resolvedCatch)
                }
            val declaredBeforeCatch = HashSet(declaredLocals)
            val typesBeforeCatch = HashMap(envTypes)
            val javaBeforeCatch = HashMap(envJavaTypes)
            declaredLocals.add(c.parameter)
            val bound = freshVersion(c.parameter, paramType)
            emit(mode, cg, equality(bound, excval))
            // The body runs *because* this clause caught the exception. Clear `$exc`
            // under the clause guard before executing it: `effectiveGuard` conjoins
            // the negated flags of the current env, so leaving the caught exception
            // set would conjoin `!$exc` with the clause's own `$exc` match and make
            // every statement of the body dead.
            val bodyExc = freshVersion(ExprTranslator.EXC, SmtType.BOOL)
            emitPhi(mode, equality(bodyExc, iteTerm(cg, term.makeFalse(), exc)))
            env[ExprTranslator.EXC] = bodyExc
            exec(c.body, cg, mode)
            val catchDeclared = setOf(c.parameter) + declaredLocalNames(c.body)
            val cleaned = LinkedHashMap(env)
            dropLocalKeys(catchDeclared, cleaned, typesBeforeCatch, javaBeforeCatch)
            env = cleaned
            declaredLocals.clear()
            declaredLocals.addAll(declaredBeforeCatch)
            // a handled exception's modifications continue past the try; keep every
            // clause's post-body state, selected later by its clause guard
            clauseEnvs += cg to LinkedHashMap(env)
            // the exception state after this clause only applies when it matched;
            // a clause that did not run leaves the pending state untouched
            resumeExc = iteTerm(cg, env[ExprTranslator.EXC] ?: exc, resumeExc)
            anyCatch = true
        }

        // Build the handled value per key as a nested `ite` over the clause guards:
        //     ite(cg_1, env_1[key], ite(cg_2, env_2[key], ..., afterTry[key]))
        // The first-match `!handled` conjunct already makes the guards mutually
        // exclusive, so a first-clause match yields the first clause's value rather
        // than the last clause's (the previous single `continueEnv` snapshot). Keys
        // absent from a clause fall through to the try's own value; keys introduced
        // by a clause alone are carried and filtered by the phi merge below.
        val continueEnv = LinkedHashMap(afterTry)
        if (anyCatch) {
            val keys = LinkedHashSet<String>()
            keys += afterTry.keys
            for ((_, clauseEnv) in clauseEnvs) keys += clauseEnv.keys
            for (key in keys) {
                // `$exc` is not a value: [resumeExc] carries the exception state
                if (key == ExprTranslator.EXC) continue
                var merged: SExpr? = afterTry[key]
                for ((cg, clauseEnv) in clauseEnvs.asReversed()) {
                    val v = clauseEnv[key] ?: continue
                    merged = if (merged == null) v else iteTerm(cg, v, merged)
                }
                if (merged != null) continueEnv[key] = merged
            }
        }

        // (3) merge the normal (no exception) with the handled state, run finally,
        //     and reset the exception flag.
        val normalGuard = term.and(g, term.not(exc))
        // the resume guard keeps the statement guard: `handled` is a disjunction of
        // `match` terms that contain `$exc`, so after a throw the try's own `g` is
        // false while a catch could still "match"; conjoining `g` prevents such a
        // dead try from resurrecting the post-try path
        val resumeGuard =
            if (anyCatch) term.or(normalGuard, term.and(g, handled)) else normalGuard
        // phi-merge between the try-normal state (`afterTry`) and the handled state
        // (`continueEnv`), selected by the `handled` predicate, so the value on the
        // no-exception path is the try's own modification.
        if (anyCatch) {
            env = LinkedHashMap(afterTry)
            for (key in afterTry.keys.union(continueEnv.keys)) {
                // `$exc` is not a value: [resumeExc] carries the merged exception
                // state so an *unhandled* exception stays visible after the try
                if (key == ExprTranslator.EXC) continue
                val handledV = continueEnv[key]
                var normalV = afterTry[key] ?: preTry[key]
                if (normalV == null && handledV != null) {
                    // A key that only a catch body introduced (its heap write must not
                    // be dropped). A field map's pre-state is its base constant, which
                    // may not exist yet when the first touch happened inside the catch:
                    // declare it (once — [declareFieldMap] is idempotent) and merge
                    // against it, so the write survives the merge and a later read
                    // reuses the same constant instead of declaring a duplicate.
                    val type = envTypes[key]
                    normalV = if (isFieldMapKey(key) && type is SmtType.Array) {
                        if (env[key] == null) declareFieldMap(key, type.to)
                        env[key]
                    } else {
                        // no pre-try value exists and nothing outside the catch can read
                        // the key: keep the handled value (no merge needed)
                        handledV
                    }
                }
                if (normalV != handledV && normalV != null && handledV != null) {
                    val type = envTypes[key] ?: continue
                    val phi = freshVersion(key, type)
                    // phi-style merge: `phi = ite(g, ite(handled, handledV, normalV), preTry)`
                    // so a try that is itself under a false guard keeps the pre-try
                    // value instead of leaving `phi` as an unconstrained constant. An
                    // unhandled exception keeps the state at the throw (`normalV`):
                    // `finally` and the caller's `signals` clauses observe it.
                    val pre = preTry[key] ?: normalV
                    emitPhi(mode, equality(phi, iteTerm(g, iteTerm(handled, handledV, normalV), pre)))
                    env[key] = phi
                }
            }
        } else {
            env = LinkedHashMap(afterTry)
        }
        // the caught exception is cleared on a handled path, so `finally` sees a
        // resumable state; an unhandled exception remains pending for the caller
        env[ExprTranslator.EXC] = resumeExc
        if (s.finallyBody.isNotEmpty()) execFinally(s.finallyBody, g, mode)
        // `$exc` is already cleared by the per-clause `bodyExc`/`resumeExc`
        // bookkeeping on a handled path, so it stays set only when the catch body
        // or the `finally` block raised a new exception. Forcing it false under the
        // resume guard would discard such a rethrow and "resume" a path that
        // actually propagates; keep the surviving exception instead.
        val prevExc = env[ExprTranslator.EXC] ?: term.makeFalse()
        val excFresh = freshVersion(ExprTranslator.EXC, SmtType.BOOL)
        emitPhi(mode, equality(excFresh, prevExc))
        // an unhandled exception keeps the path unreachable for the caller level
        return resumeGuard
    }
    /**
     * Runs a `finally` block on *every* path that entered the `try` (JLS 14.20.2):
     * normal completion, a handled exception, and the abrupt ones — `return`,
     * `break`/`continue`, and an exception no clause caught. The pending abrupt
     * completion is suspended (its flags cleared) while the block runs, so the
     * block's statements are live; afterwards it resumes unless the block itself
     * completed abruptly, which then replaces it.
     */
    private fun execFinally(body: List<NfStmt>, g: SExpr, mode: Mode) {
        val keys = LinkedHashSet<String>()
        keys += ExprTranslator.RET
        keys += ExprTranslator.EXC
        for ((id, isSwitch) in loopContext) {
            keys += ExprTranslator.BREAK + id
            if (!isSwitch) keys += ExprTranslator.CONTINUE + id
        }
        val saved = LinkedHashMap<String, SExpr>()
        for (k in keys) env[k]?.let { saved[k] = it }
        val savedExcVal = env[ExprTranslator.EXCVAL]
        val declaredBefore = HashSet(declaredLocals)
        val typesBefore = HashMap(envTypes)
        val javaBefore = HashMap(envJavaTypes)
        for (k in saved.keys) resetFlag(k, g, mode)
        exec(body, g, mode)
        val finallyDeclared = declaredLocalNames(body)
        if (finallyDeclared.isNotEmpty()) {
            dropLocalKeys(finallyDeclared, env, typesBefore, javaBefore)
            declaredLocals.clear()
            declaredLocals.addAll(declaredBefore)
        }
        // the block completed abruptly iff it set one of the (cleared) flags
        var abrupt: SExpr = term.makeFalse()
        for (k in keys) env[k]?.let { abrupt = term.or(abrupt, it) }
        for (k in keys) {
            val before = saved[k] ?: term.makeFalse()
            val now = env[k] ?: term.makeFalse()
            if (before == now) continue
            val f = freshVersion(k, SmtType.BOOL)
            emitPhi(mode, equality(f, iteTerm(abrupt, now, before)))
        }
        val excValNow = env[ExprTranslator.EXCVAL]
        if (savedExcVal != null && excValNow != null && excValNow != savedExcVal) {
            val ev = freshVersion(ExprTranslator.EXCVAL, SmtType.JAVA_OBJECT)
            emitPhi(mode, equality(ev, iteTerm(abrupt, excValNow, savedExcVal)))
        }
    }

    /** Builds an `instanceof`-style type match term for the reference encoding:
     *  `(instanceof value sort_C)` models the runtime type test “`value` is a `C`”.
     *  The predicate is uninterpreted — no axiom links it to `typeof`/`subtype` —
     *  so this is the intended reading, not a derived fact. A multi-catch union
     *  `A | B` matches when the value matches *any* alternative, encoded as
     *  `(or (instanceof value sort_A) (instanceof value sort_B))`.
     *  The sort constant is derived from the symbol solver's qualified name when the
     *  type resolves, so the catch/cast match agrees with the allocation's
     *  `typeof`/`instanceof` constant; the unqualified-name whitelist is only a
     *  fallback for detached/unresolvable nodes. */
    private fun typeMatch(value: SExpr, type: Type): SExpr {
        // rendering the whole union as one sort constant would emit an invalid symbol
        if (type is UnionType) {
            // a programmatically built empty union has no alternative and matches nothing;
            // `(or)` would be an invalid SMT term
            if (type.elements.isEmpty()) return term.makeFalse()
            return term.or(type.elements.map { typeMatch(value, it) })
        }
        return typeMatchQualified(value, qualifyType(type))
    }

    /** `instanceof`-style runtime type match against an already-qualified type name;
     *  shares the sort declaration/axiom with [typeMatch] and the catch-clause code. */
    private fun typeMatchQualified(value: SExpr, qualified: String): SExpr {
        ensureTypeSort(qualified)
        return term.list(
            null, SmtType.BOOL,
            term.symbol("instanceof"), value,
            term.symbol(typeSortName(qualified))
        )
    }

    /**
     * Returns the canonical qualified name of a reference [type]: the symbol
     * solver's `ResolvedReferenceType.qualifiedName` when the type is resolvable,
     * otherwise the whitelist-based [qualifyType] fallback for detached or
     * unresolvable AST nodes. Using the resolved name keeps a catch/cast type test
     * and the `typeof`/`instanceof` binding of the corresponding allocation on the
     * same sort constant.
     */
    private fun qualifyType(type: Type): String {
        val resolved = tryResolve(type) as? ResolvedReferenceType
        val qualified = try {
            resolved?.qualifiedName
        } catch (e: Exception) {
            null
        }
        return if (!qualified.isNullOrEmpty()) qualified else qualifyType(type.toString())
    }

    /** `\nothing`/`\everything` in an exception clause parse as a class type whose
     *  name is the keyword itself (the grammar accepts a `JML_IDENTIFIER` type name);
     *  returns whether [type] is exactly that keyword. */
    private fun isJmlKeywordType(type: Type, keyword: String): Boolean =
        type is ClassOrInterfaceType &&
            !type.scope.isPresent &&
            !type.typeArguments.isPresent &&
            type.annotations.isEmpty() &&
            type.nameAsString == keyword

    /** Resolves a possibly-unqualified type name to a canonical `java.lang.*` name. */
    private fun qualifyType(name: String): String {
        if (name.contains('.')) return name
        return when (name) {
            "Exception", "RuntimeException", "ArithmeticException", "NullPointerException",
            "ArrayIndexOutOfBoundsException", "IndexOutOfBoundsException", "Throwable", "Object",
            "String",
            -> "java.lang.$name"

            else -> declaredTypeQualifiedName(name) ?: name
        }
    }

    /**
     * The qualified name of the type the compilation unit declares under the simple
     * [name], when exactly one such (possibly nested) type exists. A detached type
     * node — e.g. the cast a pattern binding synthesizes, `(A) o` for
     * `o instanceof A a` — cannot be resolved, and its bare name must still meet the
     * sort constant of the resolved `Outer.A` used by the contract and allocations.
     */
    private fun declaredTypeQualifiedName(name: String): String? {
        val cu = ctx.callable.findAncestor(CompilationUnit::class.java).orElse(null) ?: return null
        val candidates = cu.findAll(com.github.javaparser.ast.body.TypeDeclaration::class.java)
            .filter { it.nameAsString == name }
        val single = candidates.singleOrNull() ?: return null
        return try {
            single.resolve().qualifiedName
        } catch (e: Exception) {
            single.fullyQualifiedName.orElse(null)
        }
    }

    /**
     * Lowers a `switch` statement with Java fall-through semantics. The selector is
     * evaluated exactly once, then each case group is executed under the guard
     * "the switch was already entered (fall through) OR this group's label matches
     * the selector" (the `default` group enters iff no label matched anywhere).
     * A `break` inside a case is encoded as a switch-scoped completion flag that
     * makes the remaining groups unreachable; a `return`/`throw` behaves as usual.
     * After the switch the break flag is reset so an *enclosing* unrolled loop can
     * re-enter the same switch node in its next iteration.
     */
    private fun execSwitch(s: NfSwitch, guard: SExpr, mode: Mode) {
        val g = effectiveGuard(guard, s)
        val sel = atom(s.selector, g, mode)
        val selfMatches = s.cases.map { c ->
            c.labels.fold(term.makeFalse()) { acc, label ->
                term.or(acc, equality(sel, translatorOf().tr(label)))
            }
        }
        // The selector matched *some* labelled group of this switch. Constant for the
        // whole chain (the selector is evaluated once and labels are compile-time
        // constants), so the default group can decide up front whether to fire.
        val anyMatch = selfMatches.fold(term.makeFalse()) { acc, m -> term.or(acc, m) }
        // Java gives all case groups of one switch block a single lexical scope:
        // a local declared in `case 1` is in scope in a fall-through `case 2` and
        // is only dropped after the whole switch.
        val switchBodies = s.cases.flatMap { it.body }
        withLocalScope(switchBodies, includeExisting = false) {
            loopContext.addLast(s.switchId to true)
            var entered: SExpr = term.makeFalse()
            for ((i, c) in s.cases.withIndex()) {
                // labelled group: enters when the selector equals one of its labels or a
                // previous group already started (fall through); default: enters when no
                // label matched anywhere
                val enterNow = if (c.labels.isEmpty()) term.not(anyMatch) else selfMatches[i]
                val cond = term.or(entered, enterNow)
                val condG = term.and(g, cond)
                exec(c.body, condG, mode)
                // phi-style: `enteredNext = ite(condG, true, entered)`; folding the guard
                // in keeps the flag false on paths where the whole switch is dead
                val enteredNext = freshTemp(SmtType.BOOL)
                emitPhi(mode, equality(enteredNext, iteTerm(condG, term.makeTrue(), entered)))
                entered = enteredNext
            }
            loopContext.removeLast()
        }
        // reset the switch-scoped break flag so it does not leak into the next
        // iteration of an enclosing unrolled loop (this switch node runs unchanged)
        val prevBrk = env[ExprTranslator.BREAK + s.switchId] ?: term.makeFalse()
        val brkFresh = freshVersion(ExprTranslator.BREAK + s.switchId, SmtType.BOOL)
        emitPhi(mode, equality(brkFresh, phiIt(g, term.makeFalse(), prevBrk)))
    }

    private fun execReturn(s: NfReturn, guard: SExpr, mode: Mode) {
        val g = effectiveGuard(guard, s)
        if (s.value != null && envTypes.containsKey(ExprTranslator.RESULT)) {
            // capture the previous value *before* freshVersion renames the env slot
            val prev = env[ExprTranslator.RESULT]
            // a `byte`/`short`/`char` value returned from an int-typed method is
            // converted (widened) to the declared return type; a value returned
            // from a narrow-typed method is truncated to it.
            val v = convertTo(atom(s.value, g, mode), envTypes[ExprTranslator.RESULT])
            val res = freshVersion(ExprTranslator.RESULT, envTypes[ExprTranslator.RESULT]!!)
            // `return` may be dead on some paths (an earlier return/abrupt exit already
            // happened, or an enclosing unrolled loop could not exit). Bind the new
            // version phi-style so those paths keep the previous value instead of
            // leaving the constant unconstrained (which would produce spurious
            // counterexamples for the postcondition); the phi is emitted as a hard
            // equality because `g` reappears inside the ite.
            emitPhi(mode, equality(res, phiIt(g, v, prev ?: res)))
        }
        val prevRet = env[ExprTranslator.RET]
        val ret = freshVersion(ExprTranslator.RET, SmtType.BOOL)
        emitPhi(mode, equality(ret, phiIt(g, term.makeTrue(), prevRet ?: ret)))
        // loop contract: a `return` escapes every enclosing loop, so the `\returns`
        // clause of each enclosing LOOP_CONTRACT loop must hold at the return point
        // (evaluated in the pre-return state — after `\result` is bound above).
        for (f in loopFrames) {
            if (f.strategy == LoopStrategy.LOOP_CONTRACT && f.returns.isNotEmpty()) {
                var clause = term.makeTrue()
                for (r in f.returns) clause = term.and(clause, translatorOf().tr(r))
                addObligation(
                    "returns-clause",
                    "loop returns clause ${describe(s.origin!!)}",
                    term.impl(g, clause),
                    mode, s.origin
                )
            }
        }
    }

    private fun locationKey(l: NfLocation): String = when (l) {
        is NfLocal -> localKey(l.key)
        is NfField -> l.key
        is NfArray -> localKey(l.key)
    }

    private fun locType(l: NfLocation): SmtType =
        envTypes[locationKey(l)] ?: SmtType.INT

    /**
     * Emits the framing shared by every SMT element store `arr[idx := vv]`: the
     * stored-into version [next] is bound to the store on live paths (phi-style,
     * so a dead guard keeps [arr] instead of an unconstrained constant), and a
     * store never makes the array reference null, never changes its length, and
     * never changes its reference identity.
     *
     * Aliases of [arr] are *not* framed here: [execAssign] does that afterwards
     * for every other live array key, while a fresh array built by an initializer
     * ([arrayInitializerValue]) cannot be aliased yet.
     */
    private fun emitElementStoreFrame(
        g: SExpr,
        arr: SExpr,
        next: SExpr,
        idx: SExpr,
        vv: SExpr,
        mode: Mode,
    ) {
        // phi-style store: on paths where the store does not execute (dead
        // guard, e.g. statements after a `break`), the array keeps its old
        // value instead of becoming a fresh unconstrained constant.
        emitPhi(mode, equality(next, phiIt(g, term.store(arr, idx, vv), arr)))
        // P4.2: an element store never makes the array reference null
        // (Java) — axiomatize the stored version non-null, otherwise the
        // SMT solver could conflate the `store(..)` application (a fresh
        // value) with the per-sort null-array constant and later derefs of
        // this SSA version could not discharge their nullchecks.
        emit(mode, g, nonNullArray(next))
        // frame the array length across the store: len(a[i := v]) == len(a).
        // Without this, a fresh version introduced by the store has an
        // unconstrained length and bounds checks on a read *afterwards*
        // can no longer be discharged from the `a.length` constraints.
        emit(mode, g, equality(arrayLengthOf(next), arrayLengthOf(arr)))
        // An element store does not change the array's *reference identity*;
        // preserving it keeps later frames and `==` comparisons sound.
        arrayRef(arr)?.let { refOld ->
            arrayRef(next)?.let { refNew ->
                emit(mode, g, equality(refNew, refOld))
            }
        }
    }

    /** Records a direct heap write for the `assignable` self-check (see
     *  [checkAssignable]). Skipped outside the verified body and inside an
     *  inlined callee: writes of called methods are out of scope. In recording
     *  mode (loop-invariant proof) the recording premise is part of the write's
     *  guard, so the write is only required on the represented iteration. */
    private fun recordHeapWrite(
        key: String,
        isArray: Boolean,
        index: SExpr?,
        s: NfAssign,
        guard: SExpr,
        mode: Mode,
    ) = recordHeapWriteAt(key, isArray, index, s.origin, guard, mode)

    private fun recordHeapWriteAt(
        key: String,
        isArray: Boolean,
        index: SExpr?,
        origin: Node?,
        guard: SExpr,
        mode: Mode,
    ) {
        if (!trackHeapWrites) return
        val g = if (mode is Mode.Record) term.and(mode.rec.premise, guard) else guard
        val fresh = if (isArray) {
            env[key]?.let { arrayRef(it) }?.let { ref ->
                allocatedArrayRefs.map { equality(ref, it) }.reduceOrNull { a, b -> term.or(a, b) }
            }
        } else {
            null
        }
        var mapped: String? = key
        for (i in heapKeyMappers.indices.reversed()) {
            mapped = mapped?.let(heapKeyMappers[i])
            if (mapped == null) return
        }
        heapWrites.add(HeapWrite(mapped!!, isArray, index, g, origin, fresh))
    }

    /** Records a callee-frame `\everything` write (default/no assignable clause):
     *  only a caller frame with `\everything` can cover it. */
    private fun recordEverythingWrite(origin: Node?, guard: SExpr, mode: Mode) {
        if (!trackHeapWrites) return
        val g = if (mode is Mode.Record) term.and(mode.rec.premise, guard) else guard
        heapWrites.add(HeapWrite("\\everything", false, null, g, origin, null, everything = true))
    }

    /** The heap-location key of a bare `NfLocal` write, or `null` when the local
     *  is an ordinary stack variable. Bare writes to an instance field of the
     *  enclosing type normalize to `this.f`; a bare static field keeps its name. */
    private fun heapLocalKey(key: String): String? =
        if (key.startsWith("this.") || isStaticFieldOfEnclosing(key)) key else null

    /**
     * Updates [arrayComponentTypes] for an assignment to an array-typed location.
     * Only a direct `new T[...]`/`new T[]{...}` allocation under a trivial guard
     * records a component type; every other write (unknown source, a different
     * allocation type, or a conditional write whose other path keeps the old array)
     * drops the entry. Element stores ([NfArray]) do not change the array's runtime
     * class and leave the entry untouched.
     */
    private fun updateArrayComponentKnowledge(l: NfLocation, rhs: Expression, guard: SExpr) {
        if (l is NfArray) return
        val key = locationKey(l)
        // A write through an arbitrary receiver (`o.f`) may alias another object or
        // be invalidated by a later `o = ...`: do not track those, and invalidate
        // every field entry rooted at the written reference.
        arrayComponentTypes.keys.removeAll { it.startsWith("$key.") }
        if (l is NfField && l.receiver != "this") {
            arrayComponentTypes.remove(key)
            return
        }
        if (guard !== term.makeTrue()) {
            arrayComponentTypes.remove(key)
            return
        }
        val component = arrayCreationComponent(rhs)
        if (component == null) {
            arrayComponentTypes.remove(key)
            return
        }
        val previous = arrayComponentTypes[key]
        if (previous == null || sameArrayComponentType(previous, component)) {
            arrayComponentTypes[key] = component
        } else {
            arrayComponentTypes.remove(key)
        }
    }

    /** The reference component type of a direct one-dimensional array allocation,
     *  or `null` for primitives, multi-dimensional creations and every other
     *  expression shape (including `new T[]{...}`'s initializer form). */
    private fun arrayCreationComponent(e: Expression): Type? = when (e) {
        is EnclosedExpr -> arrayCreationComponent(e.inner)

        is ArrayCreationExpr -> {
            val component = e.elementType
            if (e.levels.size > 1 || component.isPrimitiveType) {
                null
            } else if (tryResolve(component) is ResolvedReferenceType) {
                component
            } else {
                null
            }
        }

        else -> null
    }

    private fun sameArrayComponentType(a: Type, b: Type): Boolean {
        val ra = tryResolve(a)
        val rb = tryResolve(b)
        return if (ra is ResolvedReferenceType && rb is ResolvedReferenceType) {
            ra.qualifiedName == rb.qualifiedName
        } else {
            a.toString() == b.toString()
        }
    }

    /**
     * Emits the covariance check of an element store `a[i] = v`: when the array's
     * runtime component type is statically known (recorded by
     * [updateArrayComponentKnowledge]) and the value is not provably storable, the
     * runtime type test `instanceof(v, component)` becomes a falsifiable
     * `array-store` obligation. `null`, primitive elements, values whose static
     * type is assignable to the component type, and every store into an
     * `Object[]` are discharged statically and emit nothing. The residual gap is
     * an array whose runtime component type is unknown (parameter, field, callee
     * result, alias, loop-merged allocation): there we keep the old behavior and
     * emit no obligation.
     */
    private fun checkArrayStoreComponentType(
        arrayKey: String,
        value: SExpr,
        rhs: Expression,
        guard: SExpr,
        mode: Mode,
        s: NfAssign,
    ) {
        val component = arrayComponentTypes[arrayKey] ?: return
        if (isNullLiteral(rhs)) return
        val resolvedComponent = tryResolve(component) as? ResolvedReferenceType ?: return
        val componentName = try {
            resolvedComponent.qualifiedName
        } catch (e: Exception) {
            return
        }
        // Every reference value is storable into an Object[]; ordinary Object[] code
        // must not gain array-store obligations.
        if (componentName == "java.lang.Object") return
        val rhsType = try {
            rhs.calculateResolvedType()
        } catch (e: Exception) {
            value.javaType
        }
        val staticallyStorable = rhsType != null && try {
            resolvedComponent.isAssignableBy(rhsType)
        } catch (e: Exception) {
            false
        }
        if (staticallyStorable) return
        val matched = when {
            value.smtType === SmtType.JAVA_OBJECT -> value
            value.smtType is SmtType.Array -> arrayRef(value) ?: return
            else -> return
        }
        addObligation(
            "array-store",
            "store into array element ${describe(s.origin!!)}",
            term.impl(guard, typeMatchQualified(matched, componentName)),
            mode,
            s.origin,
        )
    }

    /** `null` under any number of parentheses/casts is storable into every
     *  reference-component array. */
    private fun isNullLiteral(e: Expression): Boolean = when (e) {
        is NullLiteralExpr -> true
        is EnclosedExpr -> isNullLiteral(e.inner)
        is CastExpr -> isNullLiteral(e.expression)
        else -> false
    }

    private fun execAssign(s: NfAssign, guard: SExpr, mode: Mode) {
        val g = effectiveGuard(guard, s)
        registerDeclaredLocal(s.target)
        // the stored value is shared by every target kind below (a scalar/object
        // field store and the flat per-path write must observe one translation of
        // the right-hand side — no duplicated side effects/obligations)
        // a JML `set` statement assigns a specification expression (`\seq_concat`,
        // `\seq_def`, ...): it has no runtime checks and is translated as one
        if (s.ghost) requireGhostTarget(s)
        // Java evaluates the store target (array reference and index, or object
        // receiver) before the right-hand side (JLS 15.26.1). Evaluate those parts
        // once here and reuse the same terms for the store and its checks.
        var preArrKey: String? = null
        var preArrType: SmtType? = null
        var preArr: SExpr? = null
        var preIdx: SExpr? = null
        var preRecv: SExpr? = null
        if (!s.ghost) {
            when (val t = s.target) {
                is NfArray -> {
                    val key = localKey(t.key)
                    val arrType = envTypes[key] ?: SmtType.Array(SmtType.INT, SmtType.INT)
                    val arr = env[key] ?: run {
                        val slot = freshVersion(key, arrType)
                        if (arrType is SmtType.Array) assumeLengthNonNeg(slot)
                        // First touch of an array-typed *receiver* field (e.g. `h.vals`):
                        // its current value is the field-selector read, not an
                        // unconstrained fresh array. Without this tie the flat slot and the
                        // selector term never meet — the store's index check (default-on
                        // since P3.3) cannot be discharged from a `requires h.vals.length
                        // >= n`, and the stored element ignores the previous contents.
                        val dot = key.lastIndexOf('.')
                        val recvName = if (dot > 0 && key.substring(0, dot) != "this") key.substring(0, dot) else null
                        if (recvName != null) {
                            val ra = env[recvName] ?: env["this.$recvName"]
                            if (ra != null && ra.smtType === SmtType.JAVA_OBJECT) {
                                val fname = key.substring(dot + 1)
                                val (jType, sType) = fieldSelectorType(ra, recvName, fname)
                                if (sType is SmtType.Array) {
                                    val fn = fieldSelector(fname, sType, jType, fieldDeclaringQualifier(ra, recvName, fname))
                                    emit(mode, g, equality(slot, term.list(jType, sType, term.symbol(fn), ra)))
                                }
                            }
                        }
                        slot
                    }
                    preArrKey = key
                    preArrType = arrType
                    preArr = arr
                    preIdx = promoteToModelInt(atom(t.index, g, mode))
                }

                is NfField -> {
                    if (t.receiver != "this") {
                        preRecv = env[t.receiver] ?: env["this.${t.receiver}"] ?: translateReceiver(s, t, g, mode)
                    }
                }

                else -> {}
            }
        }
        val v = if (s.ghost) translatorOf().tr(s.rhs) else atom(s.rhs, g, mode)
        if (!s.ghost) updateArrayComponentKnowledge(s.target, s.rhs, g)
        when (val t = s.target) {
            is NfArray -> {
                val key = preArrKey!!
                val arrType = preArrType!!
                val arr = preArr!!
                // Java stores wrap the value to the element type: `((_ extract 7 0) v)`
                // for a byte[] element that was computed at promoted int width.
                // An array-of-arrays element (`int[][] a; a[0] = (int[]) o`) is
                // itself an array location, so it needs the same sort guard.
                val elementSmtType = (arrType as? SmtType.Array)?.to
                requireArraySortedArrayStore(elementSmtType, v, s.origin, s.rhs)
                val vv = convertTo(v, elementSmtType)
                val idx = preIdx!!
                recordHeapWrite(key, isArray = true, index = idx, s = s, guard = g, mode = mode)
                // P4.2: arrays are ordinary (nullable) references — storing an
                // element dereferences the array, so the base must be non-null.
                // `non_null`-declared locations skip the check (their deref safety
                // is the caller's/invariant's promise, asserted at entry).
                val isNonNullLoc = key in nonNullArrayLocs || "this.$key" in nonNullArrayLocs
                if (options.checkNull && !isNonNullLoc) {
                    addObligation(
                        "nullcheck", "dereference ${describe(s.origin!!)}",
                        term.impl(g, nonNullArray(arr)), mode, s.origin
                    )
                }
                // P4.2: object-array elements are non-null by default (JML element
                // nullability; `/*@ nonnullelements @*/` states the default
                // explicitly). Storing a possibly-null reference is therefore
                // rejected unless the value is provably non-null.
                if (options.checkNull && (arrType as? SmtType.Array)?.to === SmtType.JAVA_OBJECT) {
                    addObligation(
                        "nullcheck", "store non-null element ${describe(s.origin!!)}",
                        term.impl(g, term.nonNull(v)), mode, s.origin
                    )
                }
                // Java covariant array store: when the runtime component type of the
                // array is statically known from a direct allocation, a value that is
                // not provably storable makes the store throw `ArrayStoreException`.
                checkArrayStoreComponentType(key, v, s.rhs, g, mode, s)
                if (options.checkIndex) {
                    addObligation(
                        "array-store",
                        "array store bound ${describe(s.origin!!)}",
                        term.impl(
                            g,
                            term.and(
                                term.greaterOrEquals(idx, zeroLike(idx), true),
                                term.lessThan(idx, arrayLengthOf(arr))
                            )
                        ),
                        mode,
                        s.origin
                    )
                }
                val next = freshVersion(key, arrType, arr.javaType)
                emitElementStoreFrame(g, arr, next, idx, vv, mode)
                // The store to `arr` must be visible through every other live array
                // value that provably denotes the same array (reference identity
                // equal). Each other array key is bumped to `ite(refEq, store, old)`,
                // framing by identity so distinct arrays stay untouched and the
                // alias decision is left to the solver. This is what makes
                // `b2 = a; a[i] = v; b2[i] == v` and the "last write wins when the
                // references are equal" pattern provable.
                val arrayKeys = env.keys.filter {
                    it != key && !isFieldMapKey(it) && env[it]?.smtType is SmtType.Array
                }
                for (k in arrayKeys) {
                    val kOld = env[k] ?: continue
                    val kArr = kOld.smtType as? SmtType.Array ?: continue
                    // Java forbids two arrays of *different* element types sharing an
                    // identity, and the frame below stores `vv` into the alias — two
                    // array sorts in one query (e.g. `Box[]` and `int[]`) must not
                    // cross-frame, or the store term is ill-sorted. Frame only the
                    // same-sort aliases (identical `from`/`to` arrays).
                    if (kArr.toString() != arrType.toString()) continue
                    val refK = arrayRef(kOld) ?: continue
                    val refA = arrayRef(arr) ?: continue
                    val refEq = equality(refK, refA)
                    val kNext = freshVersion(k, kArr, kOld.javaType)
                    emitPhi(
                        mode,
                        equality(kNext, phiIt(g, iteTerm(refEq, term.store(kOld, idx, vv), kOld), kOld))
                    )
                    emit(mode, g, equality(arrayLengthOf(kNext), arrayLengthOf(kOld)))
                    // P4.2: when the identity match makes this frame an element
                    // store (a fresh `store(..)` application), the framed version is
                    // non-null — mirroring the main store's non-null axiom so later
                    // derefs of aliased arrays discharge their nullchecks.
                    emit(mode, g, term.impl(refEq, nonNullArray(kNext)))
                    arrayRef(kNext)?.let { newRef -> emit(mode, g, equality(newRef, refK)) }
                }
            }

            is NfField -> {
                val fieldName = t.key.substringAfterLast('.')
                recordHeapWrite(t.key, isArray = false, index = null, s = s, guard = g, mode = mode)
                // The receiver of a store must be resolved exactly like the receiver
                // of the matching read (which goes through the expression translator):
                // a receiver that is not an environment key (`pts[0]`, `a.b`) is
                // translated here instead of dropping the write. Translating it also
                // emits the receiver's own obligations (e.g. the nullcheck on `a.b`).
                val recvTerm = if (t.receiver != "this") {
                    preRecv
                } else {
                    env["this"]
                }
                // identity-keyed map store for scalar/object fields of receivers
                // that resolve to an environment term (parameters, locals, or
                // `this.<field>` objects). `this`-receiver writes update the map as
                // well so object aliases of the enclosing instance (and inlined /
                // contracted callee receivers) observe the write. An array-typed
                // `this.<field>` write keeps the flat per-path model; a non-`this`
                // array-typed field has no flat path, and a receiver that is not an
                // object value is rejected below.
                var arrayFieldStore = false
                if (recvTerm != null && recvTerm.smtType === SmtType.JAVA_OBJECT) {
                    val sType = fieldSelectorType(recvTerm, if (t.receiver == "this") "this" else t.receiver, fieldName).second
                    if (sType is SmtType.Array) {
                        arrayFieldStore = true
                    } else if (!(t.receiver == "this" && fieldName in ghostFieldSorts)) {
                        fieldMapStore(fieldName, sType, recvTerm, convertTo(v, sType), g, mode)
                    }
                } else if (t.receiver != "this") {
                    // a receiver that cannot be translated to an object term would
                    // silently lose the write: fail loudly instead
                    throw UnsupportedFeatureException(
                        "assignment to `${t.key}`: the receiver `${t.receiver}` is not an object value " +
                            "(the heap write cannot be modeled)",
                        s.origin?.range?.orElse(null)
                    )
                }
                if (t.receiver != "this") {
                    // An array-typed field of a non-`this` receiver keeps its value
                    // in the per-receiver array slot `receiver.field` (the read
                    // path's versioned slot); scalar/object fields live in the field map.
                    if (arrayFieldStore) flatWrite(s, t, g, mode, v)
                    return
                }
                // `this`-receiver writes also keep the historical flat per-path slot
                flatWrite(s, t, g, mode, v)
                return
            }

            else -> {
                val key = locationKey(t)
                // Bare writes to a field of the enclosing instance (`counter = 0`
                // normalizes to NfLocal but resolves to `this.counter`) update the
                // identity-keyed map too, so aliases of `this` observe the write
                // exactly like an explicit `this.f = v`.
                if (t is NfLocal && key.startsWith("this.")) {
                    val recv = env["this"]
                    if (recv != null && recv.smtType === SmtType.JAVA_OBJECT) {
                        val fieldName = key.substringAfterLast('.')
                        val sType = fieldSelectorType(recv, "this", fieldName).second
                        if (sType !is SmtType.Array && fieldName !in ghostFieldSorts) {
                            fieldMapStore(fieldName, sType, recv, convertTo(v, sType), g, mode)
                        }
                    }
                }
                if (t is NfLocal) {
                    heapLocalKey(key)?.let { recordHeapWrite(it, isArray = false, index = null, s = s, guard = g, mode = mode) }
                }
                flatWrite(s, t, g, mode, v)
            }
        }
    }

    /** JML `set` assigns ghost variables only (JML reference manual, 12.2); the
     *  VCG models ghost fields of the enclosing type. A `set` on a Java variable
     *  would change program state that the code does not, so it is rejected. */
    private fun requireGhostTarget(s: NfAssign) {
        val name = s.target.key.substringAfterLast('.')
        val isGhostField = locationKey(s.target).startsWith("this.") && name in ghostFieldSorts
        if (!isGhostField) {
            throw UnsupportedFeatureException(
                "unsupported: JML `set` on `$name`, which is not a ghost field of the enclosing " +
                    "type (`set` may only assign ghost variables; ghost locals are not modeled)",
                s.origin?.range?.orElse(null)
            )
        }
    }

    /**
     * Translates the receiver expression of a field store whose textual receiver is
     * not an environment key (`pts[0].x = v`, `a.b.c = v`) exactly like the matching
     * read does, so the store lands in the identity-keyed field map the read selects
     * from. Evaluating the receiver emits its own obligations (e.g. the nullcheck on
     * `a.b`) under the current guard, which is correct: Java evaluates the receiver.
     *
     * A receiver that cannot be translated aborts generation instead of silently
     * dropping the write; a receiver that is not a value at all (`C.f = v`, a static
     * field through a class qualifier, or `super.f = v`) is rejected as unmodeled.
     */
    private fun translateReceiver(s: NfAssign, t: NfField, guard: SExpr, mode: Mode): SExpr {
        val expr = t.receiverExpr
            ?: throw UnsupportedFeatureException(
                "assignment to `${t.key}`: the receiver `${t.receiver}` has no expression " +
                    "(the heap write cannot be modeled)",
                s.origin?.range?.orElse(null)
            )
        val isValue = try {
            expr.calculateResolvedType()
            true
        } catch (e: Exception) {
            false
        }
        // `super` resolves to a type, so it would otherwise reach the translator and
        // fail with an opaque "cannot be translated (null)"; name the qualifier.
        if (!isValue || expr is SuperExpr) {
            throw UnsupportedFeatureException(
                "assignment to `${t.key}`: the receiver `${t.receiver}` is not a value " +
                    "(${receiverShape(expr)})",
                expr.range.orElse(null)
            )
        }
        return try {
            atom(expr, guard, mode)
        } catch (e: UnsupportedFeatureException) {
            throw e
        } catch (e: Exception) {
            throw UnsupportedFeatureException(
                "assignment to `${t.key}`: the receiver `${t.receiver}` cannot be translated " +
                    "(${e.message})",
                expr.range.orElse(null),
                e
            )
        }
    }

    /** A description of why a field-store [receiver] is not a value expression. */
    private fun receiverShape(receiver: Expression): String = when (receiver) {
        is SuperExpr -> "a `super` qualifier does not denote a value"

        is NameExpr ->
            "a static field through a type qualifier (`${receiver.nameAsString}.f`) is not modeled"

        is ClassExpr -> "a class literal does not denote the instance to write"

        else -> "`$receiver` (${receiver.javaClass.simpleName}) does not denote a value"
    }

    /** The historical flat per-path SSA write for locals and `this`-receiver fields. */
    private fun flatWrite(s: NfAssign, t: NfLocation, g: SExpr, mode: Mode, v: SExpr) {
        val key = locationKey(t)
        // A synthetic typeless local that captures an array (the `foreach` operand
        // `$arrN`) takes the array's sort and Java type from the captured value.
        val capturesArray =
            t is NfLocal && t.declaredType == null && !envTypes.containsKey(key) &&
                !key.startsWith("this.") && v.smtType is SmtType.Array
        val local = t as? NfLocal
        val declaredJType =
            local?.declaredType?.let { dt -> tryResolve(dt) }
                ?: local?.inferredType
                ?: (if (capturesArray) v.javaType else null)
        val type = when (t) {
            // A bare write of an inherited field normalizes to an `NfLocal` without a
            // declared type; the hierarchy supplies the sort (it is not in envTypes,
            // which only holds the enclosing type's own fields).
            is NfLocal -> {
                val resolvedDeclared = t.declaredType?.let { dt -> tryResolve(dt) }
                when {
                    resolvedDeclared != null -> safeType(resolvedDeclared)
                    t.inferredType != null -> safeType(t.inferredType)
                    t.declaredType != null -> safeType(null)
                    key.startsWith("this.") -> enclosingFieldSmtType(key.removePrefix("this.")) ?: safeType(null)
                    capturesArray -> v.smtType ?: safeType(null)
                    else -> locType(t)
                }
            }

            is NfField -> fieldWriteType(t, key)

            else -> locType(t)
        }
        // a local of a narrow primitive type (`byte b = 127 + 1`) truncates the
        // promoted right-hand side to its declared width (Java wrap-around).
        // P4.2: `null` is the U-sorted reference constant; an array-typed location
        // needs the per-sort null-array value instead, so the non-null obligation
        // below is a real (falsifiable) `!= $null_array_<sort>` and the SSA
        // equality is well-sorted.
        val vv = if (type is SmtType.Array && (v as? SAtom)?.value == "null") {
            nullArrayValue(type)
        } else {
            requireArraySortedArrayStore(type, v, s.origin, s.rhs)
            convertTo(v, type)
        }
        // P4.2: a `non_null`-declared array location never holds null — every
        // stored value must be provably non-null (the entry assumption covers
        // parameters/fields; this obligation covers locals and reassignments).
        if (options.checkNull && type is SmtType.Array && key in nonNullArrayLocs) {
            addObligation(
                "nullcheck", "store non-null into $key ${describe(s.origin!!)}",
                term.impl(g, nonNullArray(vv)), mode, s.origin
            )
        }
        val prev = env[key]
        // the local keeps its resolved declared type as meta-information on the
        // SExpr: receiver-bound views (contract calls on `o.m()` with `o` a local,
        // invariant folding) consult `receiver.javaType` to expose `o`'s fields
        val next = freshVersion(key, type, declaredJType)
        // phi-style assignment: when the guard is false (dead path — e.g.
        // statements after a `break`/`continue`/`return`) the variable keeps
        // its previous value. Without this, `next` is an unconstrained fresh
        // constant that leaks into loop merges and postconditions.
        if (prev != null) {
            emitPhi(mode, equality(next, phiIt(g, vv, prev)))
        } else {
            emit(mode, g, equality(next, vv))
        }
        // copying an array reference (`y = x`) copies the identity too:
        // reads and writes through `y` afterwards alias `x`.
        val rn = arrayRef(next)
        val rv = arrayRef(vv)
        if (rn != null && rv != null) emit(mode, g, equality(rn, rv))
    }

    private fun tryResolve(t: com.github.javaparser.ast.type.Type): ResolvedType? = try {
        t.resolve()
    } catch (e: Exception) {
        null
    }

    /**
     * Implicit call-argument conversion (JLS 5.3): the translated argument is
     * converted to the declared parameter type — the bit-vector width or the
     * IEEE-754 sort — so `m(1)` binds a `double` parameter to `1.0`, not to an
     * integer-sorted term.
     */
    private fun convertArgument(arg: SExpr, jType: ResolvedType?): SExpr =
        if (jType == null) arg else convertTo(arg, safeType(jType))

    private fun execIf(s: NfIf, guard: SExpr, mode: Mode) {
        val g = effectiveGuard(guard, s)
        val c = atom(s.cond, g, mode)
        val snapshot = LinkedHashMap(env)
        val declaredBefore = HashSet(declaredLocals)
        val typesBefore = HashMap(envTypes)
        val javaBefore = HashMap(envJavaTypes)

        val thenDeclared = declaredLocalNames(s.thenStmts)
        exec(s.thenStmts, term.and(g, c), mode)
        val thenEnv = LinkedHashMap(env)
        dropLocalKeys(thenDeclared, thenEnv, typesBefore, javaBefore)
        declaredLocals.clear()
        declaredLocals.addAll(declaredBefore)

        val elseDeclared = declaredLocalNames(s.elseStmts)
        env = LinkedHashMap(snapshot)
        exec(s.elseStmts, term.and(g, term.not(c)), mode)
        val elseEnv = LinkedHashMap(env)
        dropLocalKeys(elseDeclared, elseEnv, typesBefore, javaBefore)
        declaredLocals.clear()
        declaredLocals.addAll(declaredBefore)
        env = LinkedHashMap(snapshot)

        // merge with ite-phis; locals declared inside either branch are out of
        // scope after the if and were dropped above
        for (key in thenEnv.keys.union(elseEnv.keys)) {
            val base = fieldMapBase[key]
            // abrupt-completion flags introduced inside a branch default to false
            val implicitPre = if (
                key == ExprTranslator.RET ||
                key.startsWith(ExprTranslator.BREAK) ||
                key.startsWith(ExprTranslator.CONTINUE)
            ) {
                term.makeFalse()
            } else {
                null
            }
            val pre = snapshot[key] ?: base ?: implicitPre
            val tv0 = thenEnv[key]
            val ev0 = elseEnv[key]
            if (tv0 == null && ev0 == null) continue
            // a key introduced in only one branch has the pre-state (or its base
            // heap map) on the other branch; it must not be adopted unguarded
            val tv = tv0 ?: pre
            val ev = ev0 ?: pre
            if (tv == null || ev == null) continue
            if (tv == ev) continue
            val type = envTypes[key] ?: SmtType.INT
            val phi = freshVersionFor(key, type)
            // phi-style merge: `phi = ite(g, ite(c, tv, ev), pre)`. The if-guard
            // `g` is folded into the binding so a dead branch (guard false — e.g.
            // a `continue`/`break`/`return` earlier in an unrolled loop body)
            // keeps the pre-if value instead of leaving `phi` unconstrained;
            // an unconstrained phi referenced by loop-exit conditions and the
            // post-loop merge lets the solver invent values for it (spurious
            // counterexamples for loops combining continue/break/return).
            val preValue = pre ?: ev
            emitPhi(mode, equality(phi, phiIt(g, iteTerm(c, tv, ev), preValue)))
            env[key] = phi
            // alias frames must survive a phi: the merged array's reference
            // identity is whichever branch was taken.
            val rp = arrayRef(phi)
            val rt = arrayRef(tv)
            val re = arrayRef(ev)
            val rpre = arrayRef(preValue)
            if (rp != null && rt != null && re != null && rpre != null) {
                emitPhi(mode, equality(rp, phiIt(g, iteTerm(c, rt, re), rpre)))
            }
        }
    }
    //endregion

    //region loops
    private fun execLoop(s: NfLoop, guard: SExpr, mode: Mode) {
        val annotated = loopClauses(s.loopNode, LOOP_INVARIANTS).isNotEmpty()
        val strategy =
            if (annotated && s.loopNode !in options.loopStrategies) {
                // an annotated loop is abstracted by default; abrupt clauses indicate a loop contract
                if (loopClauses(s.loopNode, BREAKS + CONTINUES + RETURNS).isNotEmpty()) {
                    LoopStrategy.LOOP_CONTRACT
                } else {
                    LoopStrategy.INVARIANT
                }
            } else {
                options.loopStrategy(s.loopNode)
            }
        val loopId = s.loopId
        val frame = LoopFrame(
            loopId, strategy,
            loopClauses(s.loopNode, LOOP_INVARIANTS),
            if (strategy == LoopStrategy.LOOP_CONTRACT) loopClauses(s.loopNode, BREAKS) else emptyList(),
            if (strategy == LoopStrategy.LOOP_CONTRACT) loopClauses(s.loopNode, CONTINUES) else emptyList(),
            if (strategy == LoopStrategy.LOOP_CONTRACT) loopClauses(s.loopNode, RETURNS) else emptyList(),
            indexVar = s.indexVar,
            hasUpdate = s.updateCount > 0
        )
        loopFrames.addLast(frame)
        val g0 = effectiveGuard(guard, s)
        // A loop statement re-executed by an enclosing unrolled loop (or a second
        // inlining of the same body) must not inherit the break/continue flags of its
        // previous execution: a stale `$break` would make the loop dead on entry.
        resetFlag(ExprTranslator.BREAK + loopId, g0, mode)
        resetFlag(ExprTranslator.CONTINUE + loopId, g0, mode)
        var loopGuard = guard
        var prologueBreak: SExpr? = null
        var afterPrologue: Map<String, SExpr> = emptyMap()
        if (s.prologue.isNotEmpty()) {
            // first iteration of a `do` loop: `break`/`continue` target this loop
            loopContext.addLast(loopId to false)
            execScoped(s.prologue, g0, mode, includeExisting = false)
            loopContext.removeLast()
            // `continue` in the first iteration proceeds to the condition
            resetFlag(ExprTranslator.CONTINUE + loopId, g0, mode)
            val brk = flag(ExprTranslator.BREAK + loopId)
            if (!(brk is SAtom && brk.value == "false")) {
                // `break` in the first iteration skips the loop entirely
                prologueBreak = brk
                afterPrologue = LinkedHashMap(env)
                loopGuard = term.and(guard, term.not(brk))
            }
        }
        when (strategy) {
            LoopStrategy.UNROLL -> unrollLoop(s, loopGuard, mode, options.unrollDepth(s.loopNode), loopId)

            LoopStrategy.INVARIANT, LoopStrategy.LOOP_CONTRACT ->
                invariantLoop(s, loopGuard, mode, loopId, strategy)
        }
        loopFrames.removeLast()
        if (prologueBreak != null) {
            // merge the "left by a break in the first iteration" state
            val broke = term.and(g0, prologueBreak)
            for (key in afterPrologue.keys.union(env.keys)) {
                val bv = afterPrologue[key] ?: continue
                val lv = env[key] ?: continue
                if (bv == lv) continue
                val type = envTypes[key] ?: continue
                val phi = freshVersionFor(key, type)
                emitPhi(mode, equality(phi, iteTerm(broke, bv, lv)))
                val rp = arrayRef(phi)
                val rb = arrayRef(bv)
                val rl = arrayRef(lv)
                if (rp != null && rb != null && rl != null) emitPhi(mode, equality(rp, iteTerm(broke, rb, rl)))
            }
            exitGuards[loopId] = term.or(exitGuards[loopId] ?: loopGuard, broke)
        }
    }

    /** Clears the completion flag [key] on live paths ([guard]); no-op while unset. */
    private fun resetFlag(key: String, guard: SExpr, mode: Mode) {
        val prev = env[key] ?: return
        if (prev is SAtom && prev.value == "false") return
        val f = freshVersion(key, SmtType.BOOL)
        emitPhi(mode, equality(f, phiIt(guard, term.makeFalse(), prev)))
    }

    /**
     * Executes one iteration of [s]'s body. A `continue` skips the rest of the
     * body but not the update part of a `for`/`foreach` loop (JLS 14.14.1.2), so
     * the loop's continue flag is cleared before the [NfLoop.updateCount] trailing
     * update statements run.
     */
    private fun execLoopBody(s: NfLoop, guard: SExpr, mode: Mode) {
        if (s.updateCount == 0) {
            execScoped(s.body, guard, mode, includeExisting = false)
            return
        }
        val split = s.body.size - s.updateCount
        execScoped(s.body.subList(0, split), guard, mode, includeExisting = false)
        resetFlag(ExprTranslator.CONTINUE + s.loopId, guard, mode)
        exec(s.body.subList(split, s.body.size), guard, mode)
    }

    private fun unrollLoop(s: NfLoop, guard: SExpr, mode: Mode, depth: Int, loopId: Int) {
        loopContext.addLast(loopId to false)
        val entryGuard = effectiveGuard(guard, s)
        if (syntacticallyFalse(entryGuard)) {
            // an unreachable loop must leave the state (including flags) untouched
            loopContext.removeLast()
            exitGuards[loopId] = entryGuard
            return
        }
        val preLoop = LinkedHashMap(env)
        val conditionCalls = conditionCallsOf(s)
        var sawExc = env[ExprTranslator.EXC]?.let { !isFalseTerm(it) } ?: false
        // `prefix` is the path condition under which iteration i is entered.
        // Each exit point records its disjunct and the variable values at that point.
        var prefix = entryGuard
        data class Exit(val cond: SExpr, val values: Map<String, SExpr>)
        val exits = mutableListOf<Exit>()
        for (i in 0 until depth) {
            if (!syntacticallyFalse(prefix)) exec(s.condPrefix, prefix, mode)
            val c = if (syntacticallyFalse(prefix)) term.makeFalse() else atom(s.cond, prefix, mode)
            val condExc = env[ExprTranslator.EXC]
            val snapshot = LinkedHashMap(env)
            if (condExc != null && !isFalseTerm(condExc)) {
                sawExc = true
                // an exception raised while evaluating the condition leaves the loop
                exits.add(Exit(term.and(prefix, condExc), snapshot))
            }
            execLoopBody(s, term.and(prefix, c), mode)
            val postBody = LinkedHashMap(env)
            val brkInBody = env[ExprTranslator.BREAK + loopId]
            // leave the loop: condition false (values = pre-iteration), or break (post-body values)
            exits.add(Exit(term.and(prefix, term.not(c)), snapshot))
            if (brkInBody != null) exits.add(Exit(term.and(prefix, c, brkInBody), postBody))
            // leave the loop via `return`: the post-body values already carry the
            // returned RESULT/RET, so record them as an exit — without this, the
            // post-loop result merge has no condition selecting the returned value
            // and the postcondition becomes unconstrained on return paths.
            val retInBody = env[ExprTranslator.RET]
            if (retInBody != null) exits.add(Exit(term.and(prefix, c, retInBody), postBody))
            // leave the loop via an uncaught exception: only normal iterations enter
            // the next copy of the loop body
            val excInBody = env[ExprTranslator.EXC]
            if (excInBody != null && !isFalseTerm(excInBody)) {
                sawExc = true
                exits.add(Exit(term.and(prefix, c, excInBody), postBody))
            }
            // merge the taken/not-taken paths with ite-phis (needed for later iterations)
            for (key in snapshot.keys.union(env.keys)) {
                val bv = env[key]
                val sv = snapshot[key]
                if (bv != sv && bv != null && sv != null) {
                    val type = envTypes[key] ?: SmtType.INT
                    val phi = freshVersionFor(key, type)
                    // phi-style merge: `phi = ite(prefix, ite(c, bv, sv), sv)`. The
                    // iteration-entry guard is folded in so that a dead iteration
                    // (loop already exited via break/return earlier) keeps the
                    // pre-iteration value instead of leaving `phi` as an unconstrained
                    // constant that the exit-merge chain could later select.
                    emitPhi(mode, equality(phi, iteTerm(prefix, iteTerm(c, bv, sv), sv)))
                    env[key] = phi
                }
            }
            // reset continue flag of this loop for the next iteration
            val prevCont = env[ExprTranslator.CONTINUE + loopId] ?: term.makeFalse()
            val cont = freshVersion(ExprTranslator.CONTINUE + loopId, SmtType.BOOL)
            // phi-style reset: `cont = ite(and(prefix, c), false, prevCont)`. Without
            // folding the guard in, `cont` is an unconstrained fresh constant on paths
            // where the iteration is not entered (loop already exited), and the enclosed
            // statements of later iterations would be spuriously gated by `not cont`.
            emitPhi(mode, equality(cont, iteTerm(term.and(prefix, c), term.makeFalse(), prevCont)))
            // enter the next iteration only if this one was completed normally and
            // did not throw
            val prefixTerms = mutableListOf(
                prefix, c,
                term.not(flag(ExprTranslator.BREAK + loopId)),
                term.not(flag(ExprTranslator.RET))
            )
            val excAfter = flag(ExprTranslator.EXC)
            if (!isFalseTerm(excAfter)) prefixTerms.add(term.not(excAfter))
            prefix = term.and(prefixTerms)
        }
        // bounded semantics: the loop left after `depth` iterations
        if (!syntacticallyFalse(prefix)) exec(s.condPrefix, prefix, mode)
        val cN = if (syntacticallyFalse(prefix)) term.makeFalse() else atom(s.cond, prefix, mode)
        val cNExc = env[ExprTranslator.EXC]
        val afterCond = LinkedHashMap(env)
        if (cNExc != null && !isFalseTerm(cNExc)) {
            sawExc = true
            exits.add(Exit(term.and(prefix, cNExc), afterCond))
        }
        if (options.checkUnwinding) {
            // Unwinding assertion: a path still inside the loop after `depth`
            // iterations is not modelled. Without this obligation such paths simply
            // vanish (their continuation guard is false), and every later check —
            // the postcondition included — holds vacuously on them.
            addObligation(
                "loop-unwinding",
                "loop fully unrolled after $depth iterations ${describe(s.loopNode)}",
                term.impl(term.and(prefix, term.not(flag(ExprTranslator.EXC))), term.not(cN)),
                mode,
                s.loopNode
            )
        }
        val afterLoop = LinkedHashMap(afterCond)
        exits.add(Exit(term.and(prefix, term.not(cN)), afterLoop))
        val brkFinal = env[ExprTranslator.BREAK + loopId]
        if (brkFinal != null) exits.add(Exit(term.and(prefix, brkFinal), afterLoop))
        loopContext.removeLast()

        // final value of every modified location: ite-chain over the exit points
        val modified = modifiedLocationsForLoop(s) + ExprTranslator.RET + ExprTranslator.RESULT +
            (ExprTranslator.BREAK + loopId) + (ExprTranslator.CONTINUE + loopId) +
            (if (sawExc) setOf(ExprTranslator.EXC, ExprTranslator.EXCVAL) else emptySet())
        for (key in modified) {
            val type = envTypes[key] ?: continue
            var acc: SExpr? = null
            // locations declared inside the loop body (e.g. `int mid = ...`) are absent
            // from pre-entry and early-exit snapshots; on those paths the value is
            // undefined, so fall back to an unconstrained constant of the right sort
            // (a boolean literal would be a sort mismatch for non-BOOL locations).
            var undef: SExpr? = null
            for (j in exits.indices.reversed()) {
                val e = exits[j]
                val v = e.values[key] ?: preLoop[key] ?: fieldMapBase[key] ?: undef ?: run {
                    val name = "\$undef_${++uid}"
                    if (isFieldMapKey(key) && type is SmtType.Array) {
                        query.addCommand(term.command("declare-const", term.symbol(name), fieldMapSort(type.to)))
                    } else if (type === SmtType.JAVA_OBJECT) {
                        query.addCommand(term.command("declare-const", term.symbol(name), term.symbol("U")))
                    } else {
                        query.declareConst(name, type)
                    }
                    term.variable(type, envJavaTypes[key], name).also { undef = it }
                }
                acc = if (acc == null) v else iteTerm(e.cond, v, acc)
            }
            if (acc != null) {
                val fin = freshVersionFor(key, type)
                if (triviallyTrue(entryGuard)) {
                    emitPhi(mode, equality(fin, acc))
                } else {
                    // a dead loop (false entry guard) keeps the pre-loop value;
                    // merging via ite preserves it instead of leaving `fin` free
                    val preValue = preLoop[key] ?: fieldMapBase[key] ?: acc
                    emitPhi(mode, equality(fin, iteTerm(entryGuard, acc, preValue)))
                }
            }
        }

        // the exit condition (disjunction of the exit points) guards subsequent statements
        var exitCond = term.makeFalse()
        for (e in exits) exitCond = term.or(exitCond, e.cond)
        exitGuards[loopId] = term.and(entryGuard, exitCond)
    }

    /** Exit conditions collected per loop; used to extend the guard after a loop. */
    private val exitGuards = HashMap<Int, SExpr>()

    /**
     * Active environment for translating a `foreach` loop's contract clauses:
     * binds the KeY `\index` keyword to the current value of the desugared
     * `$idxN` index variable in [active]. Ordinary loops (no [NfLoop.indexVar])
     * just pass [active] through unchanged.
     */
    private fun loopClauseEnv(active: Map<String, SExpr>, s: NfLoop): Map<String, SExpr> {
        val idx = s.indexVar ?: return active
        val cur = active[idx] ?: return active
        if (active["\\index"] === cur) return active
        return LinkedHashMap(active).also { it["\\index"] = cur }
    }

    /** Variant of [loopClauseEnv] for a [LoopFrame] (break/continue clause sites). */
    private fun loopClauseEnv(active: Map<String, SExpr>, f: LoopFrame): Map<String, SExpr> {
        val idx = f.indexVar ?: return active
        val cur = active[idx] ?: return active
        if (active["\\index"] === cur) return active
        return LinkedHashMap(active).also { it["\\index"] = cur }
    }

    private fun invariantLoop(s: NfLoop, guard: SExpr, mode: Mode, loopId: Int, strategy: LoopStrategy) {
        val invariants = loopClauses(s.loopNode, LOOP_INVARIANTS)
        val variants = loopClauses(s.loopNode, LOOP_VARIANTS)
        val breaks = if (strategy == LoopStrategy.LOOP_CONTRACT) loopClauses(s.loopNode, BREAKS) else emptyList()
        val continues = if (strategy == LoopStrategy.LOOP_CONTRACT) loopClauses(s.loopNode, CONTINUES) else emptyList()
        if (invariants.isEmpty()) {
            throw IllegalArgumentException(
                "Loop ${describe(s.loopNode)} shall be verified with an invariant, but has none. " +
                    "Use ${LoopStrategy.UNROLL} instead."
            )
        }
        val g = effectiveGuard(guard, s)
        if (syntacticallyFalse(g)) {
            // an unreachable loop must not constrain or change the state
            exitGuards[loopId] = g
            return
        }

        // (1) invariant established on entry
        var inv = term.makeTrue()
        for (e in invariants) inv = term.and(inv, translatorOf(envOverride = loopClauseEnv(env, s)).tr(e))
        addObligation(
            "loop-invariant-init",
            "loop invariant initially valid ${describe(s.loopNode)}",
            term.impl(g, inv),
            mode
        )

        // (2) one arbitrary iteration preserves the invariant (and decreases the variant)
        val snapshot = LinkedHashMap(env)
        val havocEnv = LinkedHashMap(env)
        val conditionCalls = conditionCallsOf(s)
        val mayReturn = bodyMayReturn(s.body)
        val modified = modifiedLocationsForLoop(s) + ExprTranslator.RET +
            (ExprTranslator.BREAK + loopId) + (ExprTranslator.CONTINUE + loopId) +
            (if (mayReturn) setOf(ExprTranslator.RESULT) else emptySet())
        // An abstracted loop whose body *may throw* (`throw`, or a call that can raise)
        // can exit exceptionally, so its exceptional exit must survive the loop:
        // `$exc`/`$excval` are then modified slots of the *continuation* state. A loop
        // whose body cannot throw keeps the unchanged continuation state: an
        // unconditional havoc would add a free `$exc` boolean to every abstracted
        // loop's continuation (every later obligation's guard and the postcondition
        // antecedent), which hardens the query's quantified preamble for the solver
        // without any semantic gain. They are never havocked for the abstract
        // iteration entry: that iteration starts on a path that has not thrown, and an
        // arbitrary entry flag would make every body statement conditional for nothing.
        val mayThrow = bodyMayThrow(s.body) || exprMayThrow(s.cond) || bodyMayThrow(s.condPrefix)
        val elementOnly = elementOnlyArrayKeys(s.body, conditionCalls)
        val continued =
            if (mayThrow) modified + ExprTranslator.EXC + ExprTranslator.EXCVAL else modified
        // the arbitrary iteration starts from havoced array locations: any component
        // type known before the loop no longer applies to them
        for (key in modified) arrayComponentTypes.remove(key)
        for (key in modified) {
            if (envTypes.containsKey(key)) {
                if (
                    key == ExprTranslator.RET ||
                    key == ExprTranslator.BREAK + loopId ||
                    key == ExprTranslator.CONTINUE + loopId
                ) {
                    // an arbitrary iteration starts at the loop head: no abrupt
                    // completion flag is set on entry
                    havocEnv[key] = term.makeFalse()
                    continue
                }
                val type = envTypes[key]!!
                val name = "\$havoc_${++uid}"
                if (isFieldMapKey(key) && type is SmtType.Array) {
                    query.addCommand(term.command("declare-const", term.symbol(name), fieldMapSort(type.to)))
                } else if (type === SmtType.JAVA_OBJECT) {
                    query.addCommand(term.command("declare-const", term.symbol(name), term.symbol("U")))
                } else {
                    query.declareConst(name, type)
                }
                havocEnv[key] = term.variable(type, envJavaTypes[key], name)
                if (type is SmtType.Array) assumeLengthNonNeg(havocEnv[key]!!)
                if (key in elementOnly) env[key]?.let { preserveArrayShape(it, havocEnv[key]!!, mode) }
            }
        }
        val framedArrays = loopArrayFrames(s, strategy, elementOnly, snapshot, havocEnv)
        for ((key, entries) in framedArrays) {
            val pre = snapshot[key] ?: continue
            emitOutsideFrameUnchanged(key, entries, pre, havocEnv[key] ?: continue, mode)
        }
        // snapshot of the havoced state; needed because executing the body mutates havocEnv
        val havocBefore = LinkedHashMap(havocEnv)
        val savedEnv = env
        env = havocEnv
        val invHavoc = translatorOf(envOverride = loopClauseEnv(havocEnv, s)).let { tr ->
            var a = term.makeTrue()
            for (e in invariants) a = term.and(a, tr.tr(e))
            a
        }
        // the condition is evaluated in a state satisfying the invariant: its
        // runtime checks (array bounds, null, division) may rely on it
        if (s.condPrefix.isNotEmpty()) exec(s.condPrefix, term.and(g, invHavoc), mode)
        val condHavoc = atom(s.cond, term.and(g, invHavoc), mode)
        val recTerms = ArrayList<SExpr>()
        if (!triviallyTrue(g)) recTerms.add(g)
        recTerms.add(invHavoc)
        recTerms.add(condHavoc)
        val rec = Recording(if (recTerms.size == 1) recTerms[0] else term.and(recTerms))
        // Loop frame (LOOP_CONTRACT only): every heap write in the abstract
        // iteration must be covered by the loop's assignable/modifies clause.
        // Parse the entries in the pre-iteration abstract state so an indexed
        // entry (`a[i]`) reads the loop-entry index, and reuse the method
        // self-check's FrameEntry/covers machinery. `\everything` or no clause
        // imposes no obligation; unsupported entries reject loudly via frameEntry.
        val loopFrameEntries: List<FrameEntry>? =
            if (strategy == LoopStrategy.LOOP_CONTRACT) {
                val clauses = loopClauses(s.loopNode, ASSIGNABLE)
                if (clauses.isEmpty()) {
                    null
                } else {
                    clauses.map { frameEntry(it) }
                        .takeUnless { entries -> entries.any { it is FrameEntry.Everything } }
                }
            } else {
                null
            }
        val writesBeforeLoopFrame = heapWrites.size
        loopContext.addLast(loopId to false)
        execLoopBody(s, term.makeTrue(), Mode.Record(rec))
        loopContext.removeLast()
        // Early returns in the abstracted body exit the *method*, not the loop
        // continuation: verify the method postcondition on those paths under the
        // arbitrary-iteration premise (the continuation state below drops them).
        if (mayReturn) {
            checkPostcondition(term.makeTrue(), Mode.Record(rec), requireRet = true)
        }
        if (loopFrameEntries == null && framedArrays.isNotEmpty()) {
            // INVARIANT strategy: the frame of the arrays whose havoc it restricts
            // must cover every write the body makes to them (directly or by a call)
            val from = writesBeforeLoopFrame.coerceAtMost(heapWrites.size)
            for (write in heapWrites.subList(from, heapWrites.size)) {
                val entries = framedArrays[write.key] ?: continue
                var covered: SExpr = write.fresh ?: term.makeFalse()
                for (entry in entries) covered = term.or(covered, covers(entry, write))
                addObligation(
                    "loop-assignable",
                    "loop assignable frame covers ${describeWrite(write)} ${describe(s.loopNode)}",
                    term.impl(write.guard, covered),
                    Mode.Real,
                    write.node
                )
            }
        }
        if (loopFrameEntries != null) {
            val from = writesBeforeLoopFrame.coerceAtMost(heapWrites.size)
            for (write in heapWrites.subList(from, heapWrites.size)) {
                var covered: SExpr = term.makeFalse()
                for (entry in loopFrameEntries) covered = term.or(covered, covers(entry, write))
                addObligation(
                    "loop-assignable",
                    "loop assignable frame covers ${describeWrite(write)} ${describe(s.loopNode)}",
                    term.impl(write.guard, covered),
                    Mode.Real,
                    write.node
                )
            }
        }
        val envAfter = env
        val invAfter = translatorOf(envOverride = loopClauseEnv(envAfter, s)).let { tr ->
            var a = term.makeTrue()
            for (e in invariants) a = term.and(a, tr.tr(e))
            a
        }
        var normalRaw = term.and(
            term.not(flagIn(envAfter, ExprTranslator.RET)),
            term.not(flagIn(envAfter, ExprTranslator.BREAK + loopId)),
            term.not(flagIn(envAfter, ExprTranslator.CONTINUE + loopId))
        )
        // A body that may throw can leave the iteration exceptionally: the invariant
        // and variant are owed only for an iteration that completes normally, exactly
        // as for `return`/`break`/`continue` above.
        if (mayThrow) normalRaw = term.and(normalRaw, term.not(flagIn(envAfter, ExprTranslator.EXC)))
        // all abrupt-completion flags are literal `false` on the plain iteration path:
        // the preserved-check implication is unconditional (same rationale as the
        // effectiveGuard normalization — residual `=> (and (not false) …)` forms
        // stall the BV solver around the recursive `\sum` function).
        val normal = if (triviallyTrue(normalRaw)) term.makeTrue() else normalRaw
        addObligation(
            "loop-invariant-preserved",
            "loop invariant preserved ${describe(s.loopNode)}",
            term.impl(normal, invAfter),
            Mode.Record(rec)
        )
        for (v in variants) {
            val d0 = translatorOf(envOverride = loopClauseEnv(havocBefore, s)).tr(v)
            val d1 = translatorOf(envOverride = loopClauseEnv(envAfter, s)).tr(v)
            val zero = zeroLike(d0)
            addObligation(
                "variant",
                "loop variant decreases ${describe(s.loopNode)}",
                term.impl(
                    normal,
                    term.and(term.greaterOrEquals(d0, zero, true), term.lessThan(d1, d0))
                ),
                Mode.Record(rec)
            )
        }
        env = savedEnv
        for (key in modified) arrayComponentTypes.remove(key)

        // (3) continue on the main path with a havoced, invariant-constrained state
        for (key in continued) {
            if (envTypes.containsKey(key)) {
                val type = envTypes[key]!!
                val name = "\$havoc_${++uid}"
                if (isFieldMapKey(key) && type is SmtType.Array) {
                    query.addCommand(term.command("declare-const", term.symbol(name), fieldMapSort(type.to)))
                } else if (type === SmtType.JAVA_OBJECT) {
                    query.addCommand(term.command("declare-const", term.symbol(name), term.symbol("U")))
                } else {
                    query.declareConst(name, type)
                }
                val pre = env[key]
                env[key] = term.variable(type, envJavaTypes[key], name)
                if (type is SmtType.Array) assumeLengthNonNeg(env[key]!!)
                if (key in elementOnly && pre != null) preserveArrayShape(pre, env[key]!!, mode)
                val frame = framedArrays[key]
                if (frame != null && pre != null) emitOutsideFrameUnchanged(key, frame, pre, env[key]!!, mode)
                // a path that never reaches the loop (an earlier `return`/`throw`)
                // keeps its state: an exception thrown before the loop must survive
                if (pre != null && !isTrueTerm(g) && pre.smtType.toString() == env[key]!!.smtType.toString()) {
                    emitPhi(mode, term.impl(term.not(g), equality(env[key]!!, pre)))
                }
            }
        }
        val invMain = translatorOf(envOverride = loopClauseEnv(env, s)).let { tr ->
            var a = term.makeTrue()
            for (e in invariants) a = term.and(a, tr.tr(e))
            a
        }
        if (s.condPrefix.isNotEmpty()) exec(s.condPrefix, term.and(g, invMain), mode)
        val condMain = atom(s.cond, term.and(g, invMain), mode)
        val brkMain = flag(ExprTranslator.BREAK + loopId)
        val excMain = flag(ExprTranslator.EXC)
        val bodyHasBreak = hasBreakTargeting(s.body, loopId)
        // Fresh selector for the normal (condition-false) exit. Constraining the
        // exit state only under `normalSel -> inv /\ !cond` keeps other exits
        // (early return, break, exception) in the shared SMT context satisfiable:
        // asserting the normal-exit conditions unconditionally can make the whole
        // query inconsistent when the loop can only leave abruptly, which would
        // vacuously prove the early-exit obligations.
        val normalSel = freshTemp(SmtType.BOOL)
        val normalGuard = if (triviallyTrue(g)) normalSel else term.and(g, normalSel)
        emit(mode, normalGuard, invMain)
        emit(mode, normalGuard, term.not(condMain))
        if (mayThrow) emit(mode, normalGuard, term.not(excMain))
        // A normal exit from the loop means its body was completed without
        // returning, breaking, or continuing: the method's `$ret` and the loop's
        // `$break`/`$continue` flags were just havoced, and if they stay
        // unconstrained the solver may treat the loop as "returned" with `$result`
        // still at its pre-loop value — silently disabling the code after the loop
        // and producing spurious postcondition failures (cf. a `return` inside the
        // loop followed by a post-loop `return -1`).
        emit(mode, g, term.not(flag(ExprTranslator.RET)))
        emit(mode, g, term.not(flag(ExprTranslator.CONTINUE + loopId)))
        if (!bodyHasBreak) {
            // no break can leave this loop: the break exit is unreachable
            emit(mode, g, term.not(brkMain))
        } else {
            // A break exits the loop from the body's actual break point: relate the
            // abstract continuation state to the body execution's post-state on the
            // paths where the body breaks. The body was executed once symbolically
            // under the arbitrary-iteration premise; asserting its equational
            // definitions under `brkMain` ties the exit values to the path guards
            // (e.g. the `if (a1[k] == a2[k]) break;` condition) without constraining
            // the normal-exit path.
            emit(mode, brkMain, rec.premise)
            for (c in rec.conjuncts) emit(mode, brkMain, c)
            emit(mode, brkMain, term.and(flagIn(envAfter, ExprTranslator.BREAK + loopId)))
            for (key in continued) {
                val now = env[key] ?: continue
                val after = envAfter[key] ?: continue
                if (now.smtType.toString() != after.smtType.toString()) continue
                emit(mode, brkMain, equality(now, after))
            }
            if (strategy == LoopStrategy.LOOP_CONTRACT && breaks.isNotEmpty()) {
                val brkT = translatorOf(envOverride = loopClauseEnv(env, s))
                for (b in breaks) {
                    emit(mode, term.and(g, brkMain), brkT.tr(b))
                }
            }
        }
        val exitGuard = if (bodyHasBreak) {
            term.and(g, term.or(normalSel, brkMain))
        } else {
            term.and(g, normalSel)
        }
        exitGuards[loopId] = exitGuard
    }

    private fun flagIn(e: Map<String, SExpr>, key: String): SExpr = e[key] ?: term.makeFalse()

    /**
     * Whether [call] can actually make the exceptional-completion flag true: a
     * callee with explicit `signals`/`signals_only` clauses, or an inlined body that
     * contains a throw / calls such a method. Unrefined calls and ordinary contract
     * callees without signals clauses keep the normal-completion model.
     */
    private fun callCanThrow(call: MethodCallExpr, visited: MutableSet<MethodDeclaration> = HashSet()): Boolean {
        if (call.nameAsString.startsWith("\\") || modelMethodOf(call) != null) return false
        val decl = findDeclarationInCu(call) ?: try {
            call.resolve().toAst().orElse(null) as? MethodDeclaration
        } catch (e: Exception) {
            null
        } ?: return false
        val hasSignals = decl.contracts.any { c ->
            c.clauses.any { clause ->
                when (clause) {
                    is JmlSignalsClause -> clause.kind.value in SIGNALS
                    is JmlSignalsOnlyClause -> clause.kind.value in SIGNALS_ONLY
                    else -> false
                }
            }
        }
        if (hasSignals) return true
        if (options.callStrategy(call) == CallStrategy.INLINE && !decl.body.isEmpty &&
            inlineDepth < options.maxInlineDepth
        ) {
            if (!visited.add(decl)) return true
            val body = decl.body.get()
            if (body.findAll(ThrowStmt::class.java).isNotEmpty()) return true
            if (body.findAll(MethodCallExpr::class.java).any { callCanThrow(it, visited) }) return true
        }
        return false
    }

    private fun exprMayThrow(e: Expression?, visited: MutableSet<MethodDeclaration> = HashSet()): Boolean =
        e?.findAll(MethodCallExpr::class.java)?.any { callCanThrow(it, visited) } == true

    /**
     * Whether a normal-form loop body can complete abruptly with an exception: it
     * contains a `throw`, or a call/expression that can raise per [callCanThrow].
     * [invariantLoop] uses this to havoc `$exc`/`$excval` only for the continuation
     * of a loop that can actually throw.
     */
    private fun bodyMayThrow(
        stmts: List<NfStmt>,
        visited: MutableSet<MethodDeclaration> = HashSet(),
    ): Boolean = stmts.any { s ->
        when (s) {
            is NfThrow -> true

            is NfCall -> exprMayThrow(s.call, visited)

            is NfAssign -> !s.ghost && (
                exprMayThrow(s.rhs, visited) || when (val t = s.target) {
                is NfArray -> exprMayThrow(t.index, visited)
                is NfField -> exprMayThrow(t.receiverExpr, visited)
                else -> false
            }
            )

            is NfIf -> exprMayThrow(s.cond, visited) ||
                bodyMayThrow(s.thenStmts, visited) || bodyMayThrow(s.elseStmts, visited)

            is NfScope -> bodyMayThrow(s.body, visited)

            is NfLoop -> exprMayThrow(s.cond, visited) ||
                bodyMayThrow(s.prologue, visited) || bodyMayThrow(s.condPrefix, visited) ||
                bodyMayThrow(s.body, visited)

            is NfReturn -> exprMayThrow(s.value, visited)

            is NfTryCatch ->
                bodyMayThrow(s.tryBody, visited) || s.catches.any { bodyMayThrow(it.body, visited) } ||
                    bodyMayThrow(s.finallyBody, visited)

            is NfSwitch -> exprMayThrow(s.selector, visited) || s.cases.any { bodyMayThrow(it.body, visited) }

            else -> false
        }
    }

    /** Whether a normal-form statement list contains a `return` (nested included). */
    private fun bodyMayReturn(stmts: List<NfStmt>): Boolean = stmts.any { s ->
        when (s) {
            is NfReturn -> true

            is NfIf -> bodyMayReturn(s.thenStmts) || bodyMayReturn(s.elseStmts)

            is NfScope -> bodyMayReturn(s.body)

            is NfLoop -> bodyMayReturn(s.prologue) || bodyMayReturn(s.condPrefix) || bodyMayReturn(s.body)

            is NfTryCatch ->
                bodyMayReturn(s.tryBody) || s.catches.any { bodyMayReturn(it.body) } ||
                    bodyMayReturn(s.finallyBody)

            is NfSwitch -> s.cases.any { bodyMayReturn(it.body) }

            else -> false
        }
    }

    /** Whether [stmts] contains a `break` targeting loop [loopId]. */
    private fun hasBreakTargeting(stmts: List<NfStmt>, loopId: Int): Boolean = stmts.any { s ->
        when (s) {
            is NfBreak -> s.loopId == loopId

            is NfIf -> hasBreakTargeting(s.thenStmts, loopId) || hasBreakTargeting(s.elseStmts, loopId)

            is NfScope -> hasBreakTargeting(s.body, loopId)

            is NfLoop -> hasBreakTargeting(s.prologue, loopId) || hasBreakTargeting(s.condPrefix, loopId) ||
                hasBreakTargeting(s.body, loopId)

            is NfTryCatch ->
                hasBreakTargeting(s.tryBody, loopId) ||
                    s.catches.any { hasBreakTargeting(it.body, loopId) } ||
                    hasBreakTargeting(s.finallyBody, loopId)

            is NfSwitch -> s.cases.any { hasBreakTargeting(it.body, loopId) }

            else -> false
        }
    }

    /** Statically collected locations assigned in a statement list, including the
     *  caller-visible locations a method call in it may rebind (see
     *  [callModifiedLocations]). */
    private fun modifiedLocations(stmts: List<NfStmt>): Set<String> =
        directlyModifiedLocations(stmts) + callModifiedLocations(stmts, HashSet(), HashSet())

    /** [modifiedLocations] for a loop: the body *and* the loop condition every time
     *  it is evaluated (a condition can call a contract method and havoc state). */
    private fun conditionCallsOf(s: NfLoop): List<MethodCallExpr> =
        callsInExpr(s.cond) + callsIn(s.condPrefix)

    private fun modifiedLocationsForLoop(s: NfLoop): Set<String> =
        modifiedLocations(s.body) +
            callModifiedLocationsForCalls(conditionCallsOf(s), HashSet(), HashSet())

    /**
     * The array locations [stmts] change only element-wise: element stores
     * (`a[i] = v`) and callee frame entries `a[i]`/`a[*]`, but never the reference
     * itself (`a = b`, `assignable a`, a widened call). Their havoc keeps the
     * reference identity, length and non-nullness (see [preserveArrayShape]).
     */
    private fun elementOnlyArrayKeys(
        stmts: List<NfStmt>,
        extraCalls: List<MethodCallExpr> = emptyList(),
    ): Set<String> {
        val elem = HashSet<String>()
        val ref = HashSet<String>()
        fun go(l: List<NfStmt>) {
            for (st in l) {
                when (st) {
                    is NfAssign -> if (st.target is NfArray) elem.add(locationKey(st.target)) else ref.add(locationKey(st.target))

                    is NfHavoc -> ref.add(locationKey(st.location))

                    is NfIf -> {
                        go(st.thenStmts); go(st.elseStmts)
                    }

                    is NfScope -> go(st.body)

                    is NfLoop -> {
                        go(st.prologue); go(st.condPrefix); go(st.body)
                    }

                    is NfTryCatch -> {
                        go(st.tryBody); st.catches.forEach { go(it.body) }; go(st.finallyBody)
                    }

                    is NfSwitch -> st.cases.forEach { go(it.body) }

                    else -> {}
                }
            }
        }
        go(stmts)
        callModifiedLocationsForCalls(callsIn(stmts) + extraCalls, elem, ref)
        return elem.filterTo(HashSet()) { it !in ref && envTypes[it] is SmtType.Array && !isFieldMapKey(it) }
    }

    /**
     * A shift by a constant distance in UNBOUNDED mode, as integer arithmetic
     * (JLS 15.19, distance masked to the promoted width `w`): `x << c` is
     * `x * 2^c`, `x >> c` is `floor(x / 2^c)` (SMT `div` by a positive divisor
     * floors, which is the arithmetic shift), and `x >>> c` (`c > 0`) shifts the
     * two's-complement value `x + 2^w` of a negative `x`. Exact for operands in the
     * `int`/`long` range; overflow is ignored like for every other UNBOUNDED
     * operator. `null` for a non-shift or a non-literal distance (still rejected).
     */
    private fun unboundedConstantShift(e: BinaryExpr, left: SExpr): SExpr? {
        val op = e.operator
        if (op != BinaryExpr.Operator.LEFT_SHIFT && op != BinaryExpr.Operator.SIGNED_RIGHT_SHIFT &&
            op != BinaryExpr.Operator.UNSIGNED_RIGHT_SHIFT
        ) {
            return null
        }
        if (left.smtType !== SmtType.INT) return null
        val distance = when (val r = e.right) {
            is com.github.javaparser.ast.expr.IntegerLiteralExpr -> r.asNumber().toLong()
            is com.github.javaparser.ast.expr.LongLiteralExpr -> r.asNumber().toLong()
            else -> return null
        }
        val isLong = try {
            e.left.calculateResolvedType().let { it.isPrimitive && it.asPrimitive() == ResolvedPrimitiveType.LONG }
        } catch (ex: Exception) {
            return null
        }
        val width = if (isLong) 64 else 32
        val c = (distance and (width - 1).toLong()).toInt()
        val zero = java.math.BigInteger.ZERO
        val pow = translator.makeInt(java.math.BigInteger.TWO.pow(c))
        return when (op) {
            BinaryExpr.Operator.LEFT_SHIFT -> term.multiply(left, pow)

            BinaryExpr.Operator.SIGNED_RIGHT_SHIFT -> term.idivide(left, pow)

            else -> if (c == 0) {
                left
            } else {
                val wrapped = term.add(left, translator.makeInt(java.math.BigInteger.TWO.pow(width)))
                iteTerm(
                    term.greaterOrEquals(left, translator.makeInt(zero), true),
                    term.idivide(left, pow),
                    term.idivide(wrapped, pow)
                )
            }
        }
    }

    /** Whether [t] is the literal `true` (a guard that excludes no path). */
    private fun isTrueTerm(t: SExpr): Boolean = (t as? SAtom)?.value == "true"

    /** Whether [t] is the literal `false`. */
    private fun isFalseTerm(t: SExpr): Boolean = (t as? SAtom)?.value == "false"

    /**
     * `new T[...]` allocates a fresh object (JLS 15.10.2): its reference differs
     * from every array and object reference the current state holds. Assuming
     * distinctness only from the tracked references is weaker than the Java fact,
     * hence sound.
     */
    private fun assumeFreshArray(arr: SExpr) {
        val ref = arrayRef(arr) ?: return
        if (inlineDepth == 0) allocatedArrayRefs.add(ref)
        val seen = HashSet<String>()
        for ((key, v) in env) {
            if (isFieldMapKey(key) || v === arr) continue
            if ((v as? SAtom)?.value == "null") continue
            val other = when {
                v.smtType is SmtType.Array -> arrayRef(v)
                v.smtType === SmtType.JAVA_OBJECT -> v
                else -> null
            } ?: continue
            if (!seen.add(other.toString())) continue
            val distinct = term.not(equality(ref, other))
            // an object slot may hold `null`; the fresh array never does
            query.addAssert(if (v.smtType === SmtType.JAVA_OBJECT) term.impl(term.nonNull(v), distinct) else distinct)
        }
    }

    /**
     * The loop `assignable` entries usable to restrict the havoc of an abstracted
     * loop, by array key: element (`a[i]`) and range (`a[lo .. hi]`) entries of an
     * array the body changes element-wise only. They are evaluated in the loop-entry
     * state and used only when they denote the same elements in the havoc state
     * (their terms are equal), so the frame is the same for every iteration. The
     * restriction is sound only because every write of the body to such an array is
     * checked against the frame (`loop-assignable`); a body with an inlined call
     * (whose writes are not recorded) or an unsupported frame shape gets none.
     */
    private fun loopArrayFrames(
        s: NfLoop,
        strategy: LoopStrategy,
        elementOnly: Set<String>,
        preEnv: Map<String, SExpr>,
        havocEnv: Map<String, SExpr>,
    ): Map<String, List<FrameEntry>> {
        val clauses = loopClauses(s.loopNode, ASSIGNABLE)
        if (clauses.isEmpty() || !trackHeapWrites || inlineDepth > 0 || hasInlinedCall(s.body)) return emptyMap()
        val (pre, havoc) = try {
            clauses.map { frameEntry(it, translatorOf(envOverride = loopClauseEnv(preEnv, s))) } to
                clauses.map { frameEntry(it, translatorOf(envOverride = loopClauseEnv(havocEnv, s))) }
        } catch (e: UnsupportedFeatureException) {
            if (strategy == LoopStrategy.LOOP_CONTRACT) throw e
            return emptyMap()
        }
        if (pre.any { it is FrameEntry.Everything }) return emptyMap()
        val byKey = LinkedHashMap<String, MutableList<FrameEntry>>()
        val unusable = HashSet<String>()
        for ((p, h) in pre.zip(havoc)) {
            val key = when (p) {
                is FrameEntry.ArrayEntry -> p.baseKey.takeUnless { p.wildcard }.also { if (it == null) unusable.add(p.baseKey) }
                is FrameEntry.ArrayRange -> p.baseKey
                else -> null
            } ?: continue
            if (!sameFrameEntry(p, h)) unusable.add(key)
            byKey.getOrPut(key) { ArrayList() }.add(p)
        }
        return byKey.filterKeys { it in elementOnly && it !in unusable }
    }

    /** `forall k. !(k in some entry) ==> new[k] == old[k]` for the array [key]. */
    private fun emitOutsideFrameUnchanged(key: String, entries: List<FrameEntry>, old: SExpr, new: SExpr, mode: Mode) {
        val type = old.smtType as? SmtType.Array ?: return
        if (new === old || new.smtType.toString() != type.toString()) return
        val k = term.variable(type.from, null, "frame_k")
        val probe = HeapWrite(key, isArray = true, index = k, guard = term.makeTrue(), node = null)
        val covered = entries.map { covers(it, probe) }.reduce { a, b -> term.or(a, b) }
        emitPhi(
            mode,
            term.forall(
                listOf(term.binder(type.from, "frame_k")),
                term.impl(
                    term.not(covered),
                    equality(term.select(type.to, null, new, k), term.select(type.to, null, old, k))
                )
            )
        )
    }

    /** The JML range `lo .. hi` of an array frame index, or `null`. */
    private fun rangeOf(index: Expression): BinaryExpr? {
        var e = index
        while (e is EnclosedExpr) e = e.inner
        return (e as? BinaryExpr)?.takeIf { it.operator == BinaryExpr.Operator.RANGE }
    }

    /** `lo <= k && k <= hi` (empty when `hi < lo`). */
    private fun inRange(k: SExpr, lo: SExpr, hi: SExpr): SExpr =
        term.and(term.lessOrEquals(lo, k, true), term.lessOrEquals(k, hi, true))

    /**
     * Assumes that the havocked array value [new] denotes the same array object as
     * [old] with fresh elements: equal length and reference identity, and non-null
     * exactly when [old] is (a `null` array stays the same value). Sound for an
     * element-only havoc, which never rebinds the reference.
     */
    private fun preserveArrayShape(old: SExpr, new: SExpr, mode: Mode) {
        val type = old.smtType as? SmtType.Array ?: return
        if (new === old || new.smtType.toString() != old.smtType.toString()) return
        if (old.toString().startsWith("fld$")) return
        emitPhi(mode, equality(arrayLengthOf(new), arrayLengthOf(old)))
        val ro = arrayRef(old)
        val rn = arrayRef(new)
        if (ro != null && rn != null) emitPhi(mode, equality(rn, ro))
        val nul = nullArrayValue(type)
        emitPhi(mode, term.impl(equality(old, nul), equality(new, old)))
        emitPhi(mode, term.impl(term.not(equality(old, nul)), term.not(equality(new, nul))))
    }

    /** Structural identity of two SMT terms (value + sorts), used instead of
     *  textual comparison for pre-state frame identity. */
    private fun sameSExpr(a: SExpr, b: SExpr): Boolean {
        if (a === b) return true
        if (a.javaType?.describe() != b.javaType?.describe()) return false
        if (a.smtType != b.smtType) return false
        return when {
            a is SAtom && b is SAtom -> a.value == b.value

            a is SList && b is SList -> {
                val na = listArity(a)
                val nb = listArity(b)
                na == nb && (0 until na).all { sameSExpr(a.get(it), b.get(it)) }
            }

            else -> false
        }
    }

    private fun sameFrameEntry(a: FrameEntry, b: FrameEntry): Boolean = when {
        a === b -> true

        a is FrameEntry.Field && b is FrameEntry.Field -> a.keys == b.keys

        a is FrameEntry.ArrayEntry && b is FrameEntry.ArrayEntry ->
            a.baseKey == b.baseKey && a.wildcard == b.wildcard &&
                (
                    (a.index == null && b.index == null) ||
                    (a.index != null && b.index != null && sameSExpr(a.index, b.index))
                )

        a is FrameEntry.ArrayRange && b is FrameEntry.ArrayRange ->
            a.baseKey == b.baseKey && sameSExpr(a.lo, b.lo) && sameSExpr(a.hi, b.hi)

        else -> false
    }

    /** The heap keys a call may rebind when nothing narrower is known: every field,
     *  array and field map, exactly as an `\everything` call-site havoc does. */
    private fun everyHeapKey(): Set<String> =
        env.keys.filterTo(HashSet()) { key ->
            key.startsWith("this.") || envTypes[key] is SmtType.Array || isFieldMapKey(key)
        }

    /** The method calls in [e] (nested expressions included), in traversal order. */
    private fun callsInExpr(e: Expression?): List<MethodCallExpr> {
        if (e == null) return emptyList()
        val calls = ArrayList<MethodCallExpr>()
        e.findAll(MethodCallExpr::class.java).forEach { calls.add(it) }
        return calls
    }

    /** The method calls in [stmts] (nested statements included), in order;
     *  specification expressions of `set` statements have none. */
    private fun callsIn(stmts: List<NfStmt>): List<MethodCallExpr> {
        val calls = ArrayList<MethodCallExpr>()
        fun scan(e: Expression?) {
            e?.findAll(MethodCallExpr::class.java)?.let { calls.addAll(it) }
        }
        fun go(l: List<NfStmt>) {
            for (st in l) {
                when (st) {
                    is NfAssign -> {
                        // a `set` right-hand side is a specification expression
                        if (!st.ghost) scan(st.rhs)
                        when (val t = st.target) {
                            is NfArray -> scan(t.index)
                            is NfField -> scan(t.receiverExpr)
                            else -> {}
                        }
                    }

                    is NfCall -> scan(st.call)

                    is NfIf -> {
                        scan(st.cond); go(st.thenStmts); go(st.elseStmts)
                    }

                    is NfScope -> go(st.body)

                    is NfLoop -> {
                        scan(st.cond); go(st.prologue); go(st.condPrefix); go(st.body)
                    }

                    is NfReturn -> scan(st.value)

                    is NfThrow -> scan(st.exception)

                    is NfTryCatch -> {
                        go(st.tryBody); st.catches.forEach { go(it.body) }; go(st.finallyBody)
                    }

                    is NfSwitch -> {
                        scan(st.selector)
                        st.cases.forEach { go(it.body) }
                    }

                    else -> {}
                }
            }
        }
        go(stmts)
        return calls
    }

    /** Whether a call in [stmts] would be inlined (its writes are then not
     *  recorded as heap writes of the verified method). */
    private fun hasInlinedCall(stmts: List<NfStmt>): Boolean =
        callsIn(stmts).any { call ->
            if (call.nameAsString.startsWith("\\") || modelMethodOf(call) != null) return@any false
            val decl = findDeclarationInCu(call)
                ?: try {
                    call.resolve().toAst().orElse(null) as? MethodDeclaration
                } catch (e: Exception) {
                    null
                }
            decl != null && !decl.body.isEmpty && options.callStrategy(call) != CallStrategy.CONTRACT &&
                inlineDepth < options.maxInlineDepth
        }

    /**
     * Over-approximates the caller locations that the method calls in [stmts]
     * rebind, so that a loop abstraction havocs state a loop changes only through
     * a call (`pos = step(pos)` with `assignable a[*]`). Without it an invariant loop
     * started every iteration from the pre-loop heap. A contract call contributes its
     * mapped `assignable` entries; every shape not mapped here (another receiver,
     * `\everything`, no frame clause, a parameter field, an inlined body, an
     * unresolved callee) contributes [everyHeapKey], a sound widening.
     */
    private fun callModifiedLocations(
        stmts: List<NfStmt>,
        elemOut: MutableSet<String>,
        refOut: MutableSet<String>,
    ): Set<String> = callModifiedLocationsForCalls(callsIn(stmts), elemOut, refOut)

    private fun callModifiedLocationsForCalls(
        calls: List<MethodCallExpr>,
        elemOut: MutableSet<String>,
        refOut: MutableSet<String>,
    ): Set<String> {
        val res = HashSet<String>()
        for (call in calls) {
            // JML keyword calls (`\old`, `\invariant_for`, ...) read state only
            if (call.nameAsString.startsWith("\\")) continue
            val decl = findDeclarationInCu(call)
                ?: try {
                    call.resolve().toAst().orElse(null) as? MethodDeclaration
                } catch (e: Exception) {
                    null
                }
            if (decl == null) {
                // library calls are either modeled without heap effects (the string
                // model) or rejected; only an allowed unrefined call havocs
                if (options.allowUnrefinedCalls) everyHeapKey().let { res.addAll(it); refOut.addAll(it) }
                continue
            }
            val scope = call.scope.orElse(null)
            val thisReceiver = scope == null || scope is ThisExpr
            val contractUsed = decl.body.isEmpty || options.callStrategy(call) == CallStrategy.CONTRACT ||
                inlineDepth >= options.maxInlineDepth
            if (!contractUsed) {
                everyHeapKey().let { res.addAll(it); refOut.addAll(it) }
                continue
            }
            val contracts = decl.contracts
            JMLUtils.unroll(contracts)
            val framePerCase = contracts.map { clauseExprs(it, ASSIGNABLE) }
            if (
                framePerCase.isEmpty() ||
                framePerCase.any { it.isEmpty() || it.any { e -> isEverythingFrame(e) } }
            ) {
                everyHeapKey().let { res.addAll(it); refOut.addAll(it) }
                continue
            }
            val frame = framePerCase.flatten()
            for (loc in frame) {
                if (isNothingFrame(loc)) continue
                val u = unwrapFrameExpr(loc)
                val keys = frameLocationKeys(u, call, decl, thisReceiver)
                if (keys == null) {
                    everyHeapKey().let { res.addAll(it); refOut.addAll(it) }
                    break
                }
                res.addAll(keys)
                if (u is ArrayAccessExpr) elemOut.addAll(keys) else refOut.addAll(keys)
            }
        }
        return res
    }

    /** Caller keys of one callee frame entry for [callModifiedLocations], or `null`
     *  when the entry is not mapped (the caller then widens). */
    private fun frameLocationKeys(
        loc: Expression,
        call: MethodCallExpr,
        decl: MethodDeclaration,
        thisReceiver: Boolean,
    ): Set<String>? {
        fun fieldKeys(name: String): Set<String>? {
            val field = declaringClassOf(decl)?.let { fieldsWithGhosts(it) }?.firstOrNull { f ->
                f.variables.any { it.nameAsString == name }
            } ?: return null
            if (field.isStatic) return setOf(name)
            if (!thisReceiver) return null
            val keys = HashSet<String>()
            keys.add("this.$name")
            env.keys.filterTo(keys) { isFieldMapKey(it) && it.substringAfter('.') == name }
            return keys
        }
        fun baseKeys(base: Expression): Set<String>? = when (val b = unwrapFrameExpr(base)) {
            is NameExpr -> {
                val i = decl.parameters.indexOfFirst { it.nameAsString == b.nameAsString }
                if (i >= 0) {
                    call.arguments.getOrNull(i)?.let { callerKeyOf(it) }?.let { setOf(it) }
                } else {
                    fieldKeys(b.nameAsString)
                }
            }

            is FieldAccessExpr ->
                if (b.scope is ThisExpr) fieldKeys(b.nameAsString) else null

            else -> null
        }
        return when (loc) {
            is CastExpr -> frameLocationKeys(unwrapFrameExpr(loc.expression), call, decl, thisReceiver)

            // a parameter itself is callee-local; a field is rebound
            is NameExpr ->
                if (decl.parameters.any { it.nameAsString == loc.nameAsString }) emptySet() else fieldKeys(loc.nameAsString)

            is FieldAccessExpr -> if (loc.scope is ThisExpr) fieldKeys(loc.nameAsString) else null

            is ArrayAccessExpr -> baseKeys(loc.name)

            else -> null
        }
    }

    /** Locations assigned by the statements themselves (no call effects). */
    private fun directlyModifiedLocations(stmts: List<NfStmt>): Set<String> {
        val res = HashSet<String>()
        fun fieldLocationKey(l: NfLocation) {
            val key = locationKey(l)
            res.add(key)
            // field-map key for scalar/object fields of receivers that resolve to
            // an object term (`this`-receiver and explicit receiver writes update
            // the map; a bare `counter = 0` normalizes to NfLocal but resolves to
            // `this.counter`) — the loop merges must version it like any
            // modified slot
            val isBareThisField = l is NfLocal && key.startsWith("this.")
            if (l is NfField || isBareThisField) {
                val recvTerm = if (!isBareThisField && (l as NfField).receiver != "this") {
                    env[l.receiver] ?: env["this.${l.receiver}"]
                } else {
                    env["this"]
                }
                val scopeText = if (!isBareThisField && (l as NfField).receiver != "this") l.receiver else "this"
                if (recvTerm != null && recvTerm.smtType === SmtType.JAVA_OBJECT) {
                    val sType = fieldSelectorType(recvTerm, scopeText, key.substringAfterLast('.')).second
                    if (sType !is SmtType.Array) res.add(fieldMapKey(key.substringAfterLast('.'), sType))
                } else if (l is NfField && l.receiver != "this") {
                    // receiver text without an environment term (`pts[0].x`): derive
                    // the map key from the resolved receiver type, or the loop merge
                    // would keep the pre-loop map and silently drop the write
                    fieldMapKeyOfStore(l)?.let { res.add(it) }
                }
            }
        }

        fun go(l: List<NfStmt>) {
            for (s in l) {
                when (s) {
                    is NfAssign -> fieldLocationKey(s.target)

                    is NfHavoc -> fieldLocationKey(s.location)

                    is NfIf -> {
                        go(s.thenStmts); go(s.elseStmts)
                    }

                    is NfScope -> go(s.body)

                    is NfLoop -> {
                        go(s.prologue); go(s.condPrefix); go(s.body)
                    }

                    is NfTryCatch -> {
                        go(s.tryBody)
                        s.catches.forEach { go(it.body) }
                        go(s.finallyBody)
                    }

                    is NfSwitch -> s.cases.forEach { go(it.body) }

                    else -> {}
                }
            }
        }
        go(stmts)
        return res
    }

    /**
     * The identity-keyed field map a store to [l] updates, derived from the
     * *resolved* receiver type when the receiver is not an environment term
     * (`pts[0].x = v`, `a.b.c = v`). `null` for an array-typed field (whole-array
     * SSA, no map) or an unresolvable receiver.
     */
    private fun fieldMapKeyOfStore(l: NfField): String? {
        val field = l.key.substringAfterLast('.')
        val resolved = try {
            l.receiverExpr?.calculateResolvedType()
        } catch (e: Exception) {
            null
        }
        val receiverType =
            resolved as? com.github.javaparser.resolution.types.ResolvedReferenceType ?: return null
        val fieldJType = receiverType.getFieldType(field).orElse(null) ?: return null
        val sType = safeType(fieldJType)
        return if (sType is SmtType.Array) null else fieldMapKey(field, sType)
    }
    //endregion

    //region expression flattening into the normal form
    /**
     * Flattens an expression so that every emitted constraint has the normal form
     * `v = a <op> b`, `v = <literal>` or `v = <methodcall>`; complex sub-expressions
     * are bound to fresh temporary constants. Boolean expressions are returned as
     * formulas (no temp needed).
     */
    private fun atom(e: Expression, guard: SExpr, mode: Mode): SExpr = when (e) {
        is BinaryExpr -> {
            // `String + …` is a Java string concatenation: lower it through the
            // abstract-string model before the numeric path emits an ill-sorted
            // `+` on `U`-sorted operands (and before overflow/division checks).
            stringConcatTerm(e) { sub -> atom(sub, guard, mode) }?.let { res ->
                return if (res.smtType == SmtType.BOOL) res else tempAssign(res, guard, mode, e)
            }
            val l = atom(e.left, guard, mode)
            // `&&`/`||` short-circuit (JLS 15.23/15.24): the right operand, and so
            // its runtime checks and side effects, is evaluated only when the left
            // one does not decide the result.
            val rightGuard = when {
                l.smtType != SmtType.BOOL -> guard
                e.operator == BinaryExpr.Operator.AND -> term.and(guard, l)
                e.operator == BinaryExpr.Operator.OR -> term.and(guard, term.not(l))
                else -> guard
            }
            val r = atom(e.right, rightGuard, mode)
            // Java binary numeric promotion (JLS 5.6): byte/short/char operands are
            // widened to int before the operation. `checkDivision` must test the
            // *promoted* divisor too (an 8-bit `bv` zero test against a 32-bit
            // constant would be ill-sorted); `binary` promotes internally for every
            // other consumer.
            val (lp, rp) = translator.promote(e.operator, l, r)
            checkDivision(e, rp, guard, mode)
            checkOverflow(e, l, r, guard, mode)
            // P4.2: arrays are ordinary references — `arr == null` compares against
            // the per-sort null-array value (arrays are nullable by default; only
            // `non_null`-declared locations and `new T[...]` results keep the
            // constant false/true folding).
            if (e.operator == BinaryExpr.Operator.EQUALS || e.operator == BinaryExpr.Operator.NOT_EQUALS) {
                val arr = if (l.smtType is SmtType.Array) {
                    l
                } else if (r.smtType is SmtType.Array) {
                    r
                } else {
                    null
                }
                val nul = if ((l as? SAtom)?.value == "null") {
                    l
                } else if ((r as? SAtom)?.value == "null") {
                    r
                } else {
                    null
                }
                if (arr != null && nul != null) {
                    val arrAst = if (arr === l) e.left else e.right
                    if (arrayMayBeNull(arrAst)) {
                        val res = translator.binary(e.operator, arr, nullArrayValue(arr.smtType as SmtType.Array))
                        return if (res.smtType == SmtType.BOOL) res else tempAssign(res, guard, mode, e)
                    }
                    return if (e.operator == BinaryExpr.Operator.EQUALS) term.makeFalse() else term.makeTrue()
                }
                // `==`/`!=` on two arrays is *reference* equality (Java semantics):
                // comparing identities, never (extensional) contents. An element store
                // through one alias is exactly a store through the other, so when the
                // identities match the last write wins.
                if (l.smtType is SmtType.Array && r.smtType is SmtType.Array) {
                    val lr = arrayRef(l)
                    val rr = arrayRef(r)
                    if (lr != null && rr != null) {
                        val res = translator.binary(e.operator, lr, rr)
                        return if (res.smtType == SmtType.BOOL) res else tempAssign(res, guard, mode, e)
                    }
                }
            }
            // UNBOUNDED mode models `int`/`long` as mathematical integers, which have
            // no bit width: shifts and bitwise operators cannot be encoded. The
            // constant folder still folds constant shifts/bitwise of static-final
            // fields; anything reaching here fails loudly with a structured
            // diagnostic instead of a bare sort mismatch (or, for `^`, a silently
            // ill-sorted `(xor int int)` term — the Int arithmetic translator
            // inherits the bit-vector path).
            if (options.mode == VerificationMode.UNBOUNDED) {
                unboundedConstantShift(e, l)?.let { res -> return tempAssign(res, guard, mode, e) }
                val kind = when (e.operator) {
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
                        e.range.orElse(null)
                    )
                }
            }
            val res = translator.binary(e.operator, lp, rp)
            if (res.smtType == SmtType.BOOL) res else tempAssign(res, guard, mode, e)
        }

        is UnaryExpr -> {
            // mirror of the binary rejection above: `~x` on a mathematical integer
            // hits the bit-vector `bvnot` path (a bare sort mismatch); reject it
            // with the same structured diagnostic
            if (options.mode == VerificationMode.UNBOUNDED &&
                e.operator == UnaryExpr.Operator.BITWISE_COMPLEMENT
            ) {
                throw UnsupportedFeatureException(
                    "unsupported: bitwise operators in UNBOUNDED mode (mathematical integers have no bit width); " +
                        "use BOUNDED (bit-vector) mode",
                    e.range.orElse(null)
                )
            }
            val x = atom(e.expression, guard, mode)
            val res = translator.unary(e.operator, x)
            if (res.smtType == SmtType.BOOL) res else tempAssign(res, guard, mode, e)
        }

        is ConditionalExpr -> {
            val c = atom(e.condition, guard, mode)
            var t = atom(e.thenExpr, term.and(guard, c), mode)
            var el = atom(e.elseExpr, term.and(guard, term.not(c)), mode)
            if (isNullLiteral(e.thenExpr) && el.smtType is SmtType.Array) {
                t = nullArrayValue(el.smtType as SmtType.Array)
            } else if (isNullLiteral(e.elseExpr) && t.smtType is SmtType.Array) {
                el = nullArrayValue(t.smtType as SmtType.Array)
            }
            // JLS 15.25 numeric promotion on the branches: byte/short/char met with
            // int (or long) promote to int/long, so a `b > 0 ? b : 300` ternary over
            // a BV8 variable and a BV32 literal stays well-sorted. A float/double
            // branch promotes the other branch (`double` wins over `float`, both win
            // over the integers).
            val tb = t.smtType as? SmtType.BitVec
            val eb = el.smtType as? SmtType.BitVec
            val (t2, el2) = if (term.isFp(t.smtType) || term.isFp(el.smtType)) {
                val target =
                    if (t.smtType === SmtType.FP64 || el.smtType === SmtType.FP64) SmtType.FP64 else SmtType.FP32
                translator.convert(t, target) to translator.convert(el, target)
            } else if (tb != null && eb != null && tb.width != eb.width) {
                val w = if (tb.width >= 64 || eb.width >= 64) 64 else 32
                convertTo(t, SmtType.getBitVec(w)) to convertTo(el, SmtType.getBitVec(w))
            } else {
                t to el
            }
            SList(t2.smtType ?: el2.smtType, t2.javaType, listOf(term.symbol("ite"), c, t2, el2))
        }

        is EnclosedExpr -> atom(e.inner, guard, mode)

        is CastExpr -> {
            val v = atom(e.expression, guard, mode)
            if (options.checkCast &&
                !PatternSupport.isSyntheticPatternCast(e) &&
                e.expression !is com.github.javaparser.ast.expr.NullLiteralExpr &&
                e.type.isReferenceType && v.smtType === SmtType.JAVA_OBJECT
            ) {
                addObligation(
                    "castcheck", "cast ${describe(e)}",
                    term.impl(guard, typeMatch(v, e.type)), mode, e
                )
            }
            // Java primitive casting (JLS 5.1.2/5.1.3): narrowing keeps the low
            // bits (wrap-around), widening sign-extends (`char` zero-extends). This
            // was previously a silent no-op, so `(byte)300` stayed 300 and mixing a
            // narrowed BV8 with a BV32 literal produced ill-sorted SMT. A cast that
            // involves `float`/`double` on either side goes through the FP
            // conversions: `(int) 1e30` saturates to `Integer.MAX_VALUE`, never the
            // bit truncation of the bit-vector.
            if (e.type.isPrimitiveType) {
                val jType = try {
                    e.type.resolve() as? ResolvedPrimitiveType
                } catch (ex: Exception) {
                    null
                }
                val converted =
                    if (jType != null && (term.isFp(v.smtType) || term.isFp(translator.getType(jType)))) {
                        translator.cast(v, jType)
                    } else {
                        convertTo(v, jType?.let { translator.getType(it) })
                    }
                if (jType != null) term.retype(converted, jType, converted.smtType) else converted
            } else if (PatternSupport.isSyntheticPatternCast(e)) {
                // Keep the record-scope cast as a `cast` term (instead of eliding it
                // like user-written reference casts) so the match condition, the
                // accessor field reads and the contract's uncast field reads are
                // connected by the pattern's `(T) scope == scope` identity.
                val qualified = qualifyType(e.type.toString())
                ensureTypeSort(qualified)
                SList(
                    SmtType.JAVA_OBJECT,
                    PatternSupport.resolvedCastType(e.type),
                    listOf(term.symbol("cast"), v, term.symbol(typeSortName(qualified)))
                )
            } else if (e.type !is com.github.javaparser.ast.type.ArrayType) {
                // preserve the reference cast term: contracts translate `(T) e`
                // with the same `cast` application, so the cast value keeps its
                // target Java type for field reads and alias identities
                val qualified = qualifyType(e.type.toString())
                ensureTypeSort(qualified)
                val jt = try {
                    e.calculateResolvedType()
                } catch (ex: Exception) {
                    try {
                        e.type.resolve()
                    } catch (ex2: Exception) {
                        PatternSupport.resolvedCastType(e.type)
                    }
                }
                val castTerm = SList(
                    SmtType.JAVA_OBJECT,
                    jt,
                    listOf(term.symbol("cast"), v, term.symbol(typeSortName(qualified)))
                )
                if (e.type.isReferenceType && v.smtType === SmtType.JAVA_OBJECT) {
                    // a successful reference cast yields a non-null reference (null
                    // fails the instanceof/type test), connecting cast-check and
                    // receiver null-check obligations
                    emit(
                        mode, guard,
                        term.impl(typeMatch(v, e.type), term.nonNull(castTerm))
                    )
                }
                castTerm
            } else {
                v
            }
        }

        is MethodCallExpr -> handleCall(e, guard, mode)

        is ObjectCreationExpr -> {
            // `new T(...)`: a fresh object of the (reference) sort. Constructor
            // arguments are evaluated (and captured, so the constructor's contract
            // can bind them to the parameters) for their side effects.
            val args = e.arguments.map { atom(it, guard, mode) }
            val obj = freshTemp(SmtType.JAVA_OBJECT, tryExprType(e))
            // Java `new` never returns null: axiomatize the fresh object as non-null
            // so the default-on `nullcheck` on a `new T().m(...)` receiver proves.
            emit(mode, guard, term.nonNull(obj))
            if (options.checkCast && obj.smtType === SmtType.JAVA_OBJECT) {
                // Bind typeof/instanceof so that `(T) new T(...)` casts are provable.
                val jt = try { e.calculateResolvedType() } catch (ex: Exception) { null }
                val name = (jt as? ResolvedReferenceType)?.qualifiedName
                    ?: if (e.type.isReferenceType) qualifyType(e.type) else null
                if (name != null && name.isNotEmpty()) {
                    ensureTypeSort(name)
                    val sort = term.symbol(typeSortName(name))
                    val typeofExpr = SList(null, null, listOf(term.symbol("typeof"), obj))
                    emit(
                        mode, guard,
                        term.list(null, SmtType.BOOL, term.symbol("="), typeofExpr, sort)
                    )
                    emit(
                        mode, guard,
                        term.list(null, SmtType.BOOL, term.symbol("instanceof"), obj, sort)
                    )
                }
            }
            // P2.1: a construction whose constructor is in this compilation unit and
            // carries a JML contract is a *contract call site*: the caller must
            // establish the constructor's requires, may assume its ensures, and may
            // assume the constructed class's invariant. Uncontracted constructors
            // (library classes, implicit constructors, contractless in-CU bodies —
            // mirroring the P1.3 "contractless-with-body keeps old behavior" carve-out)
            // keep the fresh-constant model: the object's fields are unconstrained,
            // which is a sound over-approximation of an unrefined construction.
            val ctor = try {
                findConstructor(e)
            } catch (ex: Exception) {
                null
            }
            if (ctor != null && ctor.contracts.isNotEmpty()) {
                constructorContract(e, args, obj, guard, mode, ctor)
            }
            obj
        }

        is ArrayCreationExpr -> {
            // P3.1: a multi-dimensional array (`new int[n][m]`) has one level per
            // dimension, but the model below only encodes the *first* one — the
            // element sort silently collapses to a 1-D array of the base type.
            // Reject instead of mis-modeling.
            if (e.levels.size > 1) {
                throw UnsupportedFeatureException(
                    "unsupported: multi-dimensional array creation ${describe(e)}: $e",
                    e.range.orElse(null)
                )
            }
            // `new T[]{e0, e1, ...}`: the initializer supplies both the length and
            // every element; bind one element store per value instead of leaving
            // the array unconstrained. The normalizer rewrites `T[] a = {...}` to
            // this shape, so declarations and explicit creations share the model.
            e.initializer.orElse(null)?.let { init ->
                return arrayInitializerValue(e, init.values, guard, mode)
            }
            // A fresh anonymous array constant whose length is bound to the first
            // (possibly symbolic) dimension; a negative size is a runtime error.
            val dimension = if (e.levels.isNotEmpty() && e.levels[0].dimension.isPresent) {
                e.levels[0].dimension.get()
            } else {
                null
            }
            val dimTerm = dimension?.let { promoteToModelInt(atom(it, guard, mode)) }
            if (options.checkNegativeArraySize && dimTerm != null) {
                addObligation(
                    "negative-array-size", "negative array size ${describe(e)}",
                    term.impl(
                        guard,
                        term.greaterOrEquals(dimTerm, zeroLike(dimTerm), true)
                    ),
                    mode, e
                )
            }
            translatorOf().createArray(
                tryExprType(e), arraySmtType(e), dimTerm
            ).also { assumeFreshArray(it) }
        }

        is ArrayAccessExpr -> {
            val arrayS: SExpr = atom((e as ArrayAccessExpr).name, guard, mode)
            // P4.2: arrays are ordinary references — reading `a[i]` on a possibly
            // null array is a runtime null-dereference (default check, like every
            // other dereference). `non_null` locations and `new T[...]` receivers
            // discharge the obligation.
            if (options.checkNull && (arrayS.smtType as? SmtType.Array) != null && arrayMayBeNull(e.name)) {
                addObligation(
                    "nullcheck", "dereference ${describe(e)}",
                    term.impl(guard, nonNullArray(arrayS)), mode, e
                )
            }
            val indexS: SExpr = promoteToModelInt(atom(e.index, guard, mode))
            checkIndex(e, arrayS, indexS, guard, mode)
            val elementType = (arrayS.smtType as? SmtType.Array)?.to ?: SmtType.INT
            // Carry the resolved element type so integer promotion can tell an
            // unsigned `char` (zero-extend) from a signed `byte`/`short`.
            term.select(elementType, elementJavaType(e, arrayS), arrayS, indexS)
        }

        is FieldAccessExpr -> {
            // `Float.NaN`, `Double.MIN_VALUE`, `Integer.MAX_VALUE`, … are primitive
            // constants of the language, not field reads of an object: substitute
            // the value before the receiver-based read/nullcheck paths.
            JavaConstants.resolve(e, translator)?.let { return it }
            if (e.scope is NameExpr) {
                val field = try {
                    e.resolve() as? ResolvedFieldDeclaration
                } catch (ex: Exception) {
                    null
                }
                if (field != null && field.isStatic) {
                    staticFieldRead(e, field)?.let { return it }
                }
            }
            // Dereferencing a null receiver is a runtime error; `this` is already
            // asserted non-null. P4.2: an array's `length` is a dereference too —
            // arrays are nullable references, so `a.length` on a possibly null
            // array carries a nullcheck obligation.
            val scopeExpr = e.scope
            val syntheticAccessor = (scopeExpr as? CastExpr)?.let { PatternSupport.isSyntheticPatternCast(it) } == true
            if (e.nameAsString == "length" && scopeExpr != null) {
                val scopeTerm = atom(scopeExpr, guard, mode)
                if (scopeTerm.smtType is SmtType.Array) {
                    if (options.checkNull && arrayMayBeNull(scopeExpr)) {
                        addObligation(
                            "nullcheck", "dereference ${describe(e)}",
                            term.impl(guard, nonNullArray(scopeTerm)), mode, e
                        )
                    }
                    return arrayLengthOf(scopeTerm)
                }
            }
            // A synthesized record-component accessor reads a receiver that the
            // match condition already proves an instance of the record type, so it
            // carries no user-facing dereference obligation.
            if (options.checkNull && scopeExpr != null) {
                if (scopeExpr is ThisExpr) {
                    translatorOf().tr(e)
                } else {
                    val scopeTerm = atom(scopeExpr, guard, mode)
                    if (!syntheticAccessor && scopeTerm.smtType === SmtType.JAVA_OBJECT) {
                        addObligation(
                            "nullcheck", "dereference ${describe(e)}",
                            term.impl(guard, term.nonNull(scopeTerm)), mode, e
                        )
                    }
                    fieldRead(scopeExpr, e, scopeTerm)
                }
            } else {
                translatorOf().tr(e)
            }
        }

        is StringLiteralExpr -> stringLiteralAllocator.term(e.asString())

        // A bare initializer has no type of its own; the supported positions
        // (`new T[]{...}` and `T[] a = {...}` via the normalizer) never reach
        // this case. Reject the remaining ones with a source-anchored diagnostic
        // instead of falling into the translator's missing visitor (NPE).
        is ArrayInitializerExpr -> throw UnsupportedFeatureException(
            "unsupported: array initializer in expression position ${describe(e)}: $e",
            e.range.orElse(null)
        )

        is NameExpr, is ThisExpr, is LiteralExpr, is JmlExpression ->
            translatorOf(exprGuard = guard, exprMode = mode).tr(e)

        else -> translatorOf(exprGuard = guard, exprMode = mode).tr(e)
    }

    private fun tempAssign(value: SExpr, guard: SExpr, mode: Mode, e: Expression): SExpr {
        val t = freshTemp(value.smtType ?: SmtType.INT, tryExprType(e))
        emit(mode, guard, equality(t, value))
        return t
    }

    //region runtime checks (Phase 3: bounded-verification parity)
    private fun checkDivision(e: BinaryExpr, divisor: SExpr, guard: SExpr, mode: Mode) {
        if (!options.checkDivision) return
        if (e.operator != BinaryExpr.Operator.DIVIDE && e.operator != BinaryExpr.Operator.REMAINDER) return
        // IEEE-754 division/remainder by zero is defined (`±Infinity` / `NaN`), not a
        // Java exception: emit no division-by-zero obligation for float/double.
        if (term.isFp(divisor.smtType)) return
        addObligation(
            "divbyzero",
            "division by zero ${describe(e)}",
            term.impl(guard, term.not(equality(divisor, zeroLike(divisor)))),
            mode,
            e
        )
    }

    private fun checkOverflow(e: BinaryExpr, left: SExpr, right: SExpr, guard: SExpr, mode: Mode) {
        if (!options.checkOverflow || options.mode != VerificationMode.BOUNDED) return
        // FP operations overflow to ±Infinity per IEEE-754 (defined), and the check
        // is a signed bit-vector predicate; skip float/double operands.
        if (term.isFp(left.smtType) || term.isFp(right.smtType)) return
        if (e.operator != BinaryExpr.Operator.PLUS &&
            e.operator != BinaryExpr.Operator.MINUS &&
            e.operator != BinaryExpr.Operator.MULTIPLY
        ) {
            return
        }
        addObligation(
            "overflow",
            "arithmetic overflow ${describe(e)}",
            term.impl(guard, term.not(fnApplyOverflow(e))),
            mode,
            e
        )
    }

    /**
     * Encodes "the operation [e] overflows its signed bit-vector type" using only
     * portable SMT-LIB bit-vector operators. The previous encoding used Z3's
     * overflow predicates `bvsaddo`/`bvssubo`/`bvsmulo`, which do not exist in
     * older Z3 releases (Ubuntu noble ships 4.8.12, where the query fails with
     * `unknown constant`). Instead, both operands are sign-extended to a width in
     * which the exact result cannot wrap (w+1 bits for +/- and 2w bits for *),
     * the operation is applied on the widened operands (the exact result, no
     * wrap-around) and natively at the original width (the Java wrap-around
     * result), and overflow is exactly the case where the sign-extension of the
     * wrapped result differs from the exact one.
     */
    private fun fnApplyOverflow(e: BinaryExpr): SExpr {
        val tr = translatorOf()
        val a0 = e.left.accept(tr, null)!!
        val b0 = e.right.accept(tr, null)!!
        // args arrive unpromoted (`e.left.accept` translates the raw operand); apply
        // Java's binary numeric promotion first so the width being checked is the
        // promoted one — a byte+byte sum can never overflow an int, so its overflow
        // check must not wrap at 8 bits.
        val (a, b) = translator.promote(e.operator, a0, b0)
        val width = (a.smtType as? SmtType.BitVec)?.width
            ?: (b.smtType as? SmtType.BitVec)?.width
            ?: throw RuntimeException(
                "overflow check requires bit-vector operands, got ${a.smtType}, ${b.smtType}"
            )
        // a wider width in which the exact signed operation cannot wrap: w+1 bits
        // for +/- and 2w bits for * (the signed product of two w-bit values always
        // fits in 2w bits).
        val exactWidth = if (e.operator == BinaryExpr.Operator.MULTIPLY) 2 * width else width + 1
        val wrapped = tr.translator.binary(e.operator, a, b)
        val exact = tr.translator.binary(
            e.operator,
            term.signExtend(a, exactWidth),
            term.signExtend(b, exactWidth),
        )
        return term.not(term.equality(exact, term.signExtend(wrapped, exactWidth)))
    }

    private fun checkIndex(e: ArrayAccessExpr, array: SExpr, index: SExpr, guard: SExpr, mode: Mode) {
        if (!options.checkIndex) return
        addObligation(
            "array-bound",
            "array bound ${describe(e)}",
            term.impl(
                guard,
                term.and(
                    term.greaterOrEquals(index, zeroLike(index), true),
                    term.lessThan(index, arrayLengthOf(array))
                )
            ),
            mode,
            e
        )
    }
    //endregion

    private fun tryExprType(e: Expression): ResolvedType? = try {
        e.calculateResolvedType()
    } catch (ex: Exception) {
        null
    }

    /**
     * The Java type of an element read `e`. A compound array assignment
     * (`a[i] /= 2`) normalizes to a binary expression over a *cloned*
     * [`ArrayAccessExpr`] that is detached from its compilation unit, so the
     * node's own resolution fails. Fall back to the array term's declared
     * component type (SSA versions keep the declared Java type) and then to the
     * syntactic array expression, so a `char[]` read still zero-extends instead
     * of being promoted as a signed 16-bit value.
     */
    private fun elementJavaType(e: ArrayAccessExpr, array: SExpr): ResolvedType? =
        tryExprType(e)
            ?: (array.javaType as? ResolvedArrayType)?.componentType
            ?: try {
                (e.name.calculateResolvedType() as? ResolvedArrayType)?.componentType
            } catch (ex: Exception) {
                null
            }

    /** The SMT array type of a `new T[..]` when the expression's resolved type is
     *  unavailable (the node is a detached copy, e.g. from a re-parented parsed
     *  fragment). Mirrors `translator.getType` on the array's resolved type: the
     *  element sort follows the mode (BV32..BV64 / FP in BOUNDED, Int / FP in
     *  UNBOUNDED — `float`/`double` are IEEE-754 in both modes) and so does the
     *  index sort (BV32 in BOUNDED — `bv$length` is declared over
     *  `(Array (_ BitVec 32) _)` — and Int in UNBOUNDED). */
    private fun arraySmtType(e: ArrayCreationExpr): SmtType {
        val t = e.elementType
        val element = when {
            !t.isPrimitiveType -> SmtType.JAVA_OBJECT

            t.asString() == "boolean" -> SmtType.BOOL

            t.asString() == "float" -> SmtType.FP32

            t.asString() == "double" -> SmtType.FP64

            options.mode != VerificationMode.BOUNDED -> SmtType.INT

            else -> when (t.asString()) {
                "byte" -> SmtType.BV8
                "short" -> SmtType.BV16
                "char" -> SmtType.BV16
                "long" -> SmtType.BV64
                else -> SmtType.BV32
            }
        }
        val index = if (options.mode == VerificationMode.BOUNDED) SmtType.BV32 else SmtType.INT
        return SmtType.Array(index, element)
    }

    /**
     * Binds a one-dimensional array initializer `{e0, e1, ...}` into an SMT array:
     * a fresh array whose length is the number of values, followed by one guarded
     * element store per value. Every store mirrors [execAssign]'s array-store path:
     * the length and the reference identity are framed across the store, and an
     * object-array element must be provably non-null (elements are non-null by
     * default in this engine). An empty initializer therefore yields a fresh array
     * of length zero, exactly like `new T[0]`.
     *
     * [convertTo] applies the element conversion, so an `int` literal element of a
     * `float[]`/`double[]` initializer is rounded to its FP sort (the IEEE-754
     * widening) instead of being stored as an integer.
     */
    private fun arrayInitializerValue(
        e: ArrayCreationExpr,
        values: List<Expression>,
        guard: SExpr,
        mode: Mode,
    ): SExpr {
        val type = arraySmtType(e)
        // an array creation always denotes an array sort; fail loudly instead of
        // silently skipping the element conversion if that ever changes
        val elementSort = requireNotNull(type as? SmtType.Array).to
        val length = translator.makeInt(java.math.BigInteger.valueOf(values.size.toLong()))
        var arr = translatorOf().createArray(tryExprType(e), type, length)
        assumeFreshArray(arr)
        for ((i, value) in values.withIndex()) {
            val vv = convertTo(atom(value, guard, mode), elementSort)
            if (options.checkNull && elementSort === SmtType.JAVA_OBJECT) {
                // anchor the obligation (and its `at line N`) on the offending
                // element: the synthesized ArrayCreationExpr of the declaration form
                // `T[] a = {...}` has no token range, but its elements keep theirs
                addObligation(
                    "nullcheck", "store non-null element ${describe(value)}",
                    term.impl(guard, term.nonNull(vv)), mode, value
                )
            }
            val index = translator.makeInt(java.math.BigInteger.valueOf(i.toLong()))
            val next = freshTemp(type)
            emitElementStoreFrame(guard, arr, next, index, vv, mode)
            arr = next
        }
        return arr
    }
    //endregion

    //region method calls
    private fun handleCall(call: MethodCallExpr, guard: SExpr, mode: Mode): SExpr {
        if (!resolvesToJavaMethod(call)) {
            datatypeEncoder?.let { encoder ->
                val tr: (Expression) -> SExpr = { e -> atom(e, guard, mode) }
                (
                    encoder.constructorTerm(call, tr)
                        ?: encoder.selectorTerm(call, tr)
                        ?: encoder.functionTerm(call, tr)
                )?.let {
                    return it
                }
            }
        }
        // `\invariant_for` / `\static_invariant_for` in a statement position (e.g.
        // `//@ assume \invariant_for(this);`) are folded invariant expressions, not
        // Java method calls; expand them before any call resolution.
        val callName = call.nameAsString
        if (callName == "\\invariant_for" || callName == "\\static_invariant_for") {
            val arg = call.arguments.firstOrNull()
            val recv = if (arg != null && arg !is ClassExpr) {
                try {
                    atom(arg, guard, mode)
                } catch (e: Exception) {
                    null
                }
            } else {
                null
            }
            return invariantForTerm(recv, arg, callName == "\\static_invariant_for") ?: term.makeTrue()
        }
        // `String.length()`-style model read under the string-index feature: the
        // runtime length is the uninterpreted `(stringLength s)` function instead of
        // an opaque contract-call result.
        if (options.checkStringIndex && call.arguments.isEmpty() && call.nameAsString == "length") {
            val scope = call.scope.orElse(null)
            if (isStringLike(scope)) {
                val recv = if (scope == null || scope is ThisExpr) {
                    term.makeThis()
                } else {
                    atom(scope, guard, mode)
                }
                if (options.checkNull && recv.smtType === SmtType.JAVA_OBJECT) {
                    addObligation(
                        "nullcheck", "dereference ${describe(call)}",
                        term.impl(guard, term.nonNull(recv)), mode, call
                    )
                }
                return stringLengthOf(recv)
            }
        }
        // P4.3: the abstract-string model handles common `String` operations under
        // the string-index feature — equals / charAt / codePointAt / concat /
        // indexOf / substring / startsWith / replace become model reads
        // (`steq`/`strval`/`strcat`/`strindex`/`strsub`/`strpre`/`strrep`)
        // instead of opaque unrefined library calls, so String-heavy methods
        // verify. Other String methods and methods without `--check-string-index`
        // keep the unrefined/contract behavior.
        if (options.checkStringIndex && call.nameAsString in stringModeledOps) {
            val scope = call.scope.orElse(null)
            val isStringMethod = try {
                call.resolve().declaringType().qualifiedName == "java.lang.String"
            } catch (e: Exception) {
                false
            }
            if (isStringMethod) {
                val recv = if (scope is ThisExpr) term.makeThis() else atom(scope, guard, mode)
                if (options.checkNull && recv.smtType === SmtType.JAVA_OBJECT) {
                    addObligation(
                        "nullcheck", "dereference ${describe(call)}",
                        term.impl(guard, term.nonNull(recv)), mode, call
                    )
                }
                // the modeled overloads all take primitives (chars / ints / a
                // single String search argument); translating arguments up front
                // mirrors the old single-argument path
                val args = call.arguments.map { atom(it, guard, mode) }
                fun paramTypes(): List<String> = try {
                    val m = call.resolve()
                    (0 until m.getNumberOfParams()).map { m.getParam(it).getType().describe() }
                } catch (e: Exception) {
                    emptyList()
                }
                when (call.nameAsString) {
                    "charAt", "codePointAt" -> if (call.arguments.size == 1) {
                        stringIndexChecker(call, listOf(args[0]), recv, guard, mode)
                        return strvalOf(recv, args[0])
                    }

                    "equals" -> if (call.arguments.size == 1) {
                        // String.equals(null) is false: the argument is always a
                        // reference (null-guarded), never a primitive
                        return term.and(term.nonNull(args[0]), steqOf(recv, args[0]))
                    }

                    "concat" -> if (call.arguments.size == 1) {
                        if (options.checkNull && args[0].smtType === SmtType.JAVA_OBJECT) {
                            addObligation(
                                "nullcheck", "null argument to ${describe(call)}",
                                term.impl(guard, term.nonNull(args[0])), mode, call
                            )
                        }
                        return strcatOf(recv, args[0], tryExprType(call))
                    }

                    "indexOf" -> if (call.arguments.size == 1) {
                        val p0 = paramTypes().firstOrNull()
                        if (p0 == "int" || p0 == "char") {
                            // a char literal/search value is a 16-bit bit-vector in
                            // BOUNDED mode; the model's codepoint parameter is the
                            // (32-bit) int sort
                            return strindexOf(recv, if (args[0].smtType === SmtType.BV16) convertTo(args[0], intSort) else args[0])
                        }
                        if (p0 == "java.lang.String") {
                            // `indexOf(String)` is substring search: the result is
                            // the first position where the argument occurs (`strfind`).
                            // As in Java (`s.indexOf(null)` throws NPE), the needle
                            // carries the same nullcheck obligation as concat's and
                            // startsWith's arguments
                            if (options.checkNull && args[0].smtType === SmtType.JAVA_OBJECT) {
                                addObligation(
                                    "nullcheck", "null argument to ${describe(call)}",
                                    term.impl(guard, term.nonNull(args[0])), mode, call
                                )
                            }
                            return strfindOf(recv, args[0])
                        }
                    }

                    "substring" -> {
                        val pt = paramTypes()
                        if (pt.size in 1..2 && pt.all { it == "int" }) {
                            // the bounds obligation against the receiver's model
                            // length (0 <= i <= j <= len) is emitted for both overloads
                            stringIndexChecker(call, args, recv, guard, mode)
                            return if (pt.size == 1) {
                                strsubOf(recv, args[0])
                            } else {
                                strsub2Of(recv, args[0], args[1])
                            }
                        }
                    }

                    "startsWith" -> if (paramTypes() == listOf("java.lang.String")) {
                        // `s.startsWith(null)` throws NPE in Java (JLS 15.12.4.4 +
                        // String.startsWith spec), so the prefix argument carries the
                        // same nullcheck obligation as `concat`'s argument
                        if (options.checkNull && args[0].smtType === SmtType.JAVA_OBJECT) {
                            addObligation(
                                "nullcheck", "null argument to ${describe(call)}",
                                term.impl(guard, term.nonNull(args[0])), mode, call
                            )
                        }
                        return strpreOf(recv, args[0])
                    }

                    "replace" -> {
                        val pt = paramTypes()
                        if (pt.size == 2 && pt.all { it == "char" }) {
                            // char replacement values are 16-bit bit-vectors in
                            // BOUNDED mode; the model's codepoints are the (32-bit)
                            // int sort
                            val a = if (args[0].smtType === SmtType.BV16) convertTo(args[0], intSort) else args[0]
                            val b = if (args[1].smtType === SmtType.BV16) convertTo(args[1], intSort) else args[1]
                            return strrepOf(recv, a, b)
                        }
                    }

                    "isEmpty" -> if (call.arguments.isEmpty()) {
                        // an empty string is exactly one whose model length is 0
                        return term.equality(
                            stringLengthOf(recv),
                            translator.makeInt(java.math.BigInteger.ZERO)
                        )
                    }

                    "contains" -> if (call.arguments.size == 1) {
                        val p0 = paramTypes().firstOrNull()
                        if (p0 == "java.lang.CharSequence" || p0 == "java.lang.String") {
                            // `s.contains(t)` is substring search (`strfind`): the
                            // argument occurs iff the first occurrence is >= 0. As
                            // in Java, a null argument throws (NPE), so it carries
                            // the same nullcheck obligation as indexOf(String).
                            if (options.checkNull && args[0].smtType === SmtType.JAVA_OBJECT) {
                                addObligation(
                                    "nullcheck", "null argument to ${describe(call)}",
                                    term.impl(guard, term.nonNull(args[0])), mode, call
                                )
                            }
                            return term.lessOrEquals(
                                translator.makeInt(java.math.BigInteger.ZERO),
                                strfindOf(recv, args[0]),
                                true
                            )
                        }
                    }
                }
            }
        }
        val strategy = options.callStrategy(call)
        // Prefer the declaration in the same compilation unit: it carries the JML
        // contracts. (The symbol solver may re-parse the file without JML processing.)
        // An unresolvable call is not an error of its own: the strategies below turn a
        // missing declaration into the documented unrefined-call behaviour (fail
        // loudly, or havoc when allowed), so the failure stays silent here.
        val decl = findDeclarationInCu(call)
            ?: try {
                call.resolve().toAst().orElse(null) as? com.github.javaparser.ast.body.MethodDeclaration
            } catch (e: Exception) {
                null
            }
        if (decl == null || decl.body.isEmpty) {
            return contractCall(call, guard, mode, decl)
        }
        return when (strategy) {
            CallStrategy.INLINE -> {
                if (inlineDepth < options.maxInlineDepth) inlineCall(call, guard, mode, decl) else contractCall(call, guard, mode, decl)
            }

            CallStrategy.CONTRACT -> contractCall(call, guard, mode, decl)
        }
    }

    /**
     * Finds the in-CU declaration a call binds to.
     *
     * The verified callable's compilation unit carries the JML contracts (the symbol
     * solver may re-parse the file without JML processing), so an in-CU callee is
     * preferred — but only the *resolved* overload may be used: matching by name and
     * arity alone bound `f(String)` to `f(int)`'s contract. When the resolver works,
     * the resolution must name a CU declaration (declaring type, name and parameter
     * types all match); when it fails, the name+arity fallback is only sound for a
     * unique candidate — an ambiguous one is rejected instead of guessing.
     *
     * Visible to the test source set (white-box): the varargs binding is only
     * provable here, since `call.resolve().toAst()` returns the same in-memory
     * JML-carrying declaration and the generated query alone cannot tell the two
     * paths apart.
     */
    internal fun findDeclarationInCu(call: MethodCallExpr): com.github.javaparser.ast.body.MethodDeclaration? {
        if (call.scope.isPresent) return null
        val cu = ctx.callable.findAncestor(com.github.javaparser.ast.CompilationUnit::class.java)
            .orElse(null) ?: return null
        val candidates = cu.findAll(com.github.javaparser.ast.body.MethodDeclaration::class.java)
            .filter { it.nameAsString == call.nameAsString && it !== ctx.callable }
        if (candidates.isEmpty()) return null
        val resolved = try {
            call.resolve()
        } catch (e: Exception) {
            null
        }
        if (resolved != null) {
            // a resolved call whose declaration is not in this CU (a library or
            // inherited method) has no in-CU contract to bind
            candidates.filter { sameDeclaration(it, resolved) }.singleOrNull()?.let { return it }
            // The AST parameter types are not always identical to the resolved ones
            // (a `int... xs` parameter is declared `int` but resolved as `int[]`), so
            // an exact type comparison can miss the declaration the resolver names.
            // The declaring type, name and arity still identify it when unique.
            return candidates.filter {
                sameDeclaringMethod(it, resolved) && it.parameters.size == call.arguments.size
            }.singleOrNull()
        }
        val byArity = candidates.filter { it.parameters.size == call.arguments.size }
        if (byArity.size > 1) {
            throw UnsupportedFeatureException(
                "ambiguous call `${describe(call)}`: the symbol solver cannot resolve it and " +
                    "${byArity.size} in-CU declarations named `${call.nameAsString}` have " +
                    "${call.arguments.size} parameter(s), so the callee's contract cannot be bound",
                call.range.orElse(null)
            )
        }
        return byArity.singleOrNull()
    }

    /** Whether [m] is the declaration [resolved] names: declaring type, name and
     *  parameter types (each compared by its resolved `describe()` text). */
    private fun sameDeclaration(
        m: com.github.javaparser.ast.body.MethodDeclaration,
        resolved: com.github.javaparser.resolution.declarations.ResolvedMethodDeclaration,
    ): Boolean {
        if (!sameDeclaringMethod(m, resolved)) return false
        for (i in m.parameters.indices) {
            val declared = try {
                m.parameters[i].type.resolve().describe()
            } catch (e: Exception) {
                return false
            }
            val expected = try {
                resolved.getParam(i).type.describe()
            } catch (e: Exception) {
                return false
            }
            // a varargs parameter is declared at its element type (`int... xs` is an
            // `int` parameter) but resolved as the array type (`int[]`)
            if (declared != expected && !(m.parameters[i].isVarArgs && "$declared[]" == expected)) return false
        }
        return true
    }

    /** Whether [m] and [resolved] agree on declaring type and name. */
    private fun sameDeclaringMethod(
        m: com.github.javaparser.ast.body.MethodDeclaration,
        resolved: com.github.javaparser.resolution.declarations.ResolvedMethodDeclaration,
    ): Boolean {
        if (m.nameAsString != resolved.name || m.parameters.size != resolved.numberOfParams) return false
        val declaringType = try {
            m.findAncestor(com.github.javaparser.ast.body.TypeDeclaration::class.java)
                .orElse(null)?.resolve()?.qualifiedName
        } catch (e: Exception) {
            null
        } ?: return false
        return declaringType == resolved.declaringType().qualifiedName
    }

    /** True if the receiver expression's resolved type is exactly one of the
     *  supported string classes (`java.lang.String`, `StringBuilder`,
     *  `StringBuffer`). `this` only qualifies when the enclosing class resolves to
     *  one of those types. */
    private fun isStringLike(scope: Expression?): Boolean {
        if (scope == null) return false
        val qualified = try {
            if (scope is ThisExpr) {
                ctx.enclosingType.resolve().qualifiedName
            } else {
                scope.calculateResolvedType().asReferenceType().qualifiedName
            }
        } catch (e: Exception) {
            null
        }
        return qualified == "java.lang.String" ||
            qualified == "java.lang.StringBuilder" ||
            qualified == "java.lang.StringBuffer"
    }

    /**
     * Emits the implicit bounds obligation for known `String`/`StringBuilder` index
     * methods (`charAt`, `codePointAt`, `substring(...)`) against the receiver's
     * model length `(stringLength recv)`. Bounded-mode comparisons stay on the
     * mode's `int` sort via [term.lessOrEquals]/[term.lessThan] sort dispatch.
     */
    private fun stringIndexChecker(
        call: MethodCallExpr, args: List<SExpr>, recv: SExpr, guard: SExpr, mode: Mode
    ) {
        val name = call.nameAsString
        val len = stringLengthOf(recv)
        val a0 = args.getOrNull(0)?.let { promoteToModelInt(it) }
        val a1 = args.getOrNull(1)?.let { promoteToModelInt(it) }
        val bounds: SExpr? = when (name) {
            "charAt", "codePointAt" -> if (a0 != null) {
                val zero = zeroLike(a0)
                term.and(term.lessOrEquals(zero, a0, true), term.lessThan(a0, len))
            } else {
                null
            }

            "substring" -> when {
                a0 != null && a1 == null -> {
                    val zero = zeroLike(a0)
                    term.and(
                        term.lessOrEquals(zero, a0, true),
                        term.lessOrEquals(a0, len, true)
                    )
                }

                a0 != null && a1 != null -> {
                    val zero = zeroLike(a0)
                    term.and(
                        term.and(
                            term.lessOrEquals(zero, a0, true),
                            term.lessOrEquals(a0, a1, true)
                        ),
                        term.lessOrEquals(a1, len, true)
                    )
                }

                else -> null
            }

            else -> null
        }
        if (bounds != null) {
            addObligation(
                "string-index", "string index bound ${describe(call)}",
                term.impl(guard, bounds), mode, call
            )
        }
    }

    /**
     * Assume the precondition (against the pre-call state), havoc the assignable
     * locations, then assume the postcondition against the *post-havoc* state — the
     * `ensures` clauses of a callee see the freshly havoced fields, exactly like the
     * callee body would. For calls `o.m(...)` on an explicit receiver, the callee's
     * `this` is bound to `o`, so contract clauses referring to `this` (and the
     * `assignable this.f` clause) act on the receiver's fields.
     */
    private fun contractCall(
        call: MethodCallExpr,
        guard: SExpr,
        mode: Mode,
        decl: com.github.javaparser.ast.body.MethodDeclaration?
    ): SExpr {
        // result variable
        val jRet = decl?.let { try { it.type.resolve() } catch (e: Exception) { null } }
        val sRet = safeType(jRet ?: tryExprType(call))
        val result = freshTemp(sRet, jRet)

        // Java evaluates the method's receiver expression before its arguments
        // (JLS 15.12.4); evaluate it once here so the checks, contract view and
        // unrefined-call havoc share the same term.
        val scope = call.scope.orElse(null)
        // P4.1: a call to a non-helper instance method is a *visible state*: the
        // receiver's class invariants must hold before the call (checked as an
        // obligation) and may be assumed again afterwards (the callee's own
        // visible-state discipline re-establishes them at its exit, where
        // `checkPostcondition` folds them).
        val callInvariant = callNeedsInvariant(scope, decl)
        var receiver: SExpr? =
            if (scope != null && scope !is ThisExpr && (decl?.isStatic != true)) {
                atom(scope, guard, mode)
            } else {
                null
            }
        var receiverPrefix: String? = if (receiver != null) "$scope." else null
        val args = call.arguments.map { atom(it, guard, mode) }

        if (options.checkNull && receiver != null && receiver.smtType === SmtType.JAVA_OBJECT) {
            addObligation(
                "nullcheck", "dereference ${describe(call)}",
                term.impl(guard, term.nonNull(receiver)), mode, call
            )
        }
        if (options.checkStringIndex) {
            val recvForString = if (scope != null && isStringLike(scope)) {
                receiver ?: term.makeThis()
            } else {
                null
            }
            if (recvForString != null) stringIndexChecker(call, args, recvForString, guard, mode)
        }

        // (P4.1) pre-call invariant check: at the visible state before the call, the
        // receiver's (or `this`'s) class invariants must hold — the callee's entry
        // assumption (`assumeClassInvariant`) is the caller's obligation here.
        if (callInvariant && decl != null) {
            val inv = callInvariantTerm(scope, receiver, decl)
            if (inv != null) {
                addObligation(
                    "invariant",
                    "class invariant at call to ${describe(call)}",
                    term.impl(guard, inv),
                    mode,
                    call
                )
            }
        }

        val contracts = decl?.contracts ?: NodeList<JmlContract>()
        JMLUtils.unroll(contracts)
        // The callee's spec cases stay separate (JML disjunction): each case i gives
        // `requires_i -> ensures_i`, the caller must establish the *union* of the
        // assignable clauses and may assume each case's ensures guarded by its own
        // requires. Merging clauses conjunctively would demand all requires and
        // assume all ensures — unsound for cases with distinct preconditions.
        val cases = contracts.toList()
        // A callee with explicit `signals`/`signals_only` clauses models an
        // exceptional outcome at the call site: a fresh call-outcome flag/value,
        // the per-case signals/signals_only assumptions, and a normal `ensures`
        // that only applies when the call did not throw. Without such clauses the
        // residual default stays the old normal-completion behavior (see the
        // module README) — we do not silently change every call.
        val calleeHasSignals = cases.any { c ->
            c.clauses.any { clause ->
                when (clause) {
                    is JmlSignalsClause -> clause.kind.value in SIGNALS
                    is JmlSignalsOnlyClause -> clause.kind.value in SIGNALS_ONLY
                    else -> false
                }
            }
        }

        /** Rebinds the callee's `this` (and its declaring class's instance fields) to
         *  the receiver. */
        fun bindReceiver(map: HashMap<String, SExpr>) {
            val calleeDecl = decl ?: return
            val recv = receiver ?: if (!calleeDecl.isStatic) env["this"] else null
            if (recv == null) return
            map["this"] = recv
            val prefix = receiverPrefix ?: if (recv === env["this"]) "this." else null
            if (prefix != null) {
                for ((k, v) in env) {
                    if (k.startsWith(prefix)) {
                        map["this." + k.removePrefix(prefix)] = v
                    }
                }
            }
            // Identity-keyed field maps are shared with the callee; expose every
            // instance field of the callee's declaring class as `this.<field>`
            // (and its map) so bare field names in the callee contract resolve to
            // the callee class's fields, not caller locals.
            val declaredFields = declaringClassOf(calleeDecl)?.let { fieldsWithGhosts(it) }.orEmpty()
            for (fd in declaredFields) {
                if (fd.isStatic) continue
                for (v in fd.variables) {
                    if (v.type is com.github.javaparser.ast.type.ArrayType) continue
                    val fname = v.nameAsString
                    val jType = try { resolveType(v.type) } catch (e: Exception) { null }
                    val sType = jType?.let { safeType(it) } ?: try {
                        fieldSelectorType(recv, prefix?.removeSuffix(".") ?: "this", fname).second
                    } catch (e: Exception) {
                        continue
                    }
                    if (sType is SmtType.Array) continue
                    val mapKey = fieldMapKey(fname, sType)
                    val liveMap = env[mapKey]
                    if (liveMap != null) {
                        map[mapKey] = liveMap
                        map["this.$fname"] = term.select(sType, jType, liveMap, recv)
                    } else if (!map.containsKey("this.$fname")) {
                        // a field of another receiver has no flat caller slot: create
                        // the shared base map on demand so the read is well-defined
                        declareFieldMap(mapKey, sType)
                        val mv = env[mapKey] ?: continue
                        map[mapKey] = mv
                        map["this.$fname"] = term.select(sType, jType, mv, recv)
                    }
                }
            }
        }

        /** Maps a callee location key to the caller's key for receiver-bound calls. */
        fun callerKey(key: String): String =
            if (receiverPrefix != null && key.startsWith("this.")) {
                receiverPrefix + key.removePrefix("this.")
            } else {
                key
            }

        fun havocKey(locKey: String) {
            val target = callerKey(locKey)
            // a havoced array location may hold an allocation of any component type
            arrayComponentTypes.remove(target)
            // `assignable this.f` on a scalar/object field refreshes the map entry
            // as well (the map is declared on demand when the caller never touched
            // it): for a receiver-bound call the callee's assignable clause acts on
            // the receiver object, and for a plain `assignable this.f` / `assignable
            // f` on the enclosing instance it refreshes `this`'s slot — so the
            // callee's `ensures` clauses and the caller's post-call reads agree on
            // the map value.
            if (locKey.startsWith("this.") && !isFieldMapKey(locKey)) {
                val fieldName = target.substringAfterLast('.')
                val recv = receiver ?: env["this"]
                // the field's sort comes from the *receiver's* type: for a
                // receiver-bound call (`o.m()`) the callee's `this.f` denotes `o.f`,
                // not the enclosing instance's field of the same name (a field name
                // can exist in both classes with different sorts)
                val scopeText = receiverPrefix?.removeSuffix(".") ?: "this"
                if (recv != null && recv.smtType === SmtType.JAVA_OBJECT) {
                    val sType = fieldSelectorType(recv, scopeText, fieldName).second
                    if (sType !is SmtType.Array) {
                        val mapKey = fieldMapKey(fieldName, sType)
                        // A frame entry havocs the receiver's field even when the
                        // caller never touched it: declare the base map first so it
                        // stays the pre-state (a later `\old(o.f)` read must not see
                        // this post-state version).
                        if (!env.containsKey(mapKey)) declareFieldMap(mapKey, sType)
                        val fresh = freshTemp(sType, null)
                        fieldMapStore(fieldName, sType, recv, fresh, term.makeTrue(), mode)
                    }
                }
            }
            val type = envTypes[target] ?: return
            declareHavocConst(target, type)
        }

        // (P1.3) unrefined callee: a call the caller cannot refine with — no
        // declaration at all (hence no body and no JML contract), or a bodyless
        // native/abstract method without a contract. Default: fail loudly instead of
        // silently treating the result as an unconstrained constant while assuming
        // the call touched nothing (unsound). With --allow-unrefined-calls, havoc
        // the caller-visible frame (this.*, arrays, field maps — the \everything
        // path) so the call is over-approximated instead of guessed.
        fun havocEverything() {
            for (key in env.keys.toList()) {
                if (key.startsWith("this.") || envTypes[key] is SmtType.Array || isFieldMapKey(key)) {
                    havocKey(key)
                }
            }
        }
        val unrefinedCallee =
            "its callee has no JML contract and no body to inline; failing loudly instead of " +
                "guessing its behavior. Refine the call with a JML contract (or a body) or rerun " +
                "with --allow-unrefined-calls to havoc the caller-visible frame"
        if (decl == null) {
            if (!options.allowUnrefinedCalls) {
                throw IllegalStateException(
                    "VCG: call to ${describe(call)} could not be resolved and $unrefinedCallee"
                )
            }
            recordEverythingWrite(call, guard, mode)
            havocEverything()
            return result
        }
        if (cases.isEmpty() && decl.body.isEmpty) {
            if (!options.allowUnrefinedCalls) {
                throw IllegalStateException(
                    "VCG: call to ${describe(call)} (${decl.nameAsString}): $unrefinedCallee"
                )
            }
            recordEverythingWrite(call, guard, mode)
            havocEverything()
            return result
        }

        /** The callee view of the environment: callee-visible globals/maps, params,
         *  result and receiver fields — never a copy of caller locals. */
        fun calleeView(): HashMap<String, SExpr> {
            val m = HashMap<String, SExpr>()
            val keepThis = receiver == null || receiver === env["this"]
            val declaredStatics = (
                declaringClassOf(decl)?.let { fieldsWithGhosts(it) }.orEmpty() +
                    fieldsWithGhosts(ctx.enclosingType)
                )
                .filter { it.isStatic }
                .flatMap { f -> f.variables.map { it.nameAsString } }
                .toSet()
            for ((k, v) in env) {
                when {
                    isFieldMapKey(k) -> m[k] = v

                    k == "this" -> if (keepThis) m[k] = v

                    k.startsWith("this.") -> {
                        if (keepThis && k.removePrefix("this.").indexOf('.') < 0) m[k] = v
                    }

                    k.startsWith("$") -> {}

                    k in declaredLocals -> {}

                    k in declaredStatics -> m[k] = v

                    else -> {}
                }
            }
            decl.parameters.forEachIndexed { i, p ->
                if (i < args.size) {
                    // Reference-typed parameters (arrays/objects) are passed by
                    // reference and may alias an `assignable` location that was
                    // havoced in (b): bind them to the *post-havoc* value of the
                    // argument's own caller location so the callee's `ensures` is
                    // assumed against the state the caller will observe after the
                    // call. Scalar parameters stay by value.
                    //
                    // The lookup must go through the *argument*, never through the
                    // callee's parameter name: the name only coincides with the
                    // caller's variable when the two happen to be spelled alike, and
                    // a same-named but unrelated caller variable would otherwise be
                    // substituted for the argument (the clause would be about the
                    // wrong object).
                    val pj = try { p.type.resolve() } catch (e: Exception) { null }
                    val byRef = pj?.isArray == true || pj?.isReferenceType == true
                    val callerValue =
                        if (byRef) callerKeyOf(call.arguments[i])?.let { env[it] } else null
                    val usable = callerValue?.takeIf {
                        // a reference-sorted value of the parameter's own sort (the
                        // array element sort must not be crossed, or the term is
                        // ill-sorted)
                        pj == null || it.smtType?.toString() == safeType(pj).toString()
                    }
                    m[p.nameAsString] = usable ?: convertArgument(args[i], pj)
                }
            }
            m[ExprTranslator.RESULT] = result
            bindReceiver(m)
            return m
        }

        // (a) precondition against the pre-call state: the caller must establish the
        // disjunction of the per-case requires (at least one spec case applies). A
        // case without a requires clause always applies, making the disjunction `true`.
        // The call's pre-state: the callee's `\old(...)` denotes it (not the
        // caller's entry state), with the callee parameters bound to the arguments.
        val preView = calleeView()
        val trPre = translatorOf(envOverride = preView, oldOverride = preView)
        val caseRequires = mutableListOf<List<SExpr>>()
        for (c in cases) {
            caseRequires += clauseExprs(c, REQUIRES).map { trPre.tr(it) }
        }
        val forcedCases = cases.filter { clauseExprs(it, REQUIRES).isNotEmpty() }
        if (cases.isNotEmpty() && forcedCases.size == cases.size) {
            val disjunction = caseRequires
                .map { r -> r.reduce { a, b -> term.and(a, b) } }
                .reduce { a, b -> term.or(a, b) }
            addObligation(
                "precondition",
                "precondition of ${decl.nameAsString}",
                term.impl(guard, disjunction),
                mode
            )
        }
        // (b) havoc the assignable locations (union over all cases, in the caller's
        // environment). Each callee location is rebound to the caller state: callee
        // parameters by their already-evaluated argument SExprs, `this` by the
        // receiver. Unsupported shapes reject loudly; no entry is silently dropped.
        // Per spec case a missing assignable clause means the JML default
        // `\everything`. The call-site frame is the union over the cases, so any
        // case without a frame (or with `\everything`) widens the havoc to the
        // whole caller-visible frame.
        val caseAssignables = cases.map { clauseExprs(it, ASSIGNABLE) }
        val assignable = caseAssignables.flatten()
        val beforeHavoc = LinkedHashMap(env)
        if (
            cases.isEmpty() || caseAssignables.any { it.isEmpty() || it.any { e -> isEverythingFrame(e) } }
        ) {
            // Validate every explicit frame shape even though \everything already
            // covers the whole caller state: unsupported shapes must reject.
            for (loc in assignable) {
                if (isNothingFrame(loc) || isEverythingFrame(loc)) continue
                if (unwrapFrameExpr(loc) is ArrayAccessExpr) continue
                havocCalleeAssignable(loc, call, args, decl, receiver, receiverPrefix, mode)
            }
            // A default (no assignable clause) or explicit \everything callee frame
            // may write any caller-visible location: the caller's own frame must be
            // \everything (or absent, which is the same default).
            recordEverythingWrite(call, guard, mode)
            // \everything in any case, or no assignable clause at all: havoc all
            // fields and arrays.
            for (key in env.keys.toList()) {
                if (key.startsWith("this.") || envTypes[key] is SmtType.Array || isFieldMapKey(key)) {
                    havocKey(key)
                }
            }
        } else {
            // Element and range entries of one array (`a[i], a[j]`, `a[lo .. hi]`)
            // are havocked together: the array gets one fresh value whose elements
            // outside every entry keep their pre-call values. The indices and bounds
            // are the callee's, evaluated in the call's pre-state.
            val elementFrames = LinkedHashMap<String, MutableList<((SExpr) -> SExpr)?>>()
            for (loc in assignable) {
                if (isNothingFrame(loc)) continue
                val element = unwrapFrameExpr(loc) as? ArrayAccessExpr
                if (element == null) {
                    havocCalleeAssignable(loc, call, args, decl, receiver, receiverPrefix, mode)
                    recordCalleeFrameFieldWrites(loc, call, decl, receiverPrefix, guard, mode)
                    continue
                }
                val key = arrayBaseCallerKey(element, call, args, decl, receiverPrefix) ?: continue
                val index = element.index
                val range = rangeOf(index)
                val within: ((SExpr) -> SExpr)? = when {
                    index is NameExpr && index.nameAsString == "*" -> null

                    range != null -> {
                        val lo = trPre.tr(range.left)
                        val hi = trPre.tr(range.right)
                        fun(k: SExpr): SExpr = inRange(k, lo, hi)
                    }

                    else -> {
                        val i = trPre.tr(index)
                        fun(k: SExpr): SExpr = equality(k, i)
                    }
                }
                elementFrames.getOrPut(key) { ArrayList() }.add(within)
                // The callee may write these elements: they must lie in the verified
                // method's own frame (and a loop contract's). An arbitrary element of
                // the entry is a fresh index constrained by the entry.
                (envTypes[key] as? SmtType.Array)?.let { arrType ->
                    val k = freshTemp(arrType.from, null)
                    val g = if (within == null) guard else term.and(guard, within(k))
                    recordHeapWriteAt(key, isArray = true, index = k, origin = call, guard = g, mode = mode)
                }
            }
            for ((key, frames) in elementFrames) {
                val old = env[key]
                havocCallerKey(key, mode = mode)
                val new = env[key]
                if (old == null || new == null) continue
                preserveArrayShape(old, new, mode)
                if (frames.any { it == null }) continue
                val type = old.smtType as? SmtType.Array ?: continue
                val k = term.variable(type.from, null, "frame_k")
                val changed = frames.map { it!!(k) }.reduce { a, b -> term.or(a, b) }
                emit(
                    mode, guard,
                    term.forall(
                        listOf(term.binder(type.from, "frame_k")),
                        term.impl(
                            term.not(changed),
                            equality(term.select(type.to, null, new, k), term.select(type.to, null, old, k))
                        )
                    )
                )
            }
        }
        // The havoc happens only when the call is executed: a call in a
        // short-circuited operand (`b && f()`) or on a dead path keeps the state.
        for ((key, now) in if (isTrueTerm(guard)) emptyMap() else env) {
            // a field map first declared by this havoc was its base before it
            val before = beforeHavoc[key] ?: fieldMapBase[key] ?: continue
            if (now === before || now.smtType.toString() != before.smtType.toString()) continue
            emitPhi(mode, term.impl(term.not(guard), equality(now, before)))
        }
        // Call-outcome state. A callee with explicit signals clauses may throw, so
        // the caller gets a fresh exceptional-completion flag and thrown value: the
        // following statements are then reachable only when `!$exc` (effectiveGuard
        // filters on it) and a surrounding try/catch sees the call's exception. On a
        // live call the flag is nondeterministic; `signals_only` narrows it below.
        // A dead call (guard false) keeps the previous flag/value via the phi.
        var callExc: SExpr? = null
        var callExcVal: SExpr? = null
        if (calleeHasSignals) {
            val prevExc = env[ExprTranslator.EXC] ?: term.makeFalse()
            val throws = freshTemp(SmtType.BOOL)
            val exc = freshVersion(ExprTranslator.EXC, SmtType.BOOL)
            emitPhi(mode, equality(exc, phiIt(guard, throws, prevExc)))
            val prevVal = env[ExprTranslator.EXCVAL] ?: term.makeNull()
            val thrownVal = freshTemp(SmtType.JAVA_OBJECT)
            val excVal = freshVersion(ExprTranslator.EXCVAL, SmtType.JAVA_OBJECT)
            emitPhi(mode, equality(excVal, phiIt(guard, thrownVal, prevVal)))
            callExc = exc
            callExcVal = excVal
        }
        val normalCompletion = callExc?.let { term.not(it) }
        // (c) assume the postcondition against the post-havoc state: for each spec
        // case i, assume `requires_i (pre-state) -> ensures_i (post-state)`. The
        // guard anchors on the *pre-call* values of the requires, so a case whose
        // precondition failed before the call commits the callee to nothing. The
        // `ensures` is a *normal-exit* postcondition: a callee with signals clauses
        // may throw, so it is only assumed together with `!$exc`.
        val trPost = translatorOf(
            envOverride = calleeView(),
            oldOverride = preView,
            arrayEqualityImpliesContent = true,
        )
        for ((i, c) in cases.withIndex()) {
            val posts = clauseExprs(c, ENSURES)
            if (posts.isEmpty()) continue
            val post = posts.map { trPost.tr(it) }.reduce { a, b -> term.and(a, b) }
            var ante = caseRequires[i].reduceOrNull { a, b -> term.and(a, b) }
            if (normalCompletion != null) {
                ante = if (ante == null) normalCompletion else term.and(ante, normalCompletion)
            }
            emit(mode, guard, if (ante == null) post else term.impl(ante, post))
        }
        // (d) per spec case, assume the callee's signals/signals_only clauses on the
        // exceptional path. The case's pre-state `requires` guards the assumption
        // exactly as it guards `ensures`: a case whose precondition failed before the
        // call commits the callee to nothing.
        if (calleeHasSignals && callExc != null && callExcVal != null) {
            val exc = callExc
            val excVal = callExcVal
            for ((i, c) in cases.withIndex()) {
                val req = caseRequires[i].reduceOrNull { a, b -> term.and(a, b) }
                /** `req /\ extra` for this case (or just `extra` without requires). */
                fun premise(extra: SExpr): SExpr =
                    if (req == null) extra else term.and(req, extra)
                for (clause in c.clauses) {
                    if (clause !is JmlSignalsClause || clause.kind.value !in SIGNALS) continue
                    val type = clause.parameter.type
                    // `signals (\nothing e) P` matches no escaping exception: vacuous.
                    if (isJmlKeywordType(type, "\\nothing")) continue
                    val typeGuard =
                        if (isJmlKeywordType(type, "\\everything")) {
                            term.makeTrue()
                        } else {
                            typeMatch(excVal, type)
                        }
                    // the clause's exception parameter denotes the thrown value
                    val bound = HashMap(calleeView())
                    bound[clause.parameter.nameAsString] = excVal
                    val post = translatorOf(envOverride = bound, oldOverride = preView).tr(clause.expression)
                    emit(mode, guard, term.impl(premise(term.and(exc, typeGuard)), post))
                }
                val onlyClauses = c.clauses.filterIsInstance<JmlSignalsOnlyClause>()
                    .filter { it.kind.value in SIGNALS_ONLY }
                if (onlyClauses.isEmpty()) continue
                // the union of every listed type is the permitted exception set
                var allowed: SExpr? = null // null = the empty set
                var unbounded = false
                for (clause in onlyClauses) {
                    for (type in clause.types) {
                        if (isJmlKeywordType(type, "\\everything")) {
                            unbounded = true
                        } else if (!isJmlKeywordType(type, "\\nothing")) {
                            val match = typeMatch(excVal, type)
                            allowed = if (allowed == null) match else term.or(allowed, match)
                        }
                    }
                }
                if (unbounded) continue
                // `signals_only \nothing` forbids an exceptional exit; a type list
                // restricts the thrown value to one of the listed types.
                val restriction =
                    if (allowed == null) term.not(exc) else term.impl(exc, allowed)
                emit(mode, guard, premise(restriction))
            }
        }
        // (P4.1) post-call assume: the callee re-established the class invariants at
        // its exit (its own `checkPostcondition` obligation), so the caller may
        // assume them again — folded against the post-havoc state.
        if (callInvariant && decl != null) {
            val inv = callInvariantTerm(scope, receiver, decl)
            if (inv != null) emit(mode, guard, inv)
        }
        return result
    }

    /**
     * The in-CU `ConstructorDeclaration` behind `new T(...)`, or `null` for library
     * constructors and implicit default constructors (which cannot carry a JML
     * contract). Prefers the symbol solver's resolution (exact overload); falls back
     * to a same-CU search by resolved qualified type name and arity.
     */
    private fun findConstructor(e: ObjectCreationExpr): ConstructorDeclaration? {
        try {
            val ast = e.resolve().toAst().orElse(null) as? ConstructorDeclaration
            if (ast != null) return ast
        } catch (ex: Exception) {
            // fall through to the same-CU search
        }
        val qn = try {
            (e.calculateResolvedType() as? ResolvedReferenceType)?.qualifiedName
        } catch (ex: Exception) {
            null
        } ?: return null
        val cu = ctx.callable.findAncestor(CompilationUnit::class.java).orElse(null) ?: return null
        return cu.findAll(ConstructorDeclaration::class.java).firstOrNull { cd ->
            cd.parameters.size == e.arguments.size && try {
                cd.findAncestor(ClassOrInterfaceDeclaration::class.java)
                    .orElse(null)?.resolve()?.qualifiedName == qn
            } catch (ex: Exception) {
                false
            }
        }
    }

    /**
     * Applies a contracted constructor at its creation site (P2.1). The fresh object
     * is the callee view's `this` (constructor contracts speak about the object being
     * built); the caller must establish the *disjunction* of the per-case `requires`,
     * may assume each case's `ensures` guarded by its own (pre-state) `requires`, and
     * may assume the constructed class's class invariant — a constructor contract
     * establishes it, exactly as `checkPostcondition` folds it into the constructor's
     * own verification obligation.
     */
    private fun constructorContract(
        creation: ObjectCreationExpr,
        args: List<SExpr>,
        obj: SExpr,
        guard: SExpr,
        mode: Mode,
        ctor: ConstructorDeclaration,
    ) {
        JMLUtils.unroll(ctor.contracts)
        val cases = ctor.contracts.toList()
        if (cases.isEmpty()) return

        /** The callee view of the creation: globals/maps + params + the fresh `this`. */
        fun ctorView(): HashMap<String, SExpr> {
            val m = HashMap<String, SExpr>()
            val declaredStatics = ctor.findAncestor(ClassOrInterfaceDeclaration::class.java)
                .orElse(null)?.let { fieldsWithGhosts(it) }.orEmpty()
                .filter { it.isStatic }
                .flatMap { f -> f.variables.map { it.nameAsString } }
                .toSet()
            for ((k, v) in env) {
                when {
                    isFieldMapKey(k) -> m[k] = v
                    k.startsWith("$") -> {}
                    k in declaredLocals -> {}
                    k in declaredStatics -> m[k] = v
                    isStaticFieldOfEnclosing(k) && k in declaredStatics -> m[k] = v
                    else -> {}
                }
            }
            m.keys.removeAll(patternOverlayKeys)
            m["this"] = obj
            // expose the constructed object's fields: every scalar/object field of
            // the constructor's class reads as `select(map, obj)` in the contract
            // clauses. The maps are declared eagerly, so the clauses' reads and the
            // caller's post-construction reads share the same select terms
            // regardless of translation order (a bare/`this.` field otherwise falls
            // back to the flat-`this` slot of the *enclosing* method, or to an
            // unknown constant).
            val cls = ctor.findAncestor(ClassOrInterfaceDeclaration::class.java).orElse(null)
            if (cls != null) {
                for (fd in fieldsWithGhosts(cls)) {
                    if (fd.isStatic) continue
                    for (v in fd.variables) {
                        val fname = v.nameAsString
                        val sType = try {
                            envTypes["this.$fname"] ?: safeType(resolveType(v.type))
                        } catch (e: Exception) {
                            continue
                        }
                        if (sType is SmtType.Array) continue
                        val mkey = fieldMapKey(fname, sType)
                        if (env[mkey] == null) declareFieldMap(mkey, sType)
                        val mv = env[mkey] ?: continue
                        m["this.$fname"] = term.select(sType, null, mv, obj)
                    }
                }
            }
            ctor.parameters.forEachIndexed { i, p ->
                if (i < args.size) m[p.nameAsString] = args[i]
            }
            return m
        }

        // (a) precondition against the pre-state: the caller must establish the
        // disjunction of the per-case requires (at least one spec case applies).
        val ctorPreView = ctorView()
        val trPre = translatorOf(envOverride = ctorPreView, oldOverride = ctorPreView)
        val caseRequires = cases.map { c -> clauseExprs(c, REQUIRES).map { trPre.tr(it) } }
        val forcedCases = cases.filterIndexed { i, _ -> caseRequires[i].isNotEmpty() }
        if (cases.isNotEmpty() && forcedCases.size == cases.size) {
            val disjunction = caseRequires
                .map { r -> r.reduce { a, b -> term.and(a, b) } }
                .reduce { a, b -> term.or(a, b) }
            addObligation(
                "precondition",
                "precondition of constructor ${describe(creation)}",
                term.impl(guard, disjunction),
                mode,
                creation
            )
        }
        // (b) havoc the assignable locations (union over all cases). The fresh
        // object's own state (`this.f`, bare fields) is already unconstrained, so
        // only *aliasable* caller-visible state named in the assignable clauses is
        // refreshed. No assignable clause / `\everything` (the JML default) means the
        // constructor may touch anything reachable — mirror contractCall.
        val caseAssignables = cases.map { clauseExprs(it, ASSIGNABLE) }
        val assignable = caseAssignables.flatten()
        val ctorEverything = caseAssignables.any { it.isEmpty() || it.any { e -> isEverythingFrame(e) } }
        if (ctorEverything) {
            recordEverythingWrite(creation, guard, mode)
            for (key in env.keys.toList()) {
                if (key.startsWith("this.") || envTypes[key] is SmtType.Array || isFieldMapKey(key)) {
                    havocCallerKey(key, mode = mode)
                }
            }
        } else {
            for (loc in assignable) {
                if (isNothingFrame(loc)) continue
                havocCtorLocation(loc, creation, args, ctor, mode)
                recordCtorFrameWrites(loc, creation, args, ctor, guard, mode)
            }
        }
        // A constructor with explicit signals/signals_only clauses may exit
        // exceptionally: model the fresh exceptional outcome flag/value exactly
        // like a contract call (normal ensures/invariant assumptions are guarded by
        // `!$exc`, the clauses are assumed on the exceptional path).
        val ctorHasSignals = cases.any { c ->
            c.clauses.any { clause ->
                when (clause) {
                    is JmlSignalsClause -> clause.kind.value in SIGNALS
                    is JmlSignalsOnlyClause -> clause.kind.value in SIGNALS_ONLY
                    else -> false
                }
            }
        }
        var ctorExc: SExpr? = null
        var ctorExcVal: SExpr? = null
        if (ctorHasSignals) {
            val prevExc = env[ExprTranslator.EXC] ?: term.makeFalse()
            val throws = freshTemp(SmtType.BOOL)
            val exc = freshVersion(ExprTranslator.EXC, SmtType.BOOL)
            emitPhi(mode, equality(exc, phiIt(guard, throws, prevExc)))
            val prevVal = env[ExprTranslator.EXCVAL] ?: term.makeNull()
            val thrownVal = freshTemp(SmtType.JAVA_OBJECT)
            val excVal = freshVersion(ExprTranslator.EXCVAL, SmtType.JAVA_OBJECT)
            emitPhi(mode, equality(excVal, phiIt(guard, thrownVal, prevVal)))
            ctorExc = exc
            ctorExcVal = excVal
        }
        val normalCompletion = ctorExc?.let { term.not(it) }
        // (c) assume each case's ensures (same pre-state-requires guard discipline as
        // contractCall), then the constructed class's invariant, which a valid
        // constructor contract guarantees and its verification re-establishes.
        val trPost = translatorOf(
            envOverride = ctorView(),
            oldOverride = ctorPreView,
            arrayEqualityImpliesContent = true,
        )
        for ((i, c) in cases.withIndex()) {
            val posts = clauseExprs(c, ENSURES)
            if (posts.isEmpty()) continue
            val post = posts.map { trPost.tr(it) }.reduce { a, b -> term.and(a, b) }
            val req = caseRequires[i].reduceOrNull { a, b -> term.and(a, b) }
            var assume = if (req == null) post else term.impl(req, post)
            if (normalCompletion != null) {
                assume = if (req == null) {
                    term.impl(normalCompletion, post)
                } else {
                    term.impl(req, term.impl(normalCompletion, post))
                }
            }
            emit(mode, guard, assume)
        }
        if (ctorHasSignals && ctorExc != null && ctorExcVal != null) {
            val exc = ctorExc
            val excVal = ctorExcVal
            for ((i, c) in cases.withIndex()) {
                val req = caseRequires[i].reduceOrNull { a, b -> term.and(a, b) }
                fun premise(extra: SExpr): SExpr =
                    if (req == null) extra else term.and(req, extra)
                for (clause in c.clauses) {
                    if (clause !is JmlSignalsClause || clause.kind.value !in SIGNALS) continue
                    val type = clause.parameter.type
                    if (isJmlKeywordType(type, "\\nothing")) continue
                    val typeGuard =
                        if (isJmlKeywordType(type, "\\everything")) {
                            term.makeTrue()
                        } else {
                            typeMatch(excVal, type)
                        }
                    val bound = ctorView()
                    bound[clause.parameter.nameAsString] = excVal
                    val post = translatorOf(envOverride = bound, oldOverride = ctorPreView).tr(clause.expression)
                    emit(mode, guard, term.impl(premise(term.and(exc, typeGuard)), post))
                }
                val onlyClauses = c.clauses.filterIsInstance<JmlSignalsOnlyClause>()
                    .filter { it.kind.value in SIGNALS_ONLY }
                if (onlyClauses.isEmpty()) continue
                var allowed: SExpr? = null
                var unbounded = false
                for (clause in onlyClauses) {
                    for (type in clause.types) {
                        if (isJmlKeywordType(type, "\\everything")) {
                            unbounded = true
                        } else if (!isJmlKeywordType(type, "\\nothing")) {
                            val match = typeMatch(excVal, type)
                            allowed = if (allowed == null) match else term.or(allowed, match)
                        }
                    }
                }
                if (unbounded) continue
                val restriction = if (allowed == null) term.not(exc) else term.impl(exc, allowed)
                emit(mode, guard, premise(restriction))
            }
        }
        val inv = invariantForTerm(obj, creation, isStatic = false)
        if (inv != null) {
            val g = if (normalCompletion != null) term.and(guard, normalCompletion) else guard
            emit(mode, g, inv)
        }
    }

    /**
     * Records the caller-visible heap writes implied by one constructor contract
     * frame entry. The constructed object's own fields (`this.f`, bare fields of
     * the constructed class) are fresh state and do not need to be covered by the
     * caller's frame; fields of aliased arguments (`p.f`), caller arrays and
     * tracked static fields do.
     */
    private fun recordCtorFrameWrites(
        loc: Expression,
        creation: ObjectCreationExpr,
        args: List<SExpr>,
        ctor: ConstructorDeclaration,
        guard: SExpr,
        mode: Mode,
    ) {
        if (!trackHeapWrites) return
        val u = unwrapFrameExpr(loc)
        val cls = ctor.findAncestor(ClassOrInterfaceDeclaration::class.java).orElse(null)
        fun isCtorField(name: String): Boolean =
            cls?.let { fieldsWithGhosts(it) }?.any { f -> f.variables.any { it.nameAsString == name } } == true
        when (u) {
            is ThisExpr -> Unit

            is NameExpr -> {
                val name = u.nameAsString
                if (isCtorField(name)) return
                val pIdx = ctor.parameters.indexOfFirst { it.nameAsString == name }
                if (pIdx >= 0) {
                    val argKey = creation.arguments.getOrNull(pIdx)?.let { callerKeyOf(it) } ?: return
                    val key = localKey(argKey)
                    if (envTypes[key] is SmtType.Array) {
                        recordHeapWriteAt(key, isArray = true, index = null, origin = creation, guard = guard, mode = mode)
                    }
                    return
                }
                val key = localKey(name)
                if (key.startsWith("this.") || isStaticFieldOfEnclosing(name)) {
                    recordHeapWriteAt(key, isArray = false, index = null, origin = creation, guard = guard, mode = mode)
                }
            }

            is FieldAccessExpr -> {
                val scope = unwrapFrameExpr(u.scope)
                if (scope is ThisExpr) return
                if (scope is NameExpr) {
                    val pIdx = ctor.parameters.indexOfFirst { it.nameAsString == scope.nameAsString }
                    if (pIdx >= 0) {
                        val base = creation.arguments.getOrNull(pIdx)?.let { callerKeyOf(it) } ?: return
                        recordHeapWriteAt("$base.${u.nameAsString}", isArray = false, index = null, origin = creation, guard = guard, mode = mode)
                        return
                    }
                    val sameOwner = cls != null &&
                        (scope.nameAsString == cls.nameAsString || scope.nameAsString == qualifiedNameOf(cls))
                    val ownerField = sameOwner || scope.nameAsString == ctx.enclosingType.nameAsString
                    if (ownerField) {
                        val isStatic = try {
                            (u.resolve() as? ResolvedFieldDeclaration)?.isStatic == true
                        } catch (e: Exception) {
                            isCtorField(u.nameAsString) || isStaticFieldOfEnclosing(u.nameAsString)
                        }
                        if (!isStatic) return
                        if (isStaticFieldOfEnclosing(u.nameAsString)) {
                            recordHeapWriteAt(u.nameAsString, isArray = false, index = null, origin = creation, guard = guard, mode = mode)
                        }
                        return
                    }
                }
                val key = Normalizer().key(u)
                if (!key.startsWith("this.")) {
                    recordHeapWriteAt(key, isArray = false, index = null, origin = creation, guard = guard, mode = mode)
                }
            }

            is ArrayAccessExpr -> {
                val base = unwrapFrameExpr(u.name)
                val baseKey = when (base) {
                    is NameExpr -> {
                        val pIdx = ctor.parameters.indexOfFirst { it.nameAsString == base.nameAsString }
                        if (pIdx >= 0) {
                            creation.arguments.getOrNull(pIdx)?.let { callerKeyOf(it) }?.let { localKey(it) }
                        } else {
                            localKey(Normalizer().key(base))
                        }
                    }

                    else -> Normalizer().key(base)
                } ?: return
                if (envTypes[baseKey] is SmtType.Array) {
                    val k = freshTemp((envTypes[baseKey] as SmtType.Array).from, null)
                    recordHeapWriteAt(baseKey, isArray = true, index = k, origin = creation, guard = guard, mode = mode)
                }
            }

            else -> {}
        }
    }

    /**
     * Havocs one assignable *location* of a constructor contract in the caller's
     * environment. `this.f`-style locations denote the fresh object's own state and
     * are already unconstrained; only aliasable caller-visible state is refreshed —
     * a named receiver field (`o.f`) through its map entry, an array slot through a
     * fresh version, a scalar parameter through a fresh constant.
     *
     * A frame shape that cannot be mapped to caller-visible storage is rejected with
     * a source-anchored [UnsupportedFeatureException] (mirroring
     * [havocCalleeAssignable]); it is never silently ignored.
     */
    private fun havocCtorLocation(
        loc: Expression,
        creation: ObjectCreationExpr,
        args: List<SExpr>,
        ctor: ConstructorDeclaration,
        mode: Mode,
    ) {
        when (loc) {
            is EnclosedExpr -> havocCtorLocation(loc.inner, creation, args, ctor, mode)

            // a cast does not change the denoted storage
            is CastExpr -> havocCtorLocation(loc.expression, creation, args, ctor, mode)

            is NameExpr -> {
                // a bare field of the constructed class is fresh-object state; a
                // parameter name is the caller's argument (by-reference for objects)
                val cls = ctor.findAncestor(ClassOrInterfaceDeclaration::class.java).orElse(null)
                val isCtorField = cls?.let { fieldsWithGhosts(it) }?.any { f ->
                    f.variables.any { it.nameAsString == loc.nameAsString }
                } == true
                if (isCtorField) return
                havocCallerKey(loc.nameAsString, mode = mode)
            }

            is FieldAccessExpr -> {
                val key = Normalizer().key(loc)
                // `this.f` and bare fields of the constructed class are fresh state
                if (key.startsWith("this.")) return
                val recvName = key.substringBeforeLast('.')
                val fieldName = key.substringAfterLast('.')
                // Constructor parameters are rebound to the already-evaluated caller
                // argument locations (`p.f` denotes the caller object passed for p).
                val paramIdx = ctor.parameters.indexOfFirst { it.nameAsString == recvName }
                val argBase = if (paramIdx >= 0) {
                    creation.arguments.getOrNull(paramIdx)?.let { callerKeyOf(it) }
                } else {
                    null
                }
                if (paramIdx >= 0 && argBase == null) {
                    throw unsupportedFrame(
                        loc,
                        "field selector `$key` parameter `$recvName` does not alias a caller-visible location"
                    )
                }
                val scopeKey = argBase ?: recvName
                // a `C.f` static of another class is not tracked by the query; the
                // constructed class's own statics belong to the fresh object's class
                val recv = env[scopeKey]
                    ?: throw unsupportedFrame(
                        loc,
                        "field selector `$key` does not denote a caller-visible location"
                    )
                val sType = try {
                    fieldSelectorType(recv, scopeKey, fieldName).second
                } catch (e: Exception) {
                    throw unsupportedFrame(
                        loc,
                        "field selector `$key` cannot be resolved (${e.message})"
                    )
                }
                if (sType is SmtType.Array) {
                    havocCallerKey(key, mode = mode)
                    return
                }
                if (recv.smtType !== SmtType.JAVA_OBJECT) {
                    throw unsupportedFrame(
                        loc,
                        "field selector `$key` has a non-object receiver `$recvName`"
                    )
                }
                // A frame entry havocs the receiver's field even when the caller
                // never touched it: declare the base map first so it stays the
                // pre-state (a later `\old(o.f)` read must not see this post-state
                // version, and the base is what `oldEnv` snapshots).
                if (!env.containsKey(fieldMapKey(fieldName, sType))) declareFieldMap(fieldMapKey(fieldName, sType), sType)
                val fresh = freshTemp(sType, null)
                fieldMapStore(fieldName, sType, recv, fresh, term.makeTrue(), mode)
            }

            is ArrayAccessExpr -> {
                // an element of a caller array: the whole array value is refreshed
                val key = localKey(Normalizer().key(loc.name))
                if (!envTypes.containsKey(key) || envTypes[key] !is SmtType.Array) {
                    throw unsupportedFrame(
                        loc,
                        "array location `${loc.name}` does not denote a caller array"
                    )
                }
                havocCallerKey(key, mode = mode)
            }

            else -> throw unsupportedFrame(loc, frameShape(loc))
        }
    }

    /** Havocs one caller-environment key by declaring a fresh constant; `this.f`
     *  field keys also refresh the identity-keyed map entry for [receiver]
     *  (defaults to the caller's `this`), so subsequent map reads observe the new
     *  value. Mirrors the caller-state half of `contractCall`'s local rule. */
    private fun havocCallerKey(locKey: String, receiver: SExpr? = null, mode: Mode = Mode.Real) {
        if (locKey.startsWith("this.") && !isFieldMapKey(locKey)) {
            val fieldName = locKey.substringAfterLast('.')
            val recv = receiver ?: env["this"]
            if (recv != null && recv.smtType === SmtType.JAVA_OBJECT) {
                val sType = try {
                    fieldSelectorType(recv, "this", fieldName).second
                } catch (e: Exception) {
                    null
                }
                if (sType != null && sType !is SmtType.Array && env.containsKey(fieldMapKey(fieldName, sType))) {
                    val fresh = freshTemp(sType, null)
                    fieldMapStore(fieldName, sType, recv, fresh, term.makeTrue(), mode)
                }
            }
        }
        val type = envTypes[locKey] ?: return
        declareHavocConst(locKey, type)
    }

    //region call-site assignable frame resolution

    /** Looks through parentheses and casts (both denote the same storage). */
    private fun unwrapFrameExpr(e: Expression): Expression = when (e) {
        is EnclosedExpr -> unwrapFrameExpr(e.inner)
        is CastExpr -> unwrapFrameExpr(e.expression)
        else -> e
    }

    private fun isEverythingFrame(e: Expression): Boolean {
        val u = unwrapFrameExpr(e)
        return u is NameExpr && u.nameAsString == "\\everything"
    }

    private fun isNothingFrame(e: Expression): Boolean {
        val u = unwrapFrameExpr(e)
        return u is NameExpr && (u.nameAsString == "\\nothing" || u.nameAsString == "\\strictly_nothing")
    }

    /**
     * Resolves one callee `assignable` location into the caller's state and havocs
     * the caller-visible storage it denotes. Callee parameters are rebound to their
     * already-evaluated argument [args] (never re-evaluated) and `this` to
     * [receiver]. Shapes that cannot be mapped soundly throw a source-anchored
     * [UnsupportedFeatureException] — a frame entry is never silently dropped.
     */
    private fun havocCalleeAssignable(
        loc: Expression,
        call: MethodCallExpr,
        args: List<SExpr>,
        decl: MethodDeclaration,
        receiver: SExpr?,
        receiverPrefix: String?,
        mode: Mode,
    ) {
        when (loc) {
            is EnclosedExpr ->
                havocCalleeAssignable(loc.inner, call, args, decl, receiver, receiverPrefix, mode)

            // A cast does not change the denoted storage (`assignable (int[]) a`
            // names the same array as `a`), so look through it.
            is CastExpr ->
                havocCalleeAssignable(loc.expression, call, args, decl, receiver, receiverPrefix, mode)

            is ThisExpr -> havocCalleeThisFrame(loc, decl, receiver, receiverPrefix, mode)

            is NameExpr -> havocCalleeName(loc, args, decl, receiver, receiverPrefix, mode)

            is FieldAccessExpr -> havocCalleeField(loc, args, decl, receiver, receiverPrefix, mode)

            is ArrayAccessExpr -> {
                val key = arrayBaseCallerKey(loc, call, args, decl, receiverPrefix) ?: return
                val old = env[key]
                havocCallerKey(key, mode = mode)
                // `a[i]`/`a[*]` rebinds elements, never the reference
                val new = env[key]
                if (old != null && new != null) preserveArrayShape(old, new, mode)
            }

            else -> throw unsupportedFrame(loc, frameShape(loc))
        }
    }

    /** A field location changed by a callee frame entry, expressed in the
     *  caller's location keys (for the caller's assignable self-check). */
    private fun calleeFrameFieldKeys(
        loc: Expression,
        call: MethodCallExpr,
        decl: MethodDeclaration,
        receiverPrefix: String?,
    ): Set<String> {
        val u = unwrapFrameExpr(loc)
        return when (u) {
            is ThisExpr -> if (decl.isStatic) emptySet() else receiverFrameFieldKeys(decl, receiverPrefix)

            is NameExpr -> {
                val name = u.nameAsString
                val pIdx = decl.parameters.indexOfFirst { it.nameAsString == name }
                if (pIdx >= 0) {
                    emptySet()
                } else {
                    val field = declaringClassOf(decl)?.let { fieldsWithGhosts(it) }
                        ?.firstOrNull { f -> f.variables.any { it.nameAsString == name } }
                    when {
                        field == null -> emptySet()
                        field.isStatic -> if (isCallerEnclosingType(decl)) setOf(name) else emptySet()
                        decl.isStatic -> emptySet()
                        else -> setOf(receiverFieldCallerKey(name, receiverPrefix))
                    }
                }
            }

            is FieldAccessExpr -> {
                val fname = u.nameAsString
                val scope = unwrapFrameExpr(u.scope)
                when (scope) {
                    is ThisExpr ->
                        if (decl.isStatic) {
                            emptySet()
                        } else {
                            setOf(receiverFieldCallerKey(fname, receiverPrefix))
                        }

                    is NameExpr -> {
                        val pIdx = decl.parameters.indexOfFirst { it.nameAsString == scope.nameAsString }
                        if (pIdx >= 0) {
                            val base = call.arguments.getOrNull(pIdx)?.let { callerKeyOf(it) }
                            if (base != null) setOf("$base.$fname") else emptySet()
                        } else {
                            val owner = staticOwnerType(scope, decl)
                            if (owner != null) {
                                val fd = owner.fields.firstOrNull {
                                    it.isStatic && it.variables.any { v -> v.nameAsString == fname }
                                }
                                if (fd != null && sameType(owner, ctx.enclosingType)) setOf(fname) else emptySet()
                            } else if (
                                scope.nameAsString == ctx.enclosingType.nameAsString &&
                                isStaticFieldOfEnclosing(fname)
                            ) {
                                setOf(fname)
                            } else {
                                emptySet()
                            }
                        }
                    }

                    else -> emptySet()
                }
            }

            is ArrayAccessExpr -> emptySet()

            else -> emptySet()
        }
    }

    private fun receiverFieldCallerKey(name: String, receiverPrefix: String?): String =
        if (receiverPrefix != null) receiverPrefix + name else "this.$name"

    private fun receiverFrameFieldKeys(decl: MethodDeclaration, receiverPrefix: String?): Set<String> {
        val names = LinkedHashSet<String>()
        for (f in declaringClassOf(decl)?.let { fieldsWithGhosts(it) }.orEmpty()) {
            if (!f.isStatic) f.variables.forEach { names.add(it.nameAsString) }
        }
        if (receiverPrefix != null) {
            for (k in env.keys) {
                if (!k.startsWith(receiverPrefix)) continue
                val rest = k.removePrefix(receiverPrefix)
                if (!rest.contains('.')) names.add(rest)
            }
        } else {
            for (k in env.keys) {
                if (!k.startsWith("this.")) continue
                val rest = k.removePrefix("this.")
                if (!rest.contains('.')) names.add(rest)
            }
        }
        return names.map { receiverFieldCallerKey(it, receiverPrefix) }.toSet()
    }

    private fun recordCalleeFrameFieldWrites(
        loc: Expression,
        call: MethodCallExpr,
        decl: MethodDeclaration,
        receiverPrefix: String?,
        guard: SExpr,
        mode: Mode,
    ) {
        if (!trackHeapWrites) return
        for (key in calleeFrameFieldKeys(loc, call, decl, receiverPrefix)) {
            recordHeapWriteAt(key, isArray = false, index = null, origin = call, guard = guard, mode = mode)
        }
    }

    /** A bare name in a callee frame: a parameter, a field of the callee, or a
     *  callee-local/ghost name with no caller-visible storage. */
    private fun havocCalleeName(
        e: NameExpr,
        args: List<SExpr>,
        decl: MethodDeclaration,
        receiver: SExpr?,
        receiverPrefix: String?,
        mode: Mode,
    ) {
        val name = e.nameAsString
        val paramIndex = decl.parameters.indexOfFirst { it.nameAsString == name }
        if (paramIndex >= 0) {
            havocParameterLocation(e, paramIndex, decl, mode)
            return
        }
        val field = declaringClassOf(decl)?.let { fieldsWithGhosts(it) }?.firstOrNull { f ->
            f.variables.any { it.nameAsString == name }
        }
        if (field != null) {
            if (field.isStatic) {
                // statics are global; only the verified callable's enclosing type is
                // tracked. A static of another class stays invisible to this query.
                if (isCallerEnclosingType(decl)) havocCallerKey(name, mode = mode)
                return
            }
            if (decl.isStatic) throw unsupportedFrame(e, "`this.$name` in a static callee")
            havocCallerFieldKey("this.$name", receiver, receiverPrefix, mode)
            return
        }
        // Neither a parameter nor a field: a callee-local or ghost name. Keep the
        // historical caller-key havoc when such a location happens to be tracked
        // (sound widening; normally a no-op).
        havocCallerKey(localKey(name), mode = mode)
    }

    /** A field selector in a callee frame: `this.f`, `C.f` or `p.f`. */
    private fun havocCalleeField(
        e: FieldAccessExpr,
        args: List<SExpr>,
        decl: MethodDeclaration,
        receiver: SExpr?,
        receiverPrefix: String?,
        mode: Mode,
    ) {
        val fieldName = e.nameAsString
        val scope = e.scope
        if (scope is ThisExpr || scope.toString() == "this") {
            if (decl.isStatic) throw unsupportedFrame(e, "`this.$fieldName` in a static callee")
            havocCallerFieldKey("this.$fieldName", receiver, receiverPrefix, mode)
            return
        }
        val scopeText = Normalizer().key(scope)
        val paramIndex = decl.parameters.indexOfFirst { it.nameAsString == scopeText }
        if (paramIndex >= 0) {
            havocParameterField(e, paramIndex, fieldName, args, decl, mode)
            return
        }
        val owner = staticOwnerType(scope, decl)
        if (owner != null) {
            val fd = owner.fields.firstOrNull { it.isStatic && it.variables.any { v -> v.nameAsString == fieldName } }
            if (fd != null) {
                if (sameType(owner, ctx.enclosingType)) havocCallerKey(fieldName, mode = mode)
                return
            }
        }
        throw unsupportedFrame(
            e,
            "field selector `${Normalizer().key(e)}` does not denote a rebindable caller location"
        )
    }

    /** `assignable this` on the callee: havoc every field of the receiver. Every
     *  declared field is havocked, including one the caller never read or wrote —
     *  its map base is declared on demand so the havocked version is the
     *  post-state. */
    private fun havocCalleeThisFrame(
        loc: Expression,
        decl: MethodDeclaration,
        receiver: SExpr?,
        receiverPrefix: String?,
        mode: Mode,
    ) {
        if (decl.isStatic) throw unsupportedFrame(loc, "`assignable this` in a static callee")
        val recv = receiver ?: env["this"]
            ?: throw unsupportedFrame(loc, "`assignable this` without a caller receiver")
        val names = LinkedHashSet<String>()
        for (f in declaringClassOf(decl)?.let { fieldsWithGhosts(it) }.orEmpty()) {
            if (!f.isStatic) f.variables.forEach { names.add(it.nameAsString) }
        }
        val rt = recv.javaType as? ResolvedReferenceType
        if (rt != null) {
            try {
                rt.getAllFieldsVisibleToInheritors().forEach { if (!it.isStatic) names.add(it.name) }
            } catch (e: Exception) {
                // an unresolved hierarchy just falls back to the fields above
            }
            try {
                rt.getDeclaredFields().forEach { if (!it.isStatic) names.add(it.name) }
            } catch (e: Exception) {
                // ignore
            }
        }
        if (receiverPrefix != null) {
            for (k in env.keys.toList()) {
                if (k.startsWith(receiverPrefix) && !isFieldMapKey(k)) {
                    names.add(k.removePrefix(receiverPrefix).substringBefore('.'))
                }
            }
        } else {
            for (k in env.keys.toList()) {
                if (k.startsWith("this.") && !isFieldMapKey(k)) {
                    names.add(k.removePrefix("this.").substringBefore('.'))
                }
            }
        }
        for (name in names) havocCallerFieldKey("this.$name", receiver, receiverPrefix, mode)
    }

    /** `assignable p` where `p` is a callee parameter. The variable itself is
     *  callee-local: a primitive or array parameter has no caller-visible effect;
     *  an object parameter entry is ambiguous and rejected loudly. */
    private fun havocParameterLocation(
        e: NameExpr,
        paramIndex: Int,
        decl: MethodDeclaration,
        mode: Mode,
    ) {
        val pname = decl.parameters[paramIndex].nameAsString
        val pj = resolvedParameterType(decl, paramIndex)
        if (pj == null) {
            if (decl.parameters[paramIndex].type.isPrimitiveType) return
            throw unsupportedFrame(
                e,
                "cannot resolve the type of parameter `$pname`; refusing to guess the frame entry"
            )
        }
        if (pj.isPrimitive || pj.isArray) return
        throw unsupportedFrame(
            e,
            "`assignable $pname`: an object parameter does not denote a caller location " +
                "(the frame cannot distinguish the variable from the object state); " +
                "name its fields (`$pname.f`) or use \\everything"
        )
    }

    /** `assignable p.f` where `p` is a callee parameter: refresh the caller's
     *  identity-keyed field-map entry for `f` on the argument term. */
    private fun havocParameterField(
        e: FieldAccessExpr,
        paramIndex: Int,
        fieldName: String,
        args: List<SExpr>,
        decl: MethodDeclaration,
        mode: Mode,
    ) {
        val pname = decl.parameters[paramIndex].nameAsString
        val recv = args.getOrNull(paramIndex)
            ?: throw unsupportedFrame(e, "no argument is bound to parameter `$pname`")
        val recvType = recv.javaType ?: resolvedParameterType(decl, paramIndex)
        val fd = fieldDeclarationOf(recvType, fieldName)
            ?: throw unsupportedFrame(
                e,
                "cannot resolve field `$fieldName` of parameter `$pname`"
            )
        if (fd.isStatic) {
            if (isCallerEnclosing(fd.declaringType())) havocCallerKey(fieldName, mode = mode)
            return
        }
        val jType = fd.type
        val sType = safeType(jType)
        if (sType is SmtType.Array) {
            // An array-typed field's element selector of an arbitrary receiver
            // cannot be rebound soundly. The caller's own `this` is the exception:
            // its flat array slot is a known caller location.
            if (recv === env["this"]) {
                havocCallerFieldKey("this.$fieldName", env["this"], null, mode)
            } else {
                throw unsupportedFrame(
                    e,
                    "array-typed field `$fieldName` of non-`this` receiver `$pname` " +
                        "cannot be rebound soundly"
                )
            }
            return
        }
        val mapKey = fieldMapKey(fieldName, sType)
        if (recv === env["this"]) {
            // the argument aliases the caller instance: refresh both its map entry
            // and the flat slot through the `this`-keyed path
            havocCallerFieldKey("this.$fieldName", env["this"], null, mode)
        } else {
            // Declare the base map even if the caller never touched the field: the
            // base is the pre-state, so a later `\old(arg.f)` read stays correct
            // while the frame entry havocs the post-state entry.
            if (!env.containsKey(mapKey)) declareFieldMap(mapKey, sType)
            val fresh = freshTemp(sType, jType)
            fieldMapStore(fieldName, sType, recv, convertTo(fresh, sType), term.makeTrue(), mode)
        }
    }

    /** The caller array key an element frame `a[i]`/`a[*]` denotes. `null` means
     *  the base is a static field of another class (not tracked by this query). */
    private fun arrayBaseCallerKey(
        e: ArrayAccessExpr,
        call: MethodCallExpr,
        args: List<SExpr>,
        decl: MethodDeclaration,
        receiverPrefix: String?,
    ): String? = callerArrayBaseKey(e.name, e, call, args, decl, receiverPrefix)

    private fun callerArrayBaseKey(
        base: Expression,
        e: Expression,
        call: MethodCallExpr,
        args: List<SExpr>,
        decl: MethodDeclaration,
        receiverPrefix: String?,
    ): String? =
        when (base) {
            is EnclosedExpr -> callerArrayBaseKey(base.inner, e, call, args, decl, receiverPrefix)

            is CastExpr -> callerArrayBaseKey(base.expression, e, call, args, decl, receiverPrefix)

            is NameExpr -> {
                val name = base.nameAsString
                val paramIndex = decl.parameters.indexOfFirst { it.nameAsString == name }
                if (paramIndex >= 0) {
                    val pj = resolvedParameterType(decl, paramIndex)
                    if (pj != null && !pj.isArray) {
                        throw unsupportedFrame(e, "array-element frame on non-array parameter `$name`")
                    }
                    val argExpr = call.arguments.getOrNull(paramIndex)
                        ?: throw unsupportedFrame(e, "no argument is bound to parameter `$name`")
                    callerArgumentArrayKey(argExpr, e)
                } else {
                    val field = declaringClassOf(decl)?.let { fieldsWithGhosts(it) }?.firstOrNull { f ->
                        f.variables.any { it.nameAsString == name }
                    }
                    when {
                        field == null -> throw unsupportedFrame(
                            e,
                            "array-element frame base `$name` is not a parameter or field of the callee"
                        )

                        field.isStatic ->
                            if (isCallerEnclosingType(decl)) name else null

                        else ->
                            if (receiverPrefix != null) receiverPrefix + name else "this.$name"
                    }
                }
            }

            is FieldAccessExpr -> {
                val scope = base.scope
                if (scope is ThisExpr || scope.toString() == "this") {
                    if (receiverPrefix != null) {
                        receiverPrefix + base.nameAsString
                    } else {
                        "this.${base.nameAsString}"
                    }
                } else {
                    val scopeText = Normalizer().key(scope)
                    if (decl.parameters.any { it.nameAsString == scopeText }) {
                        throw unsupportedFrame(
                            e,
                            "array field `${Normalizer().key(base)}` of a non-`this` receiver " +
                                "cannot be rebound soundly"
                        )
                    }
                    val owner = staticOwnerType(scope, decl)
                    if (owner != null) {
                        val fd = owner.fields.firstOrNull { f ->
                            f.isStatic && f.variables.any { v -> v.nameAsString == base.nameAsString }
                        }
                        if (fd != null) {
                            if (sameType(owner, ctx.enclosingType)) base.nameAsString else null
                        } else {
                            throw unsupportedFrame(e, "array-element frame base `${Normalizer().key(base)}` is not a static field")
                        }
                    } else {
                        throw unsupportedFrame(
                            e,
                            "array-element frame base `$base` cannot be rebound to caller state"
                        )
                    }
                }
            }

            else -> throw unsupportedFrame(e, "array-element frame base `$base` is not modeled")
        }

    /** The caller key of an array argument expression, rejecting untracked ones. */
    private fun callerArgumentArrayKey(argExpr: Expression, frame: Expression): String {
        val key = callerKeyOf(argExpr)
            ?: throw unsupportedFrame(
                frame,
                "array argument `$argExpr` is not a tracked caller array location"
            )
        if (!env.containsKey(key) && !envTypes.containsKey(key)) {
            throw unsupportedFrame(
                frame,
                "array argument `$argExpr` does not denote a tracked caller array (key `$key`)"
            )
        }
        return key
    }

    /** Havoc a `this.f` callee key, remapped to [receiverPrefix] and refreshing the
     *  receiver's identity-keyed field map (arrays keep their flat caller slot). */
    private fun havocCallerFieldKey(
        calleeKey: String,
        receiver: SExpr?,
        receiverPrefix: String?,
        mode: Mode,
    ) {
        val target =
            if (receiverPrefix != null && calleeKey.startsWith("this.")) {
                receiverPrefix + calleeKey.removePrefix("this.")
            } else {
                calleeKey
            }
        if (calleeKey.startsWith("this.") && !isFieldMapKey(calleeKey)) {
            val fieldName = calleeKey.removePrefix("this.").substringAfterLast('.')
            val recv = receiver ?: env["this"]
            val scopeText =
                if (receiver != null) (receiverPrefix ?: "this.").removeSuffix(".") else "this"
            if (fieldName in ghostFieldSorts) {
                // ghost fields live in the flat `this.<f>` slot only (see
                // [ghostFields]); another receiver's ghost state is not modeled, and
                // that receiver may alias `this`
                if (recv != null && recv !== env["this"]) {
                    throw UnsupportedFeatureException(
                        "unsupported: a call on another receiver whose frame assigns the ghost field `$fieldName`",
                        null
                    )
                }
            } else if (recv != null && recv.smtType === SmtType.JAVA_OBJECT) {
                val (jType, sType) = fieldSelectorType(recv, scopeText, fieldName)
                if (sType !is SmtType.Array) {
                    val mapKey = fieldMapKey(fieldName, sType)
                    // A frame entry havocs the receiver's field even when the caller
                    // never touched it: declare the base map first so it stays the
                    // pre-state (a later `\old(o.f)` read must not see this
                    // post-state version).
                    if (!env.containsKey(mapKey)) declareFieldMap(mapKey, sType)
                    val fresh = freshTemp(sType, jType)
                    fieldMapStore(fieldName, sType, recv, convertTo(fresh, sType), term.makeTrue(), mode)
                }
            }
        }
        val type = envTypes[target] ?: return
        declareHavocConst(target, type)
    }

    /**
     * The JML `model` method a specification call `m(...)` / `this.m(...)`
     * denotes: declared in the type that contains the call (the enclosing type for
     * a detached node), with the same name and arity. `null` for anything else,
     * which then goes through ordinary call handling.
     */
    private fun modelMethodOf(call: MethodCallExpr): MethodDeclaration? {
        val scope = call.scope.orElse(null)
        if (scope != null && scope !is ThisExpr) return null
        val type = call.findAncestor(TypeDeclaration::class.java).orElse(null) ?: ctx.enclosingType
        val candidates = type.members
            .filterIsInstance<com.github.javaparser.ast.jml.body.JmlMethodDeclaration>()
            .map { it.methodDeclaration }
            .filter { m ->
                m.nameAsString == call.nameAsString && m.parameters.size == call.arguments.size &&
                    m.modifiers.any { it.keyword.asString() == "model" }
            }
        if (candidates.size > 1) {
            throw UnsupportedFeatureException(
                "unsupported: overloaded model method `${call.nameAsString}`",
                call.range.orElse(null)
            )
        }
        return candidates.singleOrNull()
    }

    /** The Java fields of [type] followed by its JML ghost fields (which
     *  `getFields()` does not return). */
    private fun fieldsWithGhosts(type: TypeDeclaration<*>): List<FieldDeclaration> =
        type.fields + type.members
            .filterIsInstance<com.github.javaparser.ast.jml.body.JmlFieldDeclaration>()
            .map { it.decl }
            .filter { f -> f.modifiers.any { it.keyword.asString() == "ghost" } }

    private fun declaringClassOf(decl: MethodDeclaration): ClassOrInterfaceDeclaration? =
        decl.findAncestor(ClassOrInterfaceDeclaration::class.java).orElse(null)

    private fun qualifiedNameOf(t: TypeDeclaration<*>): String? =
        try {
            t.resolve().qualifiedName
        } catch (e: Exception) {
            t.fullyQualifiedName.orElse(t.nameAsString)
        }

    private fun sameType(a: TypeDeclaration<*>, b: TypeDeclaration<*>): Boolean =
        qualifiedNameOf(a) == qualifiedNameOf(b)

    /** Whether the callee's declaring class is the verified callable's enclosing type. */
    private fun isCallerEnclosingType(decl: MethodDeclaration): Boolean {
        val cls = declaringClassOf(decl) ?: return false
        return sameType(cls, ctx.enclosingType)
    }

    private fun isCallerEnclosing(declaringType: ResolvedTypeDeclaration): Boolean =
        declaringType.qualifiedName == qualifiedNameOf(ctx.enclosingType)

    /** The type a `C.f` scope expression denotes, when `C` is the callee's or the
     *  caller's class name (simple or qualified). */
    private fun staticOwnerType(scope: Expression, decl: MethodDeclaration): TypeDeclaration<*>? {
        val text = Normalizer().key(scope)
        val candidates = mutableListOf<TypeDeclaration<*>>()
        declaringClassOf(decl)?.let { candidates.add(it) }
        candidates.add(ctx.enclosingType)
        for (t in candidates) {
            if (text == t.nameAsString || text == qualifiedNameOf(t)) return t
        }
        return null
    }

    private fun resolvedParameterType(decl: MethodDeclaration, index: Int): ResolvedType? =
        try {
            decl.parameters[index].type.resolve()
        } catch (e: Exception) {
            null
        }

    private fun fieldDeclarationOf(type: ResolvedType?, name: String): ResolvedFieldDeclaration? =
        try {
            (type as? ResolvedReferenceType)?.typeDeclaration?.orElse(null)?.getField(name)
        } catch (e: Exception) {
            null
        }

    //endregion

    /** Inline the callee body; the result is the callee's return value. After the body
     * has run in a private copy of the environment, the callee's effects on *aliased*
     * mutable state are propagated back to the caller: field writes (`this.f`, `o.f`,
     * and receiver fields for `o.m(...)` calls, remapped to the receiver's keys) and
     * array contents. Callee-local variables and scalar parameter reassignments stay
     * local to the callee (parameters are passed by value, arrays by reference).
     */
    private fun inlineCall(
        call: MethodCallExpr,
        guard: SExpr,
        mode: Mode,
        decl: com.github.javaparser.ast.body.MethodDeclaration
    ): SExpr {
        // Fail fast, before argument translation or any env/inlineDepth mutation:
        // the caller's own validation does not descend into the callee, so gate
        // the enum enclosing type, the spliced body and its result signature here.
        rejectEnumMember(decl)
        rejectBoxedSignature(decl)
        rejectUnsupported(decl.body.get())
        val jRet = checkedReturnType(decl)
        // Java evaluates the receiver before the arguments (JLS 15.12.4).
        val scope = call.scope.orElse(null)
        val receiver = if (scope != null && scope !is ThisExpr && !decl.isStatic) {
            atom(scope, guard, mode)
        } else {
            null
        }
        val args = call.arguments.map { atom(it, guard, mode) }
        val calleeParams = decl.parameters.map { it.nameAsString }.toSet()
        val calleeEnv = LinkedHashMap(env)
        calleeEnv.keys.removeAll(patternOverlayKeys)
        calleeEnv.remove(ExprTranslator.RET)
        calleeEnv.remove(ExprTranslator.RESULT)
        decl.parameters.forEachIndexed { i, p ->
            if (i < args.size) calleeEnv[p.nameAsString] = convertArgument(args[i], tryResolve(p.type))
        }
        // local declarations of the callee shadow nothing; declare its result variable
        val sRet = safeType(jRet)
        val name = "\$res_${++uid}"
        declareSmtConst(name, sRet)
        calleeEnv[ExprTranslator.RESULT] = term.variable(sRet, jRet, name)
        calleeEnv[ExprTranslator.RET] = term.makeFalse()

        // For `o.m(...)` the callee's `this` denotes the receiver `o`; alias tracked
        // receiver fields (`o.f`) so reads of `this.f` inside the callee see them.
        if (options.checkNull && receiver != null && receiver.smtType === SmtType.JAVA_OBJECT) {
            addObligation(
                "nullcheck", "dereference ${describe(call)}",
                term.impl(guard, term.nonNull(receiver)), mode, call
            )
        }
        // P4.1: even a spliced (inlined) callee starts a new activation of the
        // receiver's class, so the call remains a visible state: the class
        // invariants must hold before the callee body runs and may be assumed again
        // after it (the callee's own exit discipline restores them).
        val callInvariant =
            if (callNeedsInvariant(scope, decl)) callInvariantTerm(scope, receiver, decl) else null
        if (callInvariant != null) {
            addObligation(
                "invariant",
                "class invariant at call to ${describe(call)}",
                term.impl(guard, callInvariant),
                mode,
                call
            )
        }
        val receiverPrefix = if (receiver != null) "$scope." else null
        if (receiver != null) {
            calleeEnv["this"] = receiver
            val prefix = receiverPrefix!!
            for ((k, v) in env) {
                if (k.startsWith(prefix)) calleeEnv["this." + k.removePrefix(prefix)] = v
            }
        }

        // Where the caller keeps the pre-inline state of each callee key, so effects
        // can be propagated back to the originating caller location.
        val origin = HashMap<String, String>()
        for (k in calleeEnv.keys) if (k !in calleeParams) origin[k] = k
        val aliasedParams = HashSet<String>()
        decl.parameters.forEachIndexed { i, p ->
            if (i < args.size) {
                val ck = callerKeyOf(call.arguments[i]) ?: return@forEachIndexed
                aliasedParams.add(p.nameAsString)
                origin[p.nameAsString] = ck
            }
        }

        val saved = env
        // The callee tracks its own allocations under callee-local keys; restoring
        // the caller's map afterwards keeps a callee write to `this.f` from leaking
        // a component type onto the caller's (possibly different) receiver field.
        val savedComponents = LinkedHashMap(arrayComponentTypes)
        val savedDeclaredLocals = HashSet(declaredLocals)
        env = calleeEnv
        inlineDepth++
        val nf = Normalizer().normalize(decl.body.get())
        // keys introduced by callee-local declarations are not aliased caller state
        val calleeDeclared = HashSet<String>()
        collectCalleeDeclaredKeys(nf, calleeDeclared)
        // Remap heap writes of the inlined body (and nested calls) from the callee
        // environment keys back to the caller's location keys for the caller frame
        // self-check. Writes to fresh callee-local objects are dropped.
        heapKeyMappers.add { raw ->
            when {
                raw.startsWith("this.") && receiverPrefix != null ->
                    receiverPrefix + raw.removePrefix("this.")

                raw.startsWith("this.") || raw == "this" -> raw

                raw == ExprTranslator.RESULT || raw == ExprTranslator.RET || raw.startsWith("$") -> null

                else -> {
                    val base = raw.substringBefore('.')
                    val rest = raw.removePrefix(base)
                    when {
                        base in calleeDeclared -> null

                        base in calleeParams -> {
                            val mapped = origin[base]
                            if (mapped != null) mapped + rest else null
                        }

                        origin.containsKey(base) -> origin[base]!! + rest

                        else -> raw
                    }
                }
            }
        }
        exec(nf, guard, mode)
        heapKeyMappers.removeAt(heapKeyMappers.size - 1)
        inlineDepth--
        val result = env[ExprTranslator.RESULT] ?: term.variable(sRet, jRet, name)
        val retFlag = env[ExprTranslator.RET] ?: term.makeFalse()
        // A `throw` in the inlined body sets the callee's abrupt-completion flags.
        // They must flow back into the caller so an enclosing try/catch can catch
        // the exception and statements after the call are disabled on that path.
        val calleeExc = env[ExprTranslator.EXC]
        val calleeExcVal = env[ExprTranslator.EXCVAL]
        env = saved
        arrayComponentTypes.clear()
        arrayComponentTypes.putAll(savedComponents)
        declaredLocals.clear()
        declaredLocals.addAll(savedDeclaredLocals)
        if (calleeExc != null) {
            env[ExprTranslator.EXC] = calleeExc
            envTypes[ExprTranslator.EXC] = SmtType.BOOL
        }
        if (calleeExcVal != null) {
            env[ExprTranslator.EXCVAL] = calleeExcVal
            envTypes[ExprTranslator.EXCVAL] = SmtType.JAVA_OBJECT
        }
        env[ExprTranslator.RESULT] = result
        envTypes[ExprTranslator.RESULT] = sRet
        env["\$callee_ret_${++uid}"] = retFlag

        // Propagate the callee's effects on aliased mutable state back to the caller.
        // The SSA constants were already declared while inlining; the caller adopts
        // the new versions under the originating caller keys.
        for ((key, value) in calleeEnv) {
            if (key == ExprTranslator.RESULT || key == ExprTranslator.RET || key.startsWith("\$")) continue
            if (key == "this" || key in calleeDeclared) continue
            if (key in calleeParams) {
                // scalars/objects are passed by value; only arrays alias the caller,
                // and only when the argument was a known caller location
                if (envTypes[key] !is SmtType.Array || key !in aliasedParams) continue
            }
            val target = when {
                receiverPrefix != null && key.startsWith("this.") -> receiverPrefix + key.removePrefix("this.")
                else -> origin[key] ?: key
            }
            val old = saved[target]
            if (old != null) {
                if (old !== value) env[target] = value
            } else if (target.contains('.')) {
                // the callee wrote a field of an object the caller also references
                if (envTypes.containsKey(key)) env[target] = value
            }
        }
        // (P4.1) post-inline assume: on normal exit the callee restored the class
        // invariants; assume them again against the propagated post-inline state.
        // On an exceptional exit the inlined body skipped the callee's own exit
        // obligation, so check the invariant here instead of assuming it.
        if (callInvariant != null) {
            val postInv = callInvariantTerm(scope, receiver, decl)
            if (postInv != null) {
                val excAfter = flag(ExprTranslator.EXC)
                val normalGuard = if (isFalseTerm(excAfter)) guard else term.and(guard, term.not(excAfter))
                emit(mode, normalGuard, postInv)
                if (!isFalseTerm(excAfter)) {
                    addObligation(
                        "invariant",
                        "class invariant after exceptional exit of ${describe(call)}",
                        term.impl(term.and(guard, excAfter), postInv),
                        mode,
                        call
                    )
                }
            }
        }
        return result
    }

    /** The caller's location key an argument expression resolves to, or `null`. */
    private fun callerKeyOf(e: Expression): String? = when (e) {
        is NameExpr -> localKey(e.nameAsString)
        is FieldAccessExpr -> Normalizer().key(e)
        is ArrayAccessExpr -> localKey(Normalizer().key(e.name))
        else -> null
    }

    /** Collects the keys of local variables declared inside [stmts] (callee scope). */
    private fun collectCalleeDeclaredKeys(stmts: List<NfStmt>, out: MutableSet<String>) {
        for (s in stmts) {
            when (s) {
                is NfAssign -> {
                    val t = s.target
                    if (t is NfLocal && t.declaredType != null) out.add(localKey(t.key))
                }

                is NfIf -> {
                    collectCalleeDeclaredKeys(s.thenStmts, out)
                    collectCalleeDeclaredKeys(s.elseStmts, out)
                }

                is NfScope -> collectCalleeDeclaredKeys(s.body, out)

                is NfLoop -> {
                    collectCalleeDeclaredKeys(s.prologue, out)
                    collectCalleeDeclaredKeys(s.condPrefix, out)
                    collectCalleeDeclaredKeys(s.body, out)
                }

                is NfTryCatch -> {
                    collectCalleeDeclaredKeys(s.tryBody, out)
                    s.catches.forEach { collectCalleeDeclaredKeys(it.body, out) }
                    collectCalleeDeclaredKeys(s.finallyBody, out)
                }

                is NfSwitch -> s.cases.forEach { collectCalleeDeclaredKeys(it.body, out) }

                else -> {}
            }
        }
    }
    //endregion
}
