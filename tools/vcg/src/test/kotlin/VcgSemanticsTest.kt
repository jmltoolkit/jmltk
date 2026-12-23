/* This file is part of jmltoolkit project - https://github.com/jmltoolkit
 * jmltk is licensed under the Lesser GNU General Public License Version 2 and Apache License
 * SPDX-License-Identifier: LGPL-3.0-or-later Apache-2.0
 */
package io.github.jmltoolkit.vcg

import com.github.javaparser.JavaParser
import com.github.javaparser.ParserConfiguration
import com.github.javaparser.ast.Node
import com.github.javaparser.ast.body.ClassOrInterfaceDeclaration
import com.github.javaparser.ast.body.ConstructorDeclaration
import com.github.javaparser.ast.body.InitializerDeclaration
import com.github.javaparser.ast.body.MethodDeclaration
import com.github.javaparser.ast.expr.LambdaExpr
import com.github.javaparser.ast.expr.MethodCallExpr
import com.github.javaparser.ast.jml.clauses.JmlClauseKeyword
import com.github.javaparser.ast.jml.clauses.JmlMultiExprClause
import com.github.javaparser.ast.jml.expr.JmlLabelExpr
import com.github.javaparser.ast.stmt.BlockStmt
import com.github.javaparser.ast.stmt.ForEachStmt
import com.github.javaparser.ast.stmt.TryStmt
import com.github.javaparser.ast.stmt.WhileStmt
import com.github.javaparser.symbolsolver.JavaSymbolSolver
import com.github.javaparser.symbolsolver.resolution.typesolvers.CombinedTypeSolver
import com.github.javaparser.symbolsolver.resolution.typesolvers.JavaParserTypeSolver
import com.github.javaparser.symbolsolver.resolution.typesolvers.ReflectionTypeSolver
import io.github.jmltoolkit.smt.Z3
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotEquals
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Assumptions
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.Timeout
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.Arguments
import org.junit.jupiter.params.provider.MethodSource
import org.junit.jupiter.api.Timeout.ThreadMode
import java.nio.file.Path
import java.util.stream.Stream

/**
 * Unit tests for the verification-condition *generation* stage (Vcg.kt). Each case
 * runs the full generation pipeline on a small annotated method and either proves
 * the resulting conditions with Z3, expects a falsifiable condition, or expects the
 * generation itself to fail in a specific way (unsupported constructs, missing
 * invariants, bodyless methods). Most cases are exercised in both the UNBOUNDED
 * (mathematical integers) and BOUNDED (bit-vector) arithmetic modes.
 */
@Timeout(value = 180, threadMode = ThreadMode.SEPARATE_THREAD)
class VcgSemanticsTest {
    private val parser: JavaParser
    private val cu by lazy {
        val r = parser.parse(javaClass.getResourceAsStream("/VcgExamples.java")!!)
        assertTrue(r.isSuccessful, r.problems.toString())
        r.result.get()
    }

    init {
        val config = ParserConfiguration()
        config.setProcessJml(true)
        config.setSymbolResolver(
            JavaSymbolSolver(
                CombinedTypeSolver(
                    JavaParserTypeSolver(Path.of("src/test/resources")),
                    ReflectionTypeSolver()
                )
            )
        )
        parser = JavaParser(config)
    }

    private fun method(name: String): MethodDeclaration {
        // resolve across every top-level fixture type (the dedicated `methodIn`
        // helpers predate fixtures in separate classes; the parameterized
        // `proven`/`falsifiable`/`unsupportedConstructs` cases are name-keyed and
        // may target the KeY firstTouch fixture classes, e.g. `swap`)
        return cu.types
            .flatMap { t -> if (t is com.github.javaparser.ast.body.ClassOrInterfaceDeclaration) t.methods else emptyList() }
            .first { it.nameAsString == name }
    }

    private fun ctor(): ConstructorDeclaration =
        cu.types[0].asClassOrInterfaceDeclaration().constructors.first()

    private fun vcgFor(name: String, options: VcgOptions = VcgOptions()): VcgResult {
        val res = Vcg(VcgContext.of(method(name)), options).verify()
        assertTrue(res.conditions.isNotEmpty(), "no VCs generated for $name")
        return res
    }

    /** Resolves a method in the [typeIndex]-th top-level type of the fixture file. */
    private fun methodIn(name: String, typeIndex: Int): MethodDeclaration {
        val cls = cu.types[typeIndex].asClassOrInterfaceDeclaration()
        return cls.methods.first { it.nameAsString == name }
    }

    private fun vcgForIn(name: String, typeIndex: Int, options: VcgOptions = VcgOptions()): VcgResult {
        val res = Vcg(VcgContext.of(methodIn(name, typeIndex)), options).verify()
        assertTrue(res.conditions.isNotEmpty(), "no VCs generated for $name")
        return res
    }

    /** Resolves the constructor of the [typeIndex]-th top-level type. */
    private fun ctorIn(typeIndex: Int): ConstructorDeclaration =
        cu.types[typeIndex].asClassOrInterfaceDeclaration().constructors.first()

    private fun vcgForCtorIn(typeIndex: Int, options: VcgOptions = VcgOptions()): VcgResult {
        val res = Vcg(VcgContext.of(ctorIn(typeIndex)), options).verify()
        assertTrue(res.conditions.isNotEmpty(), "no VCs generated for ctor of type $typeIndex")
        return res
    }

    /** Runs Z3 on the query; every VC must be unsat (proven). */
    private fun expectAllProven(result: VcgResult) {
        Assumptions.assumeTrue(Z3.z3Installed(), "z3 not installed")
        val answer = SolverTimeouts.runQuery(result)
        for (vc in result.conditions) {
            // Z3 interleaves `(error "line … unknown constant …")` warnings with the
            // verdicts when BOUNDED `\sum` queries use implicit length constants; skip
            // errors before each verdict so the answers stay aligned.
            try {
                answer.consumeErrors()
            } catch (e: Exception) {
                throw AssertionError("solver answer not parseable: $answer\n${result.query}")
            }
            assertTrue(answer.isSymbol("unsat"), "VC ${vc.id} (${vc.description}) not proven\n${result.query}")
            answer.consume()
        }
    }

    /** Runs Z3; expects at least one VC to be falsifiable (sat). */
    private fun expectSomeFalsifiable(result: VcgResult) {
        Assumptions.assumeTrue(Z3.z3Installed(), "z3 not installed")
        val answer = SolverTimeouts.runQuery(result)
        var sat = 0
        for (vc in result.conditions) {
            try {
                answer.consumeErrors()
                if (answer.isSymbol("sat")) sat++
            } catch (e: Exception) {
                throw AssertionError("solver answer not parseable: $answer\n${result.query}")
            }
            answer.consume()
        }
        assertTrue(sat > 0, "expected at least one falsifiable VC\n${result.query}")
    }

    private companion object {
        val u = VcgOptions(mode = VerificationMode.UNBOUNDED)
        val b = VcgOptions(mode = VerificationMode.BOUNDED)
        val uInline = u.copy(defaultCallStrategy = CallStrategy.INLINE)
        val uContract = u.copy(defaultCallStrategy = CallStrategy.CONTRACT)
        val bContract = b.copy(defaultCallStrategy = CallStrategy.CONTRACT)
        // unrefined calls (library/native methods without contract or body) are rejected
        // by default since P1.3; the tests that rely on their over-approximation opt in
        val uUnrefined = u.copy(allowUnrefinedCalls = true)
        val bUnrefined = b.copy(allowUnrefinedCalls = true)
        val RUNTIME_KINDS = setOf("nullcheck", "castcheck", "negative-array-size", "string-index")

        @JvmStatic
        fun proven(): Stream<Arguments> = Stream.of(
            // type resolution fallbacks and unknown members
            Arguments.of("usesUnknownType", u),
            Arguments.of("probeGhostField", u),
            Arguments.of("unknownContractName", u),
            Arguments.of("unknownBodyName", u),
            // instance-field reads/writes through this. and arbitrary receivers
            Arguments.of("setThisField", u),
            Arguments.of("setThisField", b),
            Arguments.of("readCounter", u),
            Arguments.of("readCounter", b),
            Arguments.of("writeReadCounter", u),
            Arguments.of("writeReadCounter", b),
            // static members
            Arguments.of("bumpStatic", u),
            Arguments.of("bumpStatic", b),
            // statements: havoc, nested loops, break/continue loop contracts
            // `n` is unbounded: proven only within the unrolling depth (no unwinding check)
            Arguments.of("havocAndNestedLoops", u.copy(defaultUnrollDepth = 3, checkUnwinding = false)),
            Arguments.of("breakAndContinue", u),
            Arguments.of("tryFinallyOnly", u),
            Arguments.of("tryFinallyOnly", b),
            Arguments.of("multiCatchFinally", u),
            Arguments.of("multiCatchFinally", b),
            Arguments.of("multiCatchUnion", u),
            Arguments.of("multiCatchUnion", b),
            // every catch clause's post-body environment is merged (first-match
            // guarded): a first-clause match yields the first clause's value, a
            // second-clause match the second's, and `finally` sees the merged one
            Arguments.of("multiCatchFirstClause", u),
            Arguments.of("multiCatchFirstClause", b),
            Arguments.of("multiCatchSecondClause", u),
            Arguments.of("multiCatchSecondClause", b),
            Arguments.of("multiCatchFirstClauseFinally", u),
            Arguments.of("multiCatchFirstClauseFinally", b),
            // an exception matching no clause leaves the post-try path unreachable
            Arguments.of("multiCatchUnhandled", u),
            Arguments.of("multiCatchUnhandled", b),
            // the last catch clause's handled path reaches the post-try merge:
            // both the caught and the normal path establish the postcondition
            Arguments.of("lastCatchPositive", u),
            Arguments.of("lastCatchPositive", b),
            Arguments.of("lastCatchNormalPath", u),
            Arguments.of("lastCatchNormalPath", b),
            // resumeGuard is conjoined with the statement guard, so a try in dead
            // code after a matching throw is not resurrected
            Arguments.of("deadTryAfterThrow", u),
            Arguments.of("deadTryAfterThrow", b),
            // a catch-body rethrow stays an exception: it does not resume normally
            Arguments.of("catchRethrow", u),
            Arguments.of("catchRethrow", b),
            Arguments.of("catchRethrowFinally", u),
            Arguments.of("catchRethrowFinally", b),
            // finally runs on the caught path and its modification continues
            Arguments.of("finallyOnCaughtPath", u),
            Arguments.of("finallyOnCaughtPath", b),
            // JML statements in the body
            Arguments.of("bodyAssert", u),
            Arguments.of("bodyAssert", b),
            // JML refining blocks: requires assumed on entry, ensures asserted on exit
            Arguments.of("refiningBlockProven", u),
            Arguments.of("refiningBlockProven", b),
            // expression forms inside statements
            Arguments.of("arrayNullInStmt", u),
            Arguments.of("arrayNullInStmt", b),
            Arguments.of("miscExprs", u),
            Arguments.of("miscExprs", b),
            Arguments.of("declareInThen", u),
            Arguments.of("ifThenPhi", u),
            Arguments.of("doubleReturn", u),
            // object allocation and exceptions
            Arguments.of("newObject", u),
            Arguments.of("newObject", b),
            Arguments.of("throwNew", u),
            Arguments.of("throwNew", b),
            // calls: unresolved (over-approximated with the P1.3 allow flag), inlined,
            // contract-based, recursion depth limit
            Arguments.of("callUnresolved", uUnrefined),
            Arguments.of("callUnresolved", bUnrefined),
            Arguments.of("callInlineMixedArgs", uInline),
            Arguments.of("level0", uInline.copy(maxInlineDepth = 1)),
            Arguments.of("callBumpEverything", uContract),
            Arguments.of("callAssignableField", uContract),
            Arguments.of("callAssignableArray", uContract),
            Arguments.of("callAssignableCast", uContract),
            Arguments.of("callAssignableNothing", uContract),
            // loops in detail
            Arguments.of("doWhileCount", u),
            Arguments.of("doWhileCount", b),
            Arguments.of("unrolledContinue", b),
            Arguments.of("unrolledLoopWithBreak", b.copy(defaultUnrollDepth = 10)),
            Arguments.of("linearCount", u),
            Arguments.of("linearCount", b),
            // bounded (bit-vector) arithmetic and runtime checks
            Arguments.of("boundedMul", b.copy(checkOverflow = true)),
            Arguments.of("boundedAdd", b.copy(checkOverflow = true, checkDivision = true)),
            Arguments.of("boundedDiv", b.copy(checkDivision = true)),
            Arguments.of("boundedStore", b.copy(checkIndex = true)),
            Arguments.of("storeFirst", b.copy(checkIndex = true)),
            // regression against the classic end-to-end examples, in either mode
            Arguments.of("abs", u),
            Arguments.of("sumInvariant", u),
            // sumInvariant accumulates n*(n-1)/2, which overflows a bit-vector for unbounded n:
            // in bounded mode the invariant s >= 0 is only provable for the bounded unrolled variant
            Arguments.of("sumBounded", b.copy(defaultUnrollDepth = 6)),
            Arguments.of("countUp", u),
            Arguments.of("countUp", b.copy(defaultUnrollDepth = 6)),
            Arguments.of("storeFirst", u.copy(checkIndex = true)),
            Arguments.of("sumArray", u),
            // like sumInvariant, unbounded accumulation overflows a bit-vector; use the bounded variant
            Arguments.of("sumBoundedArr", b.copy(defaultUnrollDepth = 6)),
            // KeY firstTouch 08-Java5 (KeyFor): the `\sum` generalized quantifier is
            // modeled as a recursive SMT summation (P6.1), and the for-each sum with
            // the `\index`-bounds invariant verifies in UNBOUNDED mode. BOUNDED is a
            // documented solver limitation (the recursive definition does not
            // terminate on the symbolic prefix range); see
            // `testSumLoopInvariantBoundedLimitation`.
            Arguments.of("sum", u.copy(defaultLoopStrategy = LoopStrategy.INVARIANT)),
            Arguments.of("binarySearch", u.copy(defaultUnrollDepth = 4)),
            Arguments.of("binarySearch", b.copy(defaultUnrollDepth = 4)),
            // KeY's binary search end-to-end through the loop invariant (regression: a
            // `return` inside the loop must leave the post-loop statements enabled)
            Arguments.of("binarySearchInv", u.copy(defaultLoopStrategy = LoopStrategy.INVARIANT)),
            // KeY firstTouch examples (key.ui/examples/firstTouch): the real teaching
            // examples through their loop invariants. Exact copies of the KeY sources
            // except for the explicit `a != null` requires (KeY assumes non-null
            // parameters through its proof config; the VCG needs the clause).
            Arguments.of("search", u.copy(defaultLoopStrategy = LoopStrategy.INVARIANT)),
            Arguments.of("commonEntry", u),
            Arguments.of("swap", u),
            Arguments.of("swap", b),
            Arguments.of("divideByItselfWithTry", u),
            Arguments.of("setBox", u),
            Arguments.of("sumAndMax", u),
            Arguments.of("loopContractBreak", u),
            Arguments.of("callBumpBoxValue", uContract),
            Arguments.of("callBumpBoxValueInline", uInline),
            // P2.1: constructor contracts at creation sites
            Arguments.of("useCountedCtor", u),
            Arguments.of("useCountedCtor", b),
            Arguments.of("ctorInvariantUsable", u),
            Arguments.of("ctorInvariantUsable", b),
            // P2.2: constant field initializers
            Arguments.of("p22StaticFinalBlocks", u),
            Arguments.of("p22StaticFinalBlocks", b),
            Arguments.of("p22ConstantShapes", u),
            Arguments.of("p22ConstantShapes", b),
            // corner cases: MIN/MAX literals and boundary arithmetic
            Arguments.of("intMinLiteral", u),
            Arguments.of("intMinLiteral", b),
            Arguments.of("intMaxLiteral", u),
            Arguments.of("intMaxLiteral", b),
            Arguments.of("nearMax", u),
            Arguments.of("nearMax", b),
            Arguments.of("boundedIncrement", u),
            Arguments.of("boundedIncrement", b),
            Arguments.of("maxOverflow", u),
            Arguments.of("maxOverflow", b),
            // bounded arithmetic wraps MIN_VALUE - 1 to MAX_VALUE (falsifiable in
            // unbounded mode, where subtraction does not wrap)
            Arguments.of("minUnderflowWrap", b),
            // instanceof as a statement (stored in a local and read in a branch)
            Arguments.of("stmtInstanceof", u),
            Arguments.of("stmtInstanceof", b),
            Arguments.of("stmtInstanceofCount", u),
            Arguments.of("stmtInstanceofCount", b),
            // returns/continues/breaks combined with loops and try-catch-finally
            Arguments.of("returnInsideLoop", u),
            Arguments.of("returnInsideLoop", b),
            Arguments.of("plainReturnInLoop", u),
            Arguments.of("plainReturnInLoop", b),
            Arguments.of("tryBreakContinue", u),
            Arguments.of("tryBreakContinue", b),
            Arguments.of("continueCountOnly", u),
            Arguments.of("continueCountOnly", b),
            Arguments.of("nonNormalLoopExit", u),
            Arguments.of("nonNormalLoopExit", b),
            Arguments.of("nestedTry", u),
            Arguments.of("nestedTry", b),
            Arguments.of("tryReturnFinally", u),
            Arguments.of("tryReturnFinally", b),
            // coverage batch: targeted engine branches
            Arguments.of("customExceptionCatch", u),
            Arguments.of("customExceptionCatch", b),
            Arguments.of("qualifiedCatch", u),
            Arguments.of("arrayStoreInLoop", u.copy(defaultUnrollDepth = 4)),
            Arguments.of("arrayNullInStmt2", u),
            Arguments.of("arrayNullInStmt2", b),
            // P4.2: arrays are ordinary (nullable) references
            Arguments.of("nullableArrayBranch", u),
            Arguments.of("nullableArrayBranch", b),
            Arguments.of("nullableArrayGuard", u),
            Arguments.of("nullableArrayGuard", b),
            Arguments.of("nonNullParamArray", u),
            Arguments.of("nonNullParamArray", b),
            Arguments.of("freshArrayNonNull", u),
            Arguments.of("freshArrayNonNull", b),
            Arguments.of("storeNonNullElement", u),
            Arguments.of("storeNonNullElement", b),
            Arguments.of("storeElemNonNullElements", u),
            Arguments.of("storeElemNonNullElements", b),
            // runtime-checks parity: subtraction overflow, remainder division
            Arguments.of("boundedSub", b.copy(checkOverflow = true)),
            Arguments.of("boundedRem", b.copy(checkDivision = true)),
            Arguments.of("boundedDiv", b.copy(checkOverflow = true, checkDivision = true)),
            // loop contracts with only one abrupt-clause family present
            Arguments.of("loopContractContinueOnly", u),
            Arguments.of("loopContractContinueNoClause", u),
            Arguments.of("loopContractBreakNoClause", u),
            // contract calls: name/local assignable clauses, \everything arrays, receivers
            Arguments.of("callAssignableName", uContract),
            Arguments.of("callAssignableLocal", uContract),
            Arguments.of("callBumpEverythingArr", uContract),
            Arguments.of("callStaticContract", uContract),
            Arguments.of("callThisShorthand", uContract),
            Arguments.of("callObjParam", uContract),
            // multiple spec cases: disjunctive requires/ensures (P1.1)
            Arguments.of("twoCaseAbs", u),
            Arguments.of("twoCaseAbs", b),
            Arguments.of("callTwoCaseAbs", u),
            Arguments.of("callTwoCaseAbs", b),
            // binary numeric promotion (P1.2): byte/short/char widen to int before
            // arithmetic, stores/casts truncate back (BOUNDED mode)
            Arguments.of("bytePlus", b),
            Arguments.of("byteMultiply", b),
            Arguments.of("byteCompoundAssign", b),
            Arguments.of("byteCastArith", b),
            Arguments.of("charArith", b),
            Arguments.of("charArrayZeroExtend", u),
            Arguments.of("charArrayZeroExtend", b),
            Arguments.of("charArrayZeroExtendFromLocal", u),
            Arguments.of("charArrayZeroExtendFromLocal", b),
            Arguments.of("charArrayClauseZeroExtend", u),
            Arguments.of("charArrayClauseZeroExtend", b),
            Arguments.of("byteArraySignExtend", u),
            Arguments.of("byteArraySignExtend", b),
            Arguments.of("mixedIntByte", b),
            // switches: matching, fall-through, break scoping, in a loop, continue
            Arguments.of("switchBasic", u),
            Arguments.of("switchBasic", b),
            Arguments.of("switchFallThrough", u),
            Arguments.of("switchFallThrough", b),
            Arguments.of("switchBreakStops", u),
            Arguments.of("switchBreakStops", b),
            // `n` is unbounded: these pin the break/continue targets within the
            // unrolling depth, so the unwinding check is off
            Arguments.of("switchBreakStaysInLoop", u.copy(checkUnwinding = false)),
            Arguments.of("switchBreakStaysInLoop", b.copy(checkUnwinding = false)),
            Arguments.of("switchContinueInLoop", u.copy(checkUnwinding = false)),
            Arguments.of("switchContinueInLoop", b.copy(checkUnwinding = false)),
            Arguments.of("callInlineSwitch", uInline),
            // inlined calls: nested bodies, aliased array params, fresh receivers, static
            Arguments.of("callStaticInline", uInline),
            Arguments.of("inlineNested", uInline),
            Arguments.of("inlineArrayParam", uInline),
            // the `==>` aliasing array example: `==` on arrays is reference identity
            Arguments.of("aliasArrayParams", u),
            Arguments.of("aliasArrayParams", b),
            // aliasing arrays: assumed-equal parameters, in-frame aliases
            Arguments.of("aliasArrayParamAliased", u),
            Arguments.of("aliasArrayParamAliased", b),
            Arguments.of("aliasArrayLocal", u),
            Arguments.of("aliasArrayLocal", b),
            Arguments.of("aliasArrayTwoLocals", u),
            Arguments.of("aliasArrayTwoLocals", b),
            Arguments.of("inlineAliasedTwoArgs", uInline),
            Arguments.of("callNewBox", uInline),
            Arguments.of("selfRecInline", uInline.copy(maxInlineDepth = 1)),
            // heap field selection on arbitrary receivers and unresolved types
            Arguments.of("writeHolderArray", u),
            Arguments.of("readHolderArray", u),
            Arguments.of("readBoxField", u),
            Arguments.of("readUnknownField", u),
            // aliasing object fields through must-alias object references:
            // `b2 = b; b2.value = 5` is observable as `b.value == 5`
            Arguments.of("aliasObjectLocal", u),
            Arguments.of("aliasObjectLocal", b),
            Arguments.of("aliasObjectTwice", u),
            Arguments.of("aliasObjectTwice", b),
            // aliasing through the enclosing instance: `Box b = this; b.value = 5`
            // (or a parameter assumed `b == this`) is observable as `this.value`,
            // including under the bare field name in postconditions
            Arguments.of("aliasThisViaLocal", u),
            Arguments.of("aliasThisViaLocal", b),
            Arguments.of("aliasThisViaParam", u),
            Arguments.of("aliasThisViaParam", b),
            Arguments.of("setValViaAlias", u),
            Arguments.of("setValViaAlias", b),
            // array creation with symbolic length, unresolved return/catch types
            Arguments.of("makeArray", u),
            Arguments.of("returnsUnknown", u),
            Arguments.of("catchUnknownType", u),
            // overload resolution in contract calls
            Arguments.of("overloadCaller", u),
            // arithmetic/constant-folder coverage batch: every Java operator through
            // both the static-final folding path (radixes, bit ranges, shift masking)
            // and the live translator paths in both modes. `& | ^ ~` and shifts are
            // bit-width operations: BOUNDED-only at the body level (see below).
            Arguments.of("foldIntRadixes", u),
            Arguments.of("foldIntRadixes", b),
            Arguments.of("foldArithOps", u),
            Arguments.of("foldArithOps", b),
            Arguments.of("foldBoolOps", u),
            Arguments.of("foldBoolOps", b),
            Arguments.of("foldUnaryOps", u),
            Arguments.of("foldUnaryOps", b),
            Arguments.of("foldShiftOps", u),
            Arguments.of("foldShiftOps", b),
            Arguments.of("foldFieldSorts", u),
            Arguments.of("foldFieldSorts", b),
            Arguments.of("arithOps", u),
            Arguments.of("arithOps", b),
            Arguments.of("bitwiseOps", b),
            Arguments.of("shiftOps", b),
            // a literal shift distance is integer arithmetic in UNBOUNDED mode
            Arguments.of("shiftOps", u),
            // regressions: `>>>` is the *logical* shift (bvshr, not bvashr), and the
            // shift distance is masked to the low 5 bits (JLS 15.19)
            Arguments.of("unsignedShiftNegative", b),
            Arguments.of("unsignedShiftNegative", u),
            Arguments.of("shiftDistanceMasking", b),
            // loop contracts: the `\returns` abrupt-completion clause is enforced at
            // an in-loop `return`; a `while (true)` loop that leaves only via `break`
            // keeps the post-loop statements enabled
            Arguments.of("loopContractReturns", u),
            Arguments.of("loopContractReturns", b),
            Arguments.of("loopExitsOnlyViaBreak", u),
            Arguments.of("loopExitsOnlyViaBreak", b),
            // the abstract-string model's codePointAt reads (checkStringIndex on by
            // default): the index-check obligation discharges under the requires
            Arguments.of("stringCodePointAt", u),
            Arguments.of("stringCodePointAt", b),
        )

        @JvmStatic
        fun falsifiable(): Stream<Arguments> = Stream.of(
            Arguments.of("overflowDetected", b.copy(checkOverflow = true)),
            Arguments.of("boundedOverflow", b.copy(checkOverflow = true)),
            Arguments.of("boundedOob", b.copy(checkIndex = true)),
            // falsifiable-by-design: the specification is wrong (the engine is right):
            // returning early from a loop leaves a lower accumulator than the spec claims
            Arguments.of("returnEarlyNoContinue", u),
            Arguments.of("returnEarlyNoContinue", b),
            // a refining-block ensures that the body does not establish
            Arguments.of("refiningBlockFalsifiable", u),
            // break inside try: for n >= 2 the accumulator reaches 2, not 1
            Arguments.of("tryBreakOnly", u),
            Arguments.of("tryBreakOnly", b),
            // the last catch clause falls through with r == 2, violating the
            // postcondition: the caught path must not be vacuously excluded from
            // the post-try merge
            Arguments.of("lastCatchViolates", u),
            Arguments.of("lastCatchViolates", b),
            // per-clause environment merge: a first-clause match stores 2, so
            // claiming the (last) clause's 3 must be falsifiable, not proven
            Arguments.of("multiCatchFirstClauseWrong", u),
            Arguments.of("multiCatchFirstClauseWrong", b),
            // a second-clause match stores 3, so claiming the first clause's 2 fails
            Arguments.of("multiCatchSecondClauseWrong", u),
            Arguments.of("multiCatchSecondClauseWrong", b),
            // `finally` sees the merged first-clause value 2 and adds 1 -> 3, so
            // claiming 4 (the last clause's value plus one) must be falsifiable
            Arguments.of("multiCatchFirstClauseFinallyWrong", u),
            Arguments.of("multiCatchFirstClauseFinallyWrong", b),
            // continue + return: for n < 4 the loop never returns and yields 0
            Arguments.of("continueThenReturn", u),
            Arguments.of("continueThenReturn", b),
            // two continues: for n >= 4 the accumulator reaches 2, not 1
            Arguments.of("loopContinueNoTry", u),
            Arguments.of("loopContinueNoTry", b),
            // break without try: for n = 2 the accumulator reaches 2, not 1
            Arguments.of("loopBreakNoTry", u),
            Arguments.of("loopBreakNoTry", b),
            // nested catch/finally around an expression: final value is 10/(x+1)+2, not 0
            Arguments.of("nestedCatchFinally", u),
            Arguments.of("nestedCatchFinally", b),
            // unbounded MIN_VALUE - 1 does not wrap: result is -2147483649, not -2147483647
            Arguments.of("minUnderflow", u),
            Arguments.of("minUnderflow", b),
            // a wrong switch postcondition exposes the non-matching branch
            Arguments.of("switchWrong", u),
            Arguments.of("switchWrong", b),
            // multiple spec cases (P1.1): a body wrong for the second case, and a
            // method whose cases leave a gap between their requires
            Arguments.of("twoCaseAbsWrong", u),
            Arguments.of("twoCaseAbsWrong", b),
            Arguments.of("unreachableGap", u),
            Arguments.of("unreachableGap", b),
            // P4.2: dereferencing a (possibly) null array without a guarantee is a
            // nullcheck violation; storing null into an object array violates the
            // element non-null-by-default obligation
            Arguments.of("derefNullableArray", u),
            Arguments.of("derefNullableArray", b),
            Arguments.of("storeNullElementFalsifiable", u),
            Arguments.of("storeNullElementFalsifiable", b),
            // constant folder: a static-final initializer whose value cannot fold
            // (`5 / (1 - 1)`: the divisor folds to zero) leaves the field unbound, so
            // the postcondition on it is falsifiable
            Arguments.of("foldDivZero", u),
            Arguments.of("foldDivZero", b),
            // loop contracts: a `\returns` clause that does not hold at the in-loop
            // `return` fails the returns-clause obligation
            Arguments.of("loopContractReturnsWrong", u),
            Arguments.of("loopContractReturnsWrong", b),
        )

        /**
         * IEEE-754 float/double fixtures live in a separate resource file so the
         * golden queries of `VcgExamples.java` (which declare a sort constant per
         * top-level fixture type) stay byte-stable.
         */
        @JvmStatic
        fun fpProven(): Stream<Arguments> =
            Stream.of(
                Arguments.of("fpRoundingDiscriminant", u),
                Arguments.of("fpRoundingDiscriminant", b),
                Arguments.of("fpRepeatedRounding", u),
                Arguments.of("fpRepeatedRounding", b),
                Arguments.of("fpSignedZeroEqual", u),
                Arguments.of("fpSignedZeroEqual", b),
                Arguments.of("fpNaNNotEqual", u),
                Arguments.of("fpNaNNotEqual", b),
                Arguments.of("fpFloatToDouble", u),
                Arguments.of("fpFloatToDouble", b),
                Arguments.of("fpDoubleToFloatRounds", u),
                Arguments.of("fpDoubleToFloatRounds", b),
                Arguments.of("fpLongToDoubleRounds", u),
                Arguments.of("fpLongToDoubleRounds", b),
                Arguments.of("fpIntToFloatRounds", u),
                Arguments.of("fpIntToFloatRounds", b),
                Arguments.of("fpCastTruncates", u),
                Arguments.of("fpCastTruncates", b),
                Arguments.of("fpCastTruncatesNegative", u),
                Arguments.of("fpCastTruncatesNegative", b),
                Arguments.of("fpCastSaturatesIntPositive", u),
                Arguments.of("fpCastSaturatesIntPositive", b),
                Arguments.of("fpCastSaturatesIntNegative", u),
                Arguments.of("fpCastSaturatesIntNegative", b),
                Arguments.of("fpCastSaturatesLongPositive", u),
                Arguments.of("fpCastSaturatesLongPositive", b),
                Arguments.of("fpCastNaN", u),
                Arguments.of("fpCastNaN", b),
                Arguments.of("fpCastPositiveInfinity", u),
                Arguments.of("fpCastPositiveInfinity", b),
                Arguments.of("fpCastNegativeInfinity", u),
                Arguments.of("fpCastNegativeInfinity", b),
                Arguments.of("fpCastNarrowByte", u),
                Arguments.of("fpCastNarrowByte", b),
                Arguments.of("fpCastIntMinInRange", u),
                Arguments.of("fpCastIntMinInRange", b),
                Arguments.of("fpCastIntMaxInRange", u),
                Arguments.of("fpCastIntMaxInRange", b),
                Arguments.of("fpRemainder", u),
                Arguments.of("fpRemainder", b),
                Arguments.of("fpRemainderNegative", u),
                Arguments.of("fpRemainderNegative", b),
                Arguments.of("fpRemainderNegativeDivisor", u),
                Arguments.of("fpRemainderNegativeDivisor", b),
                Arguments.of("fpRemainderBothNegative", u),
                Arguments.of("fpRemainderBothNegative", b),
                Arguments.of("fpContractWithLoop", u),
                Arguments.of("fpContractWithLoop", b),
                Arguments.of("fpParamsAndReturn", u),
                Arguments.of("fpParamsAndReturn", b),
                Arguments.of("fpDoubleMaxValue", u),
                Arguments.of("fpDoubleMaxValue", b),
                Arguments.of("fpDoubleSubnormals", u),
                Arguments.of("fpDoubleSubnormals", b),
                Arguments.of("fpFloatMaxValue", u),
                Arguments.of("fpFloatMaxValue", b),
                Arguments.of("fpFloatSubnormals", u),
                Arguments.of("fpFloatSubnormals", b),
                Arguments.of("fpInfinities", u),
                Arguments.of("fpInfinities", b),
                Arguments.of("fpInstanceField", u),
                Arguments.of("fpInstanceField", b),
                Arguments.of("fpArrayStore", u),
                Arguments.of("fpArrayStore", b),
                Arguments.of("fpFloatArrayStore", u),
                Arguments.of("fpFloatArrayStore", b),
                Arguments.of("fpArrayFromInts", u),
                Arguments.of("fpArrayFromInts", b),
            )

        /** IEEE-754 discriminants: `NaN == NaN` is false, `+0.0 == -0.0` is true. */
        @JvmStatic
        fun fpFalsifiable(): Stream<Arguments> =
            Stream.of(
                Arguments.of("fpNaNEqualFalsifiable", u),
                Arguments.of("fpNaNEqualFalsifiable", b),
                Arguments.of("fpSignedZeroNotEqualFalsifiable", u),
                Arguments.of("fpSignedZeroNotEqualFalsifiable", b),
            )

        /** P3.2: fixture method + the message fragment its diagnostic must carry. */
        @JvmStatic
        fun unsupportedConstructs(): Stream<Arguments> = Stream.of(
            Arguments.of("lambdaUse", "lambda expressions"),
            Arguments.of("methodRef", "method references"),
            Arguments.of("anonClass", "anonymous classes"),
            Arguments.of("freshObj", "\\fresh"),
            Arguments.of("reachObj", "\\reach"),
            // KeY firstTouch 08-Java5: the `\sum` generalized quantifier is modeled
            // for bounded integer ranges with a direct array-read term (P6.1); every
            // other shape must be rejected loudly instead of being silently mis-encoded
            Arguments.of("sumNoArrayTerm", "\\sum term must be a direct array read"),
            Arguments.of("sumNoUpperBound", "\\sum range must bound"),
            Arguments.of("sumExtraRangeConjunct", "does not bound"),
            Arguments.of("sumNonArrayTerm", "\\sum term must be a direct array read"),
            // a conditional term that is not the count/indicator idiom
            // (`a[j] == v ? 1 : 0`) stays rejected
            Arguments.of("sumNonIndicatorConditional", "\\sum conditional term must be the count idiom"),
            // core #83 element/range-domain bindings (`\forall int e : a; …`,
            // `\sum int e : a; …`): the domain lives on the binding node and the
            // VCG has no desugarer — rejecting loudly beats expanding the body
            // over the whole index type (unsound)
            Arguments.of("quantIterableDomain", "element/range-domain quantifier bindings"),
            Arguments.of("sumIterableDomain", "element/range-domain quantifier bindings"),
            // bit-width operators on mathematical integers (UNBOUNDED mode) have no
            // encoding: body-level shifts by a non-literal distance and bitwise ops
            // are rejected loudly (a literal distance is integer arithmetic, and the
            // constant folder still folds static-final shift/bitwise values)
            Arguments.of("variableShift", "bit-shift"),
            Arguments.of("bitwiseOps", "bitwise"),
            // `bitCompOnly` is a *body-level* `~` with no preceding binary bitwise
            // op: this is the only fixture that reaches the UnaryExpr rejection in
            // `atom()` (bitwiseOps throws at `&` in the ensures first)
            Arguments.of("bitCompOnly", "bitwise"),
            // `shiftDistanceMasking` puts shifts in its *contract clause* (ensures),
            // exercising the ExprTranslator/tr() rejection path — distinct from the
            // body-level `atom()` path covered by `shiftOps`
            Arguments.of("shiftDistanceMasking", "bit-shift"),
            // String + int needs Java's String.valueOf conversion, which the
            // abstract-string model does not have: reject rather than emit an
            // ill-sorted numeric addition over a U-sorted operand
            Arguments.of("stringPlusInt", "String concatenation"),
        )

        /**
         * For-each operands the normal form cannot model: `Normalizer` lowers only
         * array for-each to an index loop, so an `Iterable`/collection operand must
         * be rejected with a structured diagnostic instead of a mis-desugared
         * `length`/`[]` access (source snippet per operand kind).
         */
        @JvmStatic
        fun nonArrayForEachRejections(): Stream<Arguments> = Stream.of(
            Arguments.of(
                "List",
                """
                import java.util.List;

                class ForEachListProbe {
                    //@ ensures true;
                    public void m(List<String> list) {
                        for (String s : list) {
                        }
                    }
                }
                """.trimIndent()
            ),
            Arguments.of(
                "ArrayList",
                """
                import java.util.ArrayList;

                class ForEachArrayListProbe {
                    //@ ensures true;
                    public void m(ArrayList<String> list) {
                        for (String s : list) {
                        }
                    }
                }
                """.trimIndent()
            ),
            Arguments.of(
                "Set",
                """
                import java.util.Set;

                class ForEachSetProbe {
                    //@ ensures true;
                    public void m(Set<Integer> values) {
                        for (Integer v : values) {
                        }
                    }
                }
                """.trimIndent()
            ),
            Arguments.of(
                "custom Iterable",
                """
                class ForEachCustomIterableProbe {
                    //@ ensures true;
                    public void m(MyIterable values) {
                        for (String s : values) {
                        }
                    }
                }

                class MyIterable implements java.lang.Iterable<String> {
                    public java.util.Iterator<String> iterator() {
                        throw new UnsupportedOperationException();
                    }
                }
                """.trimIndent()
            ),
        )

        /** Boxed primitive types have no (un-)boxing model: source snippet + type. */
        @JvmStatic
        fun boxedTypeRejections(): Stream<Arguments> = Stream.of(
            Arguments.of(
                "Integer parameter",
                """
                class BoxedParam {
                    //@ ensures true;
                    public int m(Integer x) {
                        return 0;
                    }
                }
                """.trimIndent(),
                "java.lang.Integer"
            ),
            Arguments.of(
                "Integer return type",
                """
                class BoxedReturn {
                    //@ ensures true;
                    public Integer m() {
                        return 1;
                    }
                }
                """.trimIndent(),
                "java.lang.Integer"
            ),
            Arguments.of(
                "Integer local",
                """
                class BoxedLocal {
                    //@ ensures true;
                    public int m() {
                        Integer x = 1;
                        return 0;
                    }
                }
                """.trimIndent(),
                "java.lang.Integer"
            ),
            Arguments.of(
                "Boolean parameter",
                """
                class BoxedBooleanParam {
                    //@ ensures true;
                    public boolean m(Boolean b) {
                        return true;
                    }
                }
                """.trimIndent(),
                "java.lang.Boolean"
            ),
            Arguments.of(
                "Long local",
                """
                class BoxedLongLocal {
                    //@ ensures true;
                    public long m() {
                        Long x = 1L;
                        return 0;
                    }
                }
                """.trimIndent(),
                "java.lang.Long"
            ),
            // field ranges pin the dedicated enclosing-type walk; fields are
            // siblings of the callable, so no callable-scoped walk reaches them
            Arguments.of(
                "Integer field of enclosing class",
                """
                class BoxedField {
                    Integer n;
                    //@ ensures true;
                    public int m() {
                        return 0;
                    }
                }
                """.trimIndent(),
                "java.lang.Integer"
            ),
            Arguments.of(
                "Integer array field of enclosing class",
                """
                class BoxedArrayField {
                    Integer[] ns;
                    //@ ensures true;
                    public int m() {
                        return 0;
                    }
                }
                """.trimIndent(),
                "java.lang.Integer"
            ),
            Arguments.of(
                "cast to Integer",
                """
                class BoxedCast {
                    //@ ensures true;
                    public int m(Object o) {
                        return ((Integer) o).intValue();
                    }
                }
                """.trimIndent(),
                "java.lang.Integer"
            ),
            // boxing of float/double stays unmodeled even though the primitive
            // value now has an IEEE-754 model (auto-boxing is a reference conversion)
            Arguments.of(
                "Float parameter",
                """
                class BoxedFloatParam {
                    //@ ensures true;
                    public int m(Float f) {
                        return 0;
                    }
                }
                """.trimIndent(),
                "java.lang.Float"
            ),
            Arguments.of(
                "Double local",
                """
                class BoxedDoubleLocal {
                    //@ ensures true;
                    public int m() {
                        Double d = 1.0;
                        return 0;
                    }
                }
                """.trimIndent(),
                "java.lang.Double"
            ),
            Arguments.of(
                "Double field of enclosing class",
                """
                class BoxedDoubleField {
                    Double d;
                    //@ ensures true;
                    public int m() {
                        return 0;
                    }
                }
                """.trimIndent(),
                "java.lang.Double"
            ),
        )
    }

    @ParameterizedTest(name = "[{index}] {0} {1}")
    @MethodSource("proven")
    fun testGenerationProven(name: String, options: VcgOptions) {
        expectAllProven(vcgFor(name, options))
    }

    @ParameterizedTest(name = "[{index}] {0} {1}")
    @MethodSource("falsifiable")
    fun testGenerationFalsifiable(name: String, options: VcgOptions) {
        expectSomeFalsifiable(vcgFor(name, options))
    }

    //region dedicated generation cases

    @Test
    fun testConstructorVerified() {
        val res = Vcg(VcgContext.of(ctor()), u).verify()
        assertEquals(1, res.conditions.size, "constructor should emit a single postcondition VC")
        expectAllProven(res)
    }

    @Test
    fun testSwitchBasicProven() {
        // a plain (non-loop) switch with a break and a default
        expectAllProven(vcgFor("switchBasic", u))
        expectAllProven(vcgFor("switchBasic", b))
    }

    @Test
    fun testSwitchContinueTargetsLoopNotSwitch() {
        // a `continue` inside a switch case must jump to the enclosing loop head; the
        // loop contract/invariant machinery and the unroll merge must both be sound
        // `n` is unbounded: checked within the unrolling depth (no unwinding check)
        expectAllProven(vcgFor("switchContinueInLoop", u.copy(checkUnwinding = false)))
    }

    @Test
    fun testMultiCatchUnionIsDisjunctionOfTypeMatches() {
        // a multi-catch `catch (A | B e)` must lower to a disjunction
        // `(or (instanceof value sort_A) (instanceof value sort_B))` over the *same*
        // value, instead of a single `instanceof` whose sort is the whole (malformed)
        // union type text. Run both modes: the int/BV32 fallback of the catch binding
        // is mode-dependent.
        val unionMatch = Regex(
            """\(or \(instanceof (\S+) sort_java_lang_arithmeticexception\) """ +
                """\(instanceof \1 sort_java_lang_indexoutofboundsexception\)\)"""
        )
        val intBinding = Regex("""\(declare-const e (?:Int|\(_ BitVec 32\))\)""")
        for (options in listOf(u, b)) {
            val res = vcgFor("multiCatchUnion", options)
            val q = res.query.toString()
            assertTrue(
                unionMatch.containsMatchIn(q),
                "expected `(or (instanceof v sort_...ArithmeticException) " +
                    "(instanceof v sort_...IndexOutOfBoundsException))` over one value\n$q"
            )
            assertTrue(
                q.contains("(declare-const e U)"),
                "the catch parameter must be bound to the reference sort `U`\n$q"
            )
            assertFalse(
                intBinding.containsMatchIn(q),
                "the catch parameter must not be bound to an int/BV32 sort\n$q"
            )
            assertFalse(
                q.contains("sort_arithmeticexception |"),
                "the union type must not leak into the SMT query as a type constant\n$q"
            )
            expectAllProven(res)
        }
    }

    //region signals / signals_only self-verification

    private fun vcsOfKind(result: VcgResult, kind: String): List<VerificationCondition> =
        result.conditions.filter { it.kind == kind }

    private fun describeKinds(result: VcgResult): String =
        result.conditions.joinToString(", ") { "${it.kind}: ${it.description}" }

    @Test
    fun testSignalsExactTypeProven() {
        // `signals (ArithmeticException e) P` is an exit obligation guarded by the
        // thrown flag; `e` is bound to the thrown value. The VC must exist, carry
        // the clause's kind/range, and be provable in both arithmetic modes.
        for (opts in listOf(u, b)) {
            val res = vcgFor("signalsExactType", opts)
            val signals = vcsOfKind(res, "signals")
            assertEquals(1, signals.size, "expected one signals obligation: ${describeKinds(res)}")
            val vc = signals.single()
            assertTrue(vc.description.contains("signals"), vc.description)
            val range = vc.range
            assertNotNull(range, "the signals obligation must carry its clause's range: ${vc.id}")
            assertTrue(range!!.begin.line > 0, vc.id)
            expectAllProven(res)
        }
    }

    @Test
    fun testSignalsUnionParameterProven() {
        // `signals (A | B e)` lowers to a disjunction of type matches over one value
        for (opts in listOf(u, b)) {
            val res = vcgFor("signalsUnion", opts)
            assertEquals(1, vcsOfKind(res, "signals").size, describeKinds(res))
            val q = res.query.toString()
            assertTrue(q.contains("sort_java_lang_arithmeticexception"), q)
            assertTrue(q.contains("sort_java_lang_nullpointerexception"), q)
            expectAllProven(res)
        }
    }

    @Test
    fun testSignalsEverythingHasNoTypeGuard() {
        // `signals (\everything e) P`: the clause applies to any escaping exception
        for (opts in listOf(u, b)) {
            val res = vcgFor("signalsEverything", opts)
            assertEquals(1, vcsOfKind(res, "signals").size, describeKinds(res))
            expectAllProven(res)
        }
    }

    @Test
    fun testSignalsVacuousWithoutThrow() {
        // a `signals` clause whose body value never throws is vacuously satisfied —
        // but still emitted (generation never depends on the body's throw behavior)
        val res = vcgFor("signalsVacuous", u)
        assertEquals(1, vcsOfKind(res, "signals").size, describeKinds(res))
        expectAllProven(res)
    }

    @Test
    fun testSignalsWrongConditionFalsifiable() {
        Assumptions.assumeTrue(Z3.z3Installed(), "z3 not installed")
        for (opts in listOf(u, b)) {
            val failed = vcgFor("signalsWrongCondition", opts).failedConditions(timeoutMillis = SolverTimeouts.perInstanceMillis)
            assertEquals(
                listOf("signals"),
                failed.map { it.kind },
                "the wrong exceptional postcondition must fail exactly the signals clause: " +
                    failed.map { "${it.kind}: ${it.description}" }
            )
        }
    }

    @Test
    fun testSignalsCheckedPerSpecCase() {
        // case 1 guards the exceptional exit by its own requires, case 2 the normal one
        for (opts in listOf(u, b)) {
            val res = vcgFor("signalsTwoCases", opts)
            assertEquals(1, vcsOfKind(res, "signals").size, describeKinds(res))
            assertEquals(1, vcsOfKind(res, "postcondition").size, describeKinds(res))
            expectAllProven(res)
        }
    }

    @Test
    fun testSignalsOnlyMatchProven() {
        for (opts in listOf(u, b)) {
            val res = vcgFor("signalsOnlyMatch", opts)
            val only = vcsOfKind(res, "signals-only")
            assertEquals(1, only.size, "expected one signals_only obligation: ${describeKinds(res)}")
            assertTrue(only.single().description.contains("signals_only"), only.single().description)
            assertNotNull(only.single().range, "the signals_only obligation must carry its range: ${only.single().id}")
            expectAllProven(res)
        }
    }

    @Test
    fun testSignalsOnlyMismatchFalsifiable() {
        Assumptions.assumeTrue(Z3.z3Installed(), "z3 not installed")
        for (opts in listOf(u, b)) {
            val failed = vcgFor("signalsOnlyMismatch", opts).failedConditions(timeoutMillis = SolverTimeouts.perInstanceMillis)
            assertEquals(
                listOf("signals-only"),
                failed.map { it.kind },
                "permitting only NullPointerException must fail for a thrown ArithmeticException: " +
                    failed.map { "${it.kind}: ${it.description}" }
            )
        }
    }

    @Test
    fun testSignalsOnlyNothingProvenForNonThrowingMethod() {
        for (opts in listOf(u, b)) {
            val res = vcgFor("signalsNothingNonThrowing", opts)
            assertEquals(1, vcsOfKind(res, "signals-only").size, describeKinds(res))
            expectAllProven(res)
        }
    }

    @Test
    fun testSignalsOnlyNothingFalsifiableForThrowingMethod() {
        // `signals_only \nothing` with a throwing body: `ante /\ $exc ==> false`
        Assumptions.assumeTrue(Z3.z3Installed(), "z3 not installed")
        for (opts in listOf(u, b)) {
            val failed = vcgFor("signalsNothingThrowing", opts).failedConditions(timeoutMillis = SolverTimeouts.perInstanceMillis)
            assertEquals(
                listOf("signals-only"),
                failed.map { it.kind },
                failed.map { "${it.kind}: ${it.description}" }.toString()
            )
        }
    }

    @Test
    fun testSignalsOnlyEverythingEmitsNoObligation() {
        // `signals_only \everything` permits every exception type: no condition
        val res = vcgFor("signalsOnlyEverything", u)
        assertTrue(vcsOfKind(res, "signals-only").isEmpty(), describeKinds(res))
        expectAllProven(res)
    }

    @Test
    fun testNoSignalsClauseGeneratesNoObligation() {
        // regression: a contract without signals clauses is unchanged
        val res = vcgFor("abs", u)
        assertTrue(vcsOfKind(res, "signals").isEmpty(), describeKinds(res))
        assertTrue(vcsOfKind(res, "signals-only").isEmpty(), describeKinds(res))
    }

    //endregion

    @Test
    fun testUnqualifiedNonWhitelistedCatchTypeResolves() {
        // `catch (IllegalStateException)` is outside the old java.lang whitelist.
        // The type match must use the resolved `java.lang.IllegalStateException`
        // sort so it agrees with the constant bound by `new IllegalStateException()`.
        // The outer `RuntimeException` catch is only reachable when the inner catch
        // does not match, so proving the postcondition (result == 1) is a
        // non-vacuous check that the inner catch actually fired.
        val qualifiedMatch =
            Regex("""\(instanceof \S+ sort_java_lang_illegalstateexception\)""")
        val syntheticMatch = Regex("""\(instanceof \S+ sort_illegalstateexception\)""")
        for (options in listOf(u, b)) {
            val res = vcgFor("catchNonWhitelistedException", options)
            val q = res.query.toString()
            assertTrue(
                qualifiedMatch.containsMatchIn(q),
                "the catch/allocation type match must use the resolved java.lang sort\n$q"
            )
            assertFalse(
                syntheticMatch.containsMatchIn(q),
                "the synthetic unqualified sort must not appear in a type match\n$q"
            )
            expectAllProven(res)
        }
    }

    @Test
    fun testCustomExceptionCatchResolvesToQualifiedSort() {
        // A custom in-CU exception caught unqualified must use the same resolved
        // sort constant as its allocation, not the bare simple name.
        val syntheticMatch = Regex("""\(instanceof \S+ sort_myerr\)""")
        for (options in listOf(u, b)) {
            val res = vcgFor("catchCustomExceptionAllocation", options)
            val q = res.query.toString()
            val catchType = method("catchCustomExceptionAllocation").body.get()
                .findAll(TryStmt::class.java)
                .flatMap { it.catchClauses }
                .first { it.parameter.type.toString() == "MyErr" }
                .parameter.type
            val expected = "sort_" + catchType.resolve().asReferenceType().qualifiedName
                .replace('.', '_').lowercase()
            assertTrue(
                Regex("""\(instanceof \S+ ${Regex.escape(expected)}\)""").containsMatchIn(q),
                "the custom exception sort must be resolved to $expected\n$q"
            )
            assertFalse(
                syntheticMatch.containsMatchIn(q),
                "the unqualified custom class name must not appear in a type match\n$q"
            )
            expectAllProven(res)
        }
    }

    @Test
    fun testQualifiedAndWhitelistedCatchTypesKeepMatching() {
        // guards: a fully qualified catch type and the familiar java.lang exception
        // subtypes keep matching their allocations after the resolution change
        for (options in listOf(u, b)) {
            val fq = vcgFor("catchFullyQualifiedMatch", options)
            assertTrue(
                fq.query.toString().contains("sort_java_lang_illegalstateexception"),
                "fully qualified catch types must keep the qualified sort\n${fq.query}"
            )
            expectAllProven(fq)
            expectAllProven(vcgFor("catchRuntimeExceptionMatch", options))
            expectAllProven(vcgFor("catchArithmeticExceptionMatch", options))
        }
    }

    @Test
    fun testMultiCatchMergesEveryClauseEnvironment() {
        // The post-try value merge is a nested `ite` over the clause guards, so the
        // *matching* clause's post-body value wins. The first clause sets r = 2 while
        // the last sets r = 3; the wrong fixtures claim the last clause's value and
        // must therefore be falsifiable (pre-fix they were wrongly proven because the
        // merge used only the last clause's `continueEnv` snapshot).
        val proven = vcgFor("multiCatchFirstClause", u)
        assertTrue(
            proven.conditions.any { it.kind == "postcondition" },
            "expected a postcondition obligation: " + proven.conditions.map { "${it.kind}:${it.description}" }
        )
        expectAllProven(proven)
        expectAllProven(vcgFor("multiCatchSecondClause", u))
        expectAllProven(vcgFor("multiCatchFirstClauseFinally", u))
        expectSomeFalsifiable(vcgFor("multiCatchFirstClauseWrong", u))
        expectSomeFalsifiable(vcgFor("multiCatchSecondClauseWrong", u))
        expectSomeFalsifiable(vcgFor("multiCatchFirstClauseFinallyWrong", u))
    }

    @Test
    fun testSwitchInsideInlinedCallee() {
        // inlining a callee whose body contains a switch now works end to end
        expectAllProven(vcgFor("callInlineSwitch", uInline))
    }

    @Test
    fun testAutoboxingRejectedByGeneration() {
        // auto- (un-)boxing of a boxed parameter is not modeled; the engine must
        // reject the signature up front with the structured boxed-type diagnostic
        // instead of producing a silently wrong condition (or failing later with a
        // generic "Could not handle types" error)
        val ex = assertThrows(UnsupportedFeatureException::class.java) { vcgFor("unboxedIncrement", u) }
        assertTrue(ex.message!!.contains("boxed"), ex.message)
        assertTrue(ex.message!!.contains("auto-boxing"), ex.message)
        assertTrue(ex.message!!.contains("java.lang.Integer"), ex.message)
        assertNotNull(ex.range, "diagnostic must carry the source range: ${ex.message}")
    }

    @Test
    fun testBoxedReturnTypeRejectedByGeneration() {
        // a boxed (reference) return type such as Integer is not modeled soundly;
        // generation must reject it up front with the same structured diagnostic
        // used for boxed parameters/locals/fields
        val ex = assertThrows(UnsupportedFeatureException::class.java) { vcgFor("boxedIdentity", u) }
        assertTrue(ex.message!!.contains("boxed"), ex.message)
        assertTrue(ex.message!!.contains("auto-boxing"), ex.message)
        assertTrue(ex.message!!.contains("java.lang.Integer"), ex.message)
        assertNotNull(ex.range, "diagnostic must carry the source range: ${ex.message}")
    }

    @ParameterizedTest(name = "[{index}] {0}")
    @MethodSource("boxedTypeRejections")
    fun testBoxedTypesRejected(name: String, src: String, expectedType: String) {
        // The engine has no auto-boxing/unboxing model: a boxed parameter, return,
        // local, cast or enclosing field must be rejected up front with one
        // structured, source-anchored diagnostic instead of failing later with an
        // unrelated "Could not handle types" or being silently treated as a plain
        // reference.
        val r = parser.parse(src)
        assertTrue(r.isSuccessful, r.problems.toString())
        val md = r.result.get().findFirst(MethodDeclaration::class.java).orElseThrow()
        val ex = assertThrows(UnsupportedFeatureException::class.java) {
            Vcg(VcgContext.of(md), u).verify()
        }
        assertTrue(ex.message!!.contains("unsupported"), ex.message)
        assertTrue(ex.message!!.contains("boxed"), ex.message)
        assertTrue(ex.message!!.contains("auto-boxing"), ex.message)
        assertTrue(ex.message!!.contains(expectedType), "expected type '$expectedType': ${ex.message}")
        assertNotNull(ex.range, "diagnostic must carry the source range: ${ex.message}")
        assertTrue(ex.range!!.begin.line > 0, ex.message)
    }

    @Test
    fun testOrdinaryReferenceTypesStillVerify() {
        // the boxed-type gate must not catch ordinary reference types: both a
        // library reference (String, List<String>) and a user class still generate
        // conditions
        val r = parser.parse(
            """class OrdinaryReferenceProbe {
                   String label;
                   //@ ensures true;
                   public int intIdentity(int x) {
                       return x;
                   }
                   //@ ensures true;
                   public long longIdentity(long x) {
                       return x;
                   }
                   //@ ensures true;
                   public String stringIdentity(String s) {
                       return s;
                   }
                   //@ ensures true;
                   public java.util.List<String> listIdentity(java.util.List<String> xs) {
                       return xs;
                   }
                   //@ ensures true;
                   public Widget widgetIdentity(Widget w) {
                       return w;
                   }
                   static class Widget {
                   }
               }"""
        )
        assertTrue(r.isSuccessful, r.problems.toString())
        for (name in listOf("intIdentity", "longIdentity", "stringIdentity", "listIdentity", "widgetIdentity")) {
            val md = r.result.get().findAll(MethodDeclaration::class.java).first { it.nameAsString == name }
            val res = Vcg(VcgContext.of(md), u).verify()
            assertTrue(res.conditions.isNotEmpty(), "no VCs generated for $name")
        }
    }

    @Test
    fun testMultiDimArrayGenerationRejected() {
        // P3.1: `new int[n][n]` used to be silently encoded as a 1-D array of `int`
        // (only the first dimension was modeled); generation must now refuse it
        // with a structured, source-anchored diagnostic instead
        for (name in listOf("multiDim", "multiDimJagged")) {
            val ex = assertThrows(UnsupportedFeatureException::class.java) { vcgFor(name, u) }
            assertTrue(ex.message!!.contains("multi-dimensional"), ex.message)
            assertTrue(ex.message!!.contains("unsupported"), ex.message)
            assertNotNull(ex.range, "diagnostic must carry the source range: ${ex.message}")
            assertTrue(ex.range!!.begin.line > 0, ex.message)
        }
    }

    @Test
    fun testArrayInitializersProven() {
        // constant, symbolic, `new T[]{...}` and object elements bind their stores
        // and length in both arithmetic modes; the declaration form goes through the
        // normalizer's synthesized `new T[]{...}` rewrite
        for (opts in listOf(u, b)) {
            expectAllProven(vcgFor("arrayInitializerConstant", opts))
            expectAllProven(vcgFor("arrayInitializerNew", opts))
            expectAllProven(vcgFor("arrayInitializerSymbolic", opts))
            expectAllProven(vcgFor("arrayInitializerObject", opts))
            expectAllProven(vcgFor("arrayInitializerObjectDecl", opts))
        }
    }

    @Test
    fun testArrayInitializerNarrowElementSortsProven() {
        // BOUNDED mode stores the promoted int literal at the array's element width
        // (`extract 7 0` for byte, `extract 15 0` for short/char); the read promotes
        // back, so the element-sort conversion path in convertTo is exercised
        val expectedExtract =
            mapOf(
                "arrayInitializerByte" to "((_ extract 7 0)",
                "arrayInitializerShort" to "((_ extract 15 0)",
                "arrayInitializerChar" to "((_ extract 15 0)",
            )
        for ((name, extract) in expectedExtract) {
            expectAllProven(vcgFor(name, b))
            val query = vcgFor(name, b).query.toString()
            assertTrue(query.contains(extract), "expected `$extract` in $name:\n$query")
        }
    }

    @Test
    fun testArrayInitializerBindsElementsInQuery() {
        // `int[] a = {1,2,3}` must bind every element with a store instead of
        // leaving the array unconstrained; the length is the initializer's size.
        val res = vcgFor("arrayInitializerConstant", u)
        val query = res.query.toString()
        assertTrue(query.contains("(store "), "expected element stores in the query:\n$query")
        expectAllProven(res)
    }

    @Test
    fun testEmptyArrayInitializerDecl() {
        // `int[] a = {}`: a fresh non-null array of length zero, no element stores
        for (opts in listOf(u, b)) {
            val res = vcgFor("arrayInitializerEmptyDecl", opts)
            val query = res.query.toString()
            assertTrue(!query.contains("(store "), "unexpected element store for an empty initializer:\n$query")
            expectAllProven(res)
        }
    }

    /** The failing VCs must be the element-store nullchecks, anchored on an element. */
    private fun expectElementStoreNullcheckFails(result: VcgResult, label: String): VerificationCondition {
        val failed = result.failedConditions(timeoutMillis = SolverTimeouts.perInstanceMillis)
        val stores = failed.filter {
            it.kind == "nullcheck" && it.description.startsWith("store non-null element")
        }
        assertTrue(
            stores.isNotEmpty(),
            "$label: expected a falsifiable element-store nullcheck; failed=${failed.map { "${it.kind}: ${it.description}" }}"
        )
        for (vc in stores) {
            assertNotNull(vc.range, "$label: element-store obligation lost its source location: ${vc.id}")
            assertTrue(vc.range!!.begin.line > 0, "$label: ${vc.id}")
            assertTrue(
                !vc.description.contains("at line ?"),
                "$label: element-store obligation prints an unknown line: ${vc.description}"
            )
        }
        return stores.first()
    }

    @Test
    fun testArrayInitializerNullElementFalsifiable() {
        // object-array elements are non-null by default: a `null` initializer element
        // must fail *the store's* non-null obligation — in both the `new T[]{null}`
        // and the declaration (`T[] a = {null}`) form, and with a real source anchor
        Assumptions.assumeTrue(Z3.z3Installed(), "z3 not installed")
        for (opts in listOf(u.copy(checkNull = true), b.copy(checkNull = true))) {
            expectElementStoreNullcheckFails(vcgFor("arrayInitializerNull", opts), "new form $opts")
            expectElementStoreNullcheckFails(vcgFor("arrayInitializerNullDecl", opts), "declaration form $opts")
        }
    }

    @Test
    fun testMultiDimInitializerGenerationRejected() {
        // `int[][] a = {{1},{2}}` (no `new`) has the same unsupported shape as
        // the multi-dimensional creation it is equivalent to: reject it loudly
        val ex = assertThrows(UnsupportedFeatureException::class.java) { vcgFor("multiDimInitializer", u) }
        assertTrue(ex.message!!.contains("multi-dimensional"), ex.message)
        assertTrue(ex.message!!.contains("unsupported"), ex.message)
        assertNotNull(ex.range, "diagnostic must carry the source range: ${ex.message}")
        assertTrue(ex.range!!.begin.line > 0, ex.message)
    }

    @Test
    fun testArrayCreationWithoutInitializerUnchanged() {
        // the initializer path must not change `new int[n]`: no element stores
        val res = vcgFor("makeArray", u)
        val query = res.query.toString()
        assertTrue(query.contains("anon_array_"), "expected a fresh anonymous array:\n$query")
        assertTrue(!query.contains("(store "), "unexpected element store for `new int[n]`:\n$query")
        expectAllProven(res)
    }

    @Test
    fun testBlockContractRejected() {
        // A JML block contract (`/*@ requires ..; ensures ..; @*/` before a plain
        // statement block) parses and attaches to the BlockStmt, but the engine has
        // no model for it: without the guard it would be *silently dropped* — the
        // block's requires/ensures/breaks/continues/returns would never produce
        // obligations. Generation must reject it loudly (P3.2), with the source
        // range of the offending block.
        val r = parser.parse(
            """class BlockProbe {
                   public int add(int x, int y) {
                       int z = 0;
                       /*@ requires x >= 0 && y >= 0;
                         @ ensures z == x + y;
                         @ diverges false;
                         @ signals_only \nothing;
                         @ assignable \nothing;
                         @*/
                       {
                           z = x + y;
                       }
                       return z;
                   }
               }"""
        )
        assertTrue(r.isSuccessful, r.problems.toString())
        val md = r.result.get().findAll(MethodDeclaration::class.java).first()
        assertTrue(md.findAll(BlockStmt::class.java).any { it.contracts.isNotEmpty() }, "block contract must be parsed and attached")
        val ex = assertThrows(UnsupportedFeatureException::class.java) {
            Vcg(VcgContext.of(md), u).verify()
        }
        assertTrue(ex.message!!.contains("block contracts"), ex.message)
        assertTrue(ex.message!!.contains("not modeled"), ex.message)
        assertNotNull(ex.range, "diagnostic must carry the source range: ${ex.message}")
        assertTrue(ex.range!!.begin.line > 0, ex.message)
    }

    @Test
    fun testDivergesAndAccessibleAcceptedForms() {
        // `diverges true` ("may diverge") and `accessible \everything` (no read
        // restriction) are the harmless shapes: they impose no verification
        // obligation, so generation must proceed and the contract still proves.
        for (clause in listOf(
            "diverges true;",
            "diverges_redundantly true;",
            "accessible \\everything;",
        )) {
            val md = contractProbe(clause, "ensures \\result == x;")
            val result = Vcg(VcgContext.of(md), u).verify()
            assertTrue(result.conditions.isNotEmpty(), "no VCs for `$clause`")
            expectAllProven(result)
        }
    }

    @Test
    fun testDivergesOtherFormsRejected() {
        // Any other `diverges` expression needs termination reasoning the VCG does
        // not have; silently ignoring it would drop the obligation, so reject it
        // with a source-anchored diagnostic pointing at the clause.
        for (clause in listOf(
            "diverges false",
            "diverges x > 0",
            "diverges_redundantly false",
        )) {
            val ex = assertRejectedContractClause(clause, "diverges", "termination is not modeled")
            assertTrue(ex.message!!.contains("diverges true"), ex.message)
        }
    }

    @Test
    fun testAccessibleOtherFormsRejected() {
        // Any other `accessible` clause restricts reads (read frames); the VCG does
        // not track frames, so it must reject instead of silently widening them.
        for (clause in listOf(
            "accessible \\nothing",
            "accessible this.f",
        )) {
            val ex = assertRejectedContractClause(clause, "accessible", "read frames are not modeled")
            assertTrue(ex.message!!.contains("accessible \\everything"), ex.message)
        }
    }

    @Test
    fun testDivergesInLoopContractRejected() {
        // Loop contracts are kept off the parent's child list, so the gate must
        // collect them explicitly; otherwise a `diverges` there would still be
        // silently dropped.
        val r = parser.parse(
            """
            class LoopClauseProbe {
                public int m(int x) {
                    int y = x;
                    /*@ loop_invariant y >= 0;
                      @ diverges false;
                      @*/
                    while (y > 0) {
                        y = y - 1;
                    }
                    return y;
                }
            }
            """.trimIndent()
        )
        assertTrue(r.isSuccessful, r.problems.toString())
        val md = r.result.get().findFirst(MethodDeclaration::class.java).orElseThrow()
        val clause = md.findAll(WhileStmt::class.java).single()
            .contracts.flatMap { it.clauses }
            .single { it.kind.value == JmlClauseKeyword.DIVERGES } as JmlMultiExprClause
        val ex = assertThrows(UnsupportedFeatureException::class.java) {
            Vcg(VcgContext.of(md), u).verify()
        }
        assertTrue(ex.message!!.contains("diverges"), ex.message)
        assertEquals(clause.range.orElse(null), ex.range, "diagnostic must point at the loop clause")
    }

    @Test
    fun testContractWithoutTerminationOrFrameClausesStillVerifies() {
        // Guard against over-rejection: a plain requires/ensures contract carries
        // neither clause, so the new gate must leave it untouched.
        val md = contractProbe("requires x >= 0;", "ensures \\result == x;")
        val result = Vcg(VcgContext.of(md), u).verify()
        assertTrue(result.conditions.isNotEmpty(), "no VCs for a plain contract")
        expectAllProven(result)
    }

    /** Parses a probe method carrying the given JML contract clauses. */
    private fun contractProbe(vararg contractLines: String): MethodDeclaration {
        // A `/*@ normal_behavior … @*/` block is unambiguously a *method* contract;
        // a leading `//@ accessible …` would be parsed as a class-level accessible
        // declaration instead (the two share the `accessible` keyword).
        val clauses = contractLines.joinToString("\n") { "  @ $it" }
        val r = parser.parse(
            """
            class ClauseProbe {
                /*@ normal_behavior
                $clauses
                  @*/
                public int m(int x) {
                    return x;
                }
            }
            """.trimIndent()
        )
        assertTrue(r.isSuccessful, r.problems.toString())
        return r.result.get().findFirst(MethodDeclaration::class.java).orElseThrow()
    }

    /** Verifies [contractLines] and asserts the clause-level rejection anchored at the clause. */
    private fun assertRejectedContractClause(
        clauseText: String,
        fragment: String,
        detail: String,
    ): UnsupportedFeatureException {
        val md = contractProbe("$clauseText;")
        val clause = md.contracts.flatMap { it.clauses }.single() as JmlMultiExprClause
        val ex = assertThrows(UnsupportedFeatureException::class.java) {
            Vcg(VcgContext.of(md), u).verify()
        }
        assertTrue(ex.message!!.contains(fragment), "unexpected message: ${ex.message}")
        assertTrue(ex.message!!.contains(detail), "missing detail '$detail': ${ex.message}")
        assertNotNull(ex.range, "diagnostic must carry the source range: ${ex.message}")
        assertEquals(clause.range.orElse(null), ex.range, "diagnostic must point at the clause")
        return ex
    }

    @Test
    fun testInheritedFloatingPointFieldsVerify() {
        // An inherited float/double field (scalar or array) is not declared by
        // setupContext(), which iterates the enclosing type's *own* fields. The read
        // and the write resolve the declared type from the supertype hierarchy, so
        // the slot gets the IEEE-754 sort instead of the mode's default integer
        // (which used to make the query ill-sorted). The entry value stays
        // unconstrained — a sound over-approximation.
        val cases =
            listOf(
                Triple(
                    "inherited double field",
                    """
                    class InheritedFpDoubleBase {
                        double d;
                    }
                    class InheritedFpDoubleSub extends InheritedFpDoubleBase {
                        //@ ensures d == 2.5;
                        public void m() {
                            d = 2.5;
                        }
                    }
                    """.trimIndent(),
                    "InheritedFpDoubleSub"
                ),
                Triple(
                    "inherited double array field",
                    """
                    class InheritedFpArrayBase {
                        double[] ds;
                    }
                    class InheritedFpArraySub extends InheritedFpArrayBase {
                        //@ requires ds != null && ds.length >= 1;
                        //@ ensures ds[0] == 1.5;
                        public void m() {
                            ds[0] = 1.5;
                        }
                    }
                    """.trimIndent(),
                    "InheritedFpArraySub"
                ),
                Triple(
                    "inherited float field via intermediate supertype",
                    """
                    class InheritedFpRoot {
                        float f;
                    }
                    class InheritedFpMiddle extends InheritedFpRoot {
                    }
                    class InheritedFpLeaf extends InheritedFpMiddle {
                        //@ ensures f == 0.5f;
                        public void m() {
                            f = 0.5f;
                        }
                    }
                    """.trimIndent(),
                    "InheritedFpLeaf"
                ),
            )
        for ((name, src, typeName) in cases) {
            for (options in listOf(u, b)) {
                val md = methodFromSource(src, typeName, "m")
                val result = Vcg(VcgContext.of(md), options).verify()
                assertTrue(result.conditions.isNotEmpty(), "$name: no VCs generated")
                expectAllProven(result)
            }
        }
    }

    @Test
    fun testInheritedIntegralAndStringFieldsStillVerify() {
        // Guard against over-rejection: only float/double ancestors are rejected.
        // An inherited `int`/`String` field must keep verifying.
        val src =
            """
            class IntegralSuper {
                int count;
                String label;
            }
            class IntegralSub extends IntegralSuper {
                //@ ensures \result == 1;
                public int m() {
                    return 1;
                }
            }
            """.trimIndent()
        for (options in listOf(u, b)) {
            val md = methodFromSource(src, "IntegralSub", "m")
            val result = Vcg(VcgContext.of(md), options).verify()
            assertTrue(result.conditions.isNotEmpty(), "no VCs generated")
            expectAllProven(result)
        }
    }

    @Test
    fun testIntegralMethodStillVerifies() {
        // Guard against over-rejection: only float/double is unsupported, so an
        // int/long method (with an integral field) must still be verified.
        val r = parser.parse(
            """class IntegralProbe {
                   long total;
                   //@ ensures \result == x + 1L;
                   public long m(int x) {
                       long y = x;
                       return y + 1L;
                   }
               }"""
        )
        assertTrue(r.isSuccessful, r.problems.toString())
        val md = r.result.get().findFirst(MethodDeclaration::class.java).orElseThrow()
        val result = Vcg(VcgContext.of(md), u).verify()
        assertTrue(result.conditions.isNotEmpty(), "no VCs generated for an integral method")
        expectAllProven(result)
    }

    @Test
    fun testVarLocalRejected() {
        // `var x = 1;` has no modeled type inference: without an up-front
        // rejection the unresolvable `VarType` fell back to the mode's int sort.
        val r =
            parser.parse(
                """class VarLocalProbe {
                       //@ ensures true;
                       public int m() {
                           var x = 1;
                           return x;
                       }
                   }"""
            )
        assertTrue(r.isSuccessful, r.problems.toString())
        val md = r.result.get().findFirst(MethodDeclaration::class.java).orElseThrow()
        val ex =
            assertThrows(UnsupportedFeatureException::class.java) {
                Vcg(VcgContext.of(md), u).verify()
            }
        assertTrue(ex.message!!.contains("var"), ex.message)
        assertTrue(ex.message!!.contains("type inference"), ex.message)
        assertNotNull(ex.range, "diagnostic must carry the source range: ${ex.message}")
        assertTrue(ex.range!!.begin.line > 0, ex.message)
    }

    @Test
    fun testGenericMethodRejected() {
        // `<T> T id(T x)` resolves `T` to a type variable; erasing it to the
        // reference sort would produce an ill-sorted call contract.
        val r =
            parser.parse(
                """class GenericMethodProbe {
                       //@ ensures true;
                       public <T> T id(T x) {
                           return x;
                       }
                   }"""
            )
        assertTrue(r.isSuccessful, r.problems.toString())
        val md = r.result.get().findFirst(MethodDeclaration::class.java).orElseThrow()
        val ex =
            assertThrows(UnsupportedFeatureException::class.java) {
                Vcg(VcgContext.of(md), u).verify()
            }
        assertTrue(ex.message!!.contains("generic type variable"), ex.message)
        assertTrue(ex.message!!.contains("'T'"), ex.message)
        assertNotNull(ex.range, "diagnostic must carry the source range: ${ex.message}")
        assertTrue(ex.range!!.begin.line > 0, ex.message)
    }

    @Test
    fun testGenericClassFieldRejected() {
        // A type-variable field of the enclosing type is a sibling of the
        // callable, so it needs the dedicated enclosing-type check.
        val r =
            parser.parse(
                """class GenericFieldProbe<T> {
                       T value;
                       //@ ensures true;
                       public int m() {
                           return 0;
                       }
                   }"""
            )
        assertTrue(r.isSuccessful, r.problems.toString())
        val md = r.result.get().findFirst(MethodDeclaration::class.java).orElseThrow()
        val ex =
            assertThrows(UnsupportedFeatureException::class.java) {
                Vcg(VcgContext.of(md), u).verify()
            }
        assertTrue(ex.message!!.contains("generic type variable"), ex.message)
        assertTrue(ex.message!!.contains("'T'"), ex.message)
        assertNotNull(ex.range, "diagnostic must carry the source range: ${ex.message}")
        assertTrue(ex.range!!.begin.line > 0, ex.message)
    }

    @Test
    fun testGenericClassMethodUsingFieldRejected() {
        // `<T> class Box { T value; T get() { return value; } }`: both the
        // return type and the field are type variables, so verification fails.
        val r =
            parser.parse(
                """class GenericBoxProbe<T> {
                       T value;
                       //@ ensures true;
                       public T get() {
                           return value;
                       }
                   }"""
            )
        assertTrue(r.isSuccessful, r.problems.toString())
        val md = r.result.get().findFirst(MethodDeclaration::class.java).orElseThrow()
        val ex =
            assertThrows(UnsupportedFeatureException::class.java) {
                Vcg(VcgContext.of(md), u).verify()
            }
        assertTrue(ex.message!!.contains("generic type variable"), ex.message)
        assertNotNull(ex.range, "diagnostic must carry the source range: ${ex.message}")
    }

    @Test
    fun testConcreteParameterizedAndPrimitiveTypesStillVerify() {
        // Guard against over-rejection: `List<String>` is a parameterized
        // *reference* type (erased to the reference sort), and `String`/`int`
        // remain supported — only type *variables* are rejected.
        val r =
            parser.parse(
                """import java.util.List;
                   class ErasedTypesProbe {
                       //@ ensures \result == 1;
                       public int m(List<String> xs, String s) {
                           List<String> ys = xs;
                           int n = 1;
                           return n;
                       }
                   }"""
            )
        assertTrue(r.isSuccessful, r.problems.toString())
        val md = r.result.get().findFirst(MethodDeclaration::class.java).orElseThrow()
        val result = Vcg(VcgContext.of(md), u).verify()
        assertTrue(result.conditions.isNotEmpty(), "no VCs generated for concrete parameterized types")
        expectAllProven(result)
    }

    @Test
    fun testVarInJmlQuantifierBinderIsNotRejectedAsLocal() {
        // The `var` rejection is scoped to Java locals; a `var` binding in a JML
        // quantifier (normalized to VarType by the core) must not trip it even if
        // the binder is later rejected for an unrelated, binder-specific reason.
        val r =
            parser.parse(
                """class VarQuantifierProbe {
                       //@ ensures (\forall var i; 0 <= i && i < 3; true);
                       public void m() {
                       }
                   }"""
            )
        if (!r.isSuccessful) {
            // `var` binders are a core extension; if this fixture does not parse,
            // the scope note in the test name is the only coverage possible.
            return
        }
        val md = r.result.get().findFirst(MethodDeclaration::class.java).orElseThrow()
        val thrown = runCatching { Vcg(VcgContext.of(md), u).verify() }.exceptionOrNull()
        assertFalse(
            thrown?.message?.contains("var local variable") == true,
            "JML binder `var` must not be rejected as a Java local: ${thrown?.message}"
        )
    }

    @Test
    fun testTryWithResourcesRejected() {
        // `Normalizer.normalizeTry` reads only tryBlock/catchClauses/finallyBlock;
        // a try-with-resources header was silently ignored, so the resource
        // declaration and its implicit `close()` were verified as if absent.
        // Generation must reject the construct loudly (P3.2) with the source
        // range of the offending `try`.
        val r =
            parser.parse(
                """class TryResourceProbe {
                       //@ ensures true;
                       public int read() {
                           try (java.io.ByteArrayInputStream in = new java.io.ByteArrayInputStream(new byte[0])) {
                               return in.read();
                           }
                       }
                   }"""
            )
        assertTrue(r.isSuccessful, r.problems.toString())
        val md = r.result.get().findAll(MethodDeclaration::class.java).first()
        val tryStmt = r.result.get().findAll(TryStmt::class.java).first()
        val ex =
            assertThrows(UnsupportedFeatureException::class.java) {
                Vcg(VcgContext.of(md), u).verify()
            }
        assertTrue(ex.message!!.contains("try-with-resources"), ex.message)
        assertTrue(ex.message!!.contains("unsupported"), ex.message)
        assertNotNull(ex.range, "diagnostic must carry the source range: ${ex.message}")
        assertEquals(tryStmt.range.orElse(null), ex.range, "diagnostic must point at the try statement")
    }

    @Test
    fun testPlainTryCatchFinallyStillAccepted() {
        // Guard against over-rejecting: a plain try/catch/finally without
        // resources is modeled by the normal form and must still generate VCs.
        val r =
            parser.parse(
                """class PlainTryProbe {
                       //@ requires x >= 2;
                       //@ ensures \result >= 0;
                       public int m(int x) {
                           int r = 0;
                           try {
                               r = 100 / (x - 1);
                           } catch (ArithmeticException e) {
                               r = 1;
                           } finally {
                               r = r + 1;
                           }
                           return r;
                       }
                   }"""
            )
        assertTrue(r.isSuccessful, r.problems.toString())
        val md = r.result.get().findAll(MethodDeclaration::class.java).first()
        val result = Vcg(VcgContext.of(md), u).verify()
        assertTrue(result.conditions.isNotEmpty(), "plain try/catch/finally must still generate VCs")
        expectAllProven(result)
    }

    @Test
    fun testNestedTryWithResourcesRejected() {
        // findAll(TryStmt) is recursive: a resource-bearing try nested in another
        // try must be rejected too, not only a top-level one
        val r =
            parser.parse(
                """class NestedTryResourceProbe {
                       public int read() {
                           try {
                               try (java.io.ByteArrayInputStream in = new java.io.ByteArrayInputStream(new byte[0])) {
                                   return in.read();
                               }
                           } finally {
                               //@ assert true;
                           }
                       }
                   }"""
            )
        assertTrue(r.isSuccessful, r.problems.toString())
        val md = r.result.get().findAll(MethodDeclaration::class.java).first()
        val ex = assertThrows(UnsupportedFeatureException::class.java) { Vcg(VcgContext.of(md), u).verify() }
        assertTrue(ex.message!!.contains("try-with-resources"), ex.message)
    }

    @Test
    fun testConstructorTryWithResourcesRejected() {
        // the rejection is callable-agnostic: constructors reach the same check
        val r =
            parser.parse(
                """class CtorTryResourceProbe {
                       public CtorTryResourceProbe() {
                           try (java.io.ByteArrayInputStream in = new java.io.ByteArrayInputStream(new byte[0])) {
                               in.read();
                           }
                       }
                   }"""
            )
        assertTrue(r.isSuccessful, r.problems.toString())
        val ctor = r.result.get().findAll(ConstructorDeclaration::class.java).first()
        val ex = assertThrows(UnsupportedFeatureException::class.java) { Vcg(VcgContext.of(ctor), u).verify() }
        assertTrue(ex.message!!.contains("try-with-resources"), ex.message)
    }

    @Test
    fun testUnsupportedConstructInInlinedCalleeRejected() {
        // The caller itself is supported, so the P3.2 gate on the callable passes;
        // only the callee body contains a construct the VCG cannot model. With
        // CallStrategy.INLINE the callee body is spliced in and must be gated too,
        // instead of being silently modeled or failing with an unrelated error.
        val r = parser.parse(
            """class InlineLambdaProbe {
                   //@ ensures \result >= 0;
                   public int caller(int x) {
                       return shift(x);
                   }

                   public int shift(int x) {
                       java.util.function.IntUnaryOperator f = y -> y + 1;
                       return f.applyAsInt(x);
                   }
               }"""
        )
        assertTrue(r.isSuccessful, r.problems.toString())
        val cu = r.result.get()
        val md = cu.findAll(MethodDeclaration::class.java).first { it.nameAsString == "caller" }
        val callee = cu.findAll(MethodDeclaration::class.java).first { it.nameAsString == "shift" }
        val call = md.findAll(MethodCallExpr::class.java).first { it.nameAsString == "shift" }
        val lambda = callee.findFirst(LambdaExpr::class.java).get()
        val ex = assertThrows(UnsupportedFeatureException::class.java) {
            Vcg(
                VcgContext.of(md),
                u.copy(callStrategies = mapOf(call to CallStrategy.INLINE))
            ).verify()
        }
        assertTrue(ex.message!!.contains("lambda expressions"), ex.message)
        assertNotNull(ex.range, "diagnostic must carry the source range: ${ex.message}")
        assertEquals(lambda.range.get().begin.line, ex.range!!.begin.line)
    }

    @Test
    fun testEnumMemberInInlinedCalleeRejected() {
        // Direct verification of an enum method is rejected (no ordinal/constant
        // model), but the caller here is a plain class: only the callee is declared
        // in an enum. Inlining must apply the same enum rejection instead of
        // accepting what direct verification refuses.
        val r = parser.parse(
            """class InlineEnumProbe {
                   enum Mode {
                       A;

                       public int target(int x) {
                           return x + 1;
                       }
                   }

                   //@ ensures \result >= 0;
                   public int caller(int x) {
                       return Mode.A.target(x);
                   }
               }"""
        )
        assertTrue(r.isSuccessful, r.problems.toString())
        val md = r.result.get().findAll(MethodDeclaration::class.java).first { it.nameAsString == "caller" }
        val call = md.findAll(MethodCallExpr::class.java).first { it.nameAsString == "target" }
        val ex = assertThrows(UnsupportedFeatureException::class.java) {
            Vcg(
                VcgContext.of(md),
                u.copy(callStrategies = mapOf(call to CallStrategy.INLINE))
            ).verify()
        }
        assertTrue(ex.message!!.contains("enum"), ex.message)
        assertTrue(ex.message!!.contains("Mode"), ex.message)
        assertNotNull(ex.range, "diagnostic must carry the source range: ${ex.message}")
    }

    @Test
    fun testBlockContractInInlinedCalleeRejected() {
        // Block contracts are gated by rejectUnsupported; the inlined callee body
        // must go through the same check as a directly verified callable.
        val r = parser.parse(
            """class InlineBlockProbe {
                   //@ ensures \result >= 0;
                   public int caller(int x) {
                       return extra(x);
                   }

                   public int extra(int x) {
                       int y = 0;
                       /*@ requires x >= 0;
                         @ ensures y == x;
                         @*/
                       {
                           y = x;
                       }
                       return y;
                   }
               }"""
        )
        assertTrue(r.isSuccessful, r.problems.toString())
        val md = r.result.get().findAll(MethodDeclaration::class.java).first { it.nameAsString == "caller" }
        val call = md.findAll(MethodCallExpr::class.java).first { it.nameAsString == "extra" }
        val ex = assertThrows(UnsupportedFeatureException::class.java) {
            Vcg(
                VcgContext.of(md),
                u.copy(callStrategies = mapOf(call to CallStrategy.INLINE))
            ).verify()
        }
        assertTrue(ex.message!!.contains("block contracts"), ex.message)
        assertNotNull(ex.range, "diagnostic must carry the source range: ${ex.message}")
    }

    @Test
    fun testBoxedReturnInInlinedCalleeRejected() {
        // A boxed return type is rejected for the directly verified callable; an
        // inlined callee with the same signature must fail with the same structured
        // diagnostic rather than a raw sort-mismatch later on.
        val r = parser.parse(
            """class InlineBoxedReturnProbe {
                   //@ ensures \result >= 0;
                   public int caller(int x) {
                       return boxed(x);
                   }

                   public Integer boxed(int x) {
                       return x;
                   }
               }"""
        )
        assertTrue(r.isSuccessful, r.problems.toString())
        val md = r.result.get().findAll(MethodDeclaration::class.java).first { it.nameAsString == "caller" }
        val call = md.findAll(MethodCallExpr::class.java).first { it.nameAsString == "boxed" }
        val ex = assertThrows(UnsupportedFeatureException::class.java) {
            Vcg(
                VcgContext.of(md),
                u.copy(callStrategies = mapOf(call to CallStrategy.INLINE))
            ).verify()
        }
        assertTrue(ex.message!!.contains("boxed"), ex.message)
        assertTrue(ex.message!!.contains("auto-boxing"), ex.message)
        assertNotNull(ex.range, "diagnostic must carry the source range: ${ex.message}")
    }

    @Test
    fun testLabeledStatementRejected() {
        // `label: ...` statements are not part of the normal form; generation used
        // to fail with a raw class-name diagnostic (`Statement kind not supported
        // by the normal form: LabeledStmt`). It must now reject them with a
        // dedicated, source-anchored message.
        val r = parser.parse(
            """class LabeledProbe {
                   public int m(int x) {
                       int y = 0;
                       label: {
                           y = x + 1;
                           break label;
                       }
                       return y;
                   }
               }"""
        )
        assertTrue(r.isSuccessful, r.problems.toString())
        val md = r.result.get().findAll(MethodDeclaration::class.java).first()
        val ex = assertThrows(UnsupportedFeatureException::class.java) {
            Vcg(VcgContext.of(md), u).verify()
        }
        assertTrue(ex.message!!.contains("labeled statements"), ex.message)
        assertNotNull(ex.range, "diagnostic must carry the source range: ${ex.message}")
        assertTrue(ex.range!!.begin.line > 0, ex.message)
    }

    //region for-each over Iterable/collection operands (P3.2)

    @ParameterizedTest(name = "[{index}] {0}")
    @MethodSource("nonArrayForEachRejections")
    fun testNonArrayForEachRejected(name: String, src: String) {
        // `Normalizer.normalizeForEach` desugars only arrays
        // (`for (T x : arr)` → `arr.length`/`arr[i]`). An `Iterable`/collection
        // operand used to be lowered into that shape, i.e. mis-modeled or failed
        // with an unrelated resolver error on `length`/`[]`. Generation must
        // reject it up front instead, naming the construct and carrying the range
        // of the offending for-each.
        val r = parser.parse(src)
        assertTrue(r.isSuccessful, r.problems.toString())
        val cu = r.result.get()
        val md = cu.findAll(MethodDeclaration::class.java).first { it.nameAsString == "m" }
        val loop = cu.findFirst(ForEachStmt::class.java).orElseThrow()
        val ex = assertThrows(UnsupportedFeatureException::class.java) {
            Vcg(VcgContext.of(md), u).verify()
        }
        assertTrue(ex.message!!.contains("for-each"), "unexpected message: ${ex.message}")
        assertTrue(ex.message!!.contains("Iterable"), "unexpected message: ${ex.message}")
        assertTrue(
            ex.message!!.contains("only array for-each is modeled"),
            "message must explain the array-only model: ${ex.message}"
        )
        assertNotNull(ex.range, "diagnostic must carry the source range: ${ex.message}")
        assertEquals(loop.range.orElse(null), ex.range, "diagnostic must point at the for-each: ${ex.message}")
    }

    @Test
    fun testNonArrayForEachRejectedBeforeQueryWork() {
        // The rejection is a supported-construct gate at verify entry, not a
        // query-time accident: a loop contract (invariant/decreasing) does not
        // rescue the mis-desugaring. Before the gate, this failed with an
        // unrelated error from the `length`/`size()` translation or a
        // missing-invariant diagnostic, neither of which names the for-each.
        val r = parser.parse(
            """import java.util.List;

               class ForEachContractProbe {
                   //@ ensures true;
                   public void m(List<String> list) {
                       int n = 0;
                       /*@ maintaining n >= 0;
                         @ decreasing list.size() - n;
                         @ assignable \strictly_nothing;
                         @*/
                       for (String s : list) {
                           n = n + 1;
                       }
                   }
               }"""
        )
        assertTrue(r.isSuccessful, r.problems.toString())
        val cu = r.result.get()
        val md = cu.findAll(MethodDeclaration::class.java).first { it.nameAsString == "m" }
        val loop = cu.findFirst(ForEachStmt::class.java).orElseThrow()
        val ex = assertThrows(UnsupportedFeatureException::class.java) {
            Vcg(VcgContext.of(md), u.copy(defaultLoopStrategy = LoopStrategy.INVARIANT)).verify()
        }
        assertTrue(ex.message!!.contains("for-each"), "unexpected message: ${ex.message}")
        assertTrue(ex.message!!.contains("Iterable"), "unexpected message: ${ex.message}")
        assertNotNull(ex.range, "diagnostic must carry the source range: ${ex.message}")
        assertEquals(loop.range.orElse(null), ex.range, "diagnostic must point at the for-each: ${ex.message}")
    }

    @Test
    fun testArrayForEachStillVerifies() {
        // Guard against over-rejection: array for-each keeps its index-loop
        // desugaring and must still verify in both arithmetic modes.
        val r = parser.parse(
            """class ForEachArrayProbe {
                   //@ requires a != null && a.length == 3;
                   //@ ensures \result == a[0] + a[1] + a[2];
                   public int sum(int[] a) {
                       int s = 0;
                       for (int x : a) {
                           s += x;
                       }
                       return s;
                   }
               }"""
        )
        assertTrue(r.isSuccessful, r.problems.toString())
        val md = r.result.get().findFirst(MethodDeclaration::class.java).orElseThrow()
        for (options in listOf(u, b)) {
            val res = Vcg(VcgContext.of(md), options).verify()
            assertTrue(res.conditions.isNotEmpty(), "no VCs generated for array for-each")
            expectAllProven(res)
        }
    }

    @Test
    fun testNestedArrayForEachStillVerifies() {
        // Two nested array for-each loops are desugared independently; both index
        // variables (`$idxN`) must stay distinct and bound correctly.
        val r = parser.parse(
            """class NestedForEachArrayProbe {
                   //@ requires a != null && a.length == 2 && b != null && b.length == 2;
                   //@ ensures \result == 2 * (a[0] + a[1]) + 2 * (b[0] + b[1]);
                   public int sum(int[] a, int[] b) {
                       int s = 0;
                       for (int x : a) {
                           for (int y : b) {
                               s += x + y;
                           }
                       }
                       return s;
                   }
               }"""
        )
        assertTrue(r.isSuccessful, r.problems.toString())
        val md = r.result.get().findFirst(MethodDeclaration::class.java).orElseThrow()
        val res = Vcg(VcgContext.of(md), u).verify()
        assertTrue(res.conditions.isNotEmpty(), "no VCs generated for nested array for-each")
        expectAllProven(res)
    }

    //endregion

    @ParameterizedTest(name = "[{index}] {0} -> unsupported: {1}")
    @MethodSource("unsupportedConstructs")
    fun testUnsupportedConstructsRejected(name: String, fragment: String) {
        // P3.2: constructs the VCG cannot model must abort generation with a
        // structured UnsupportedFeatureException naming the construct and
        // carrying its source range — not a generic failure or silent mis-model
        val ex = assertThrows(UnsupportedFeatureException::class.java) { vcgFor(name, u) }
        assertTrue(ex.message!!.contains(fragment), "unexpected message: ${ex.message}")
        assertNotNull(ex.range, "diagnostic must carry the source range: ${ex.message}")
        assertTrue(ex.range!!.begin.line > 0, ex.message)
    }

    @Test
    fun testEnumVerificationRejected() {
        // P3.2: an enum member has no ordinal/constant model; verifying it is
        // rejected up front with a structured diagnostic
        val en =
            cu.types.first { it.isEnumDeclaration && it.asEnumDeclaration().nameAsString == "Color" }.asEnumDeclaration()
        val md = en.methods.first { it.nameAsString == "rgb" }
        val ex = assertThrows(UnsupportedFeatureException::class.java) {
            Vcg(VcgContext.of(md), u).verify()
        }
        assertTrue(ex.message!!.contains("enum"), ex.message)
        assertTrue(ex.message!!.contains("Color"), ex.message)
        assertNotNull(ex.range, "diagnostic must carry the source range: ${ex.message}")
    }

    @Test
    fun testSwitchExpressionSupported() {
        // Java 12+ switch expressions are lowered to a chain of guarded expressions.
        val pp = JavaParser(
            ParserConfiguration()
                .setProcessJml(true)
                .setLanguageLevel(ParserConfiguration.LanguageLevel.JAVA_17)
        )
        val r = pp.parse(
            """
            class WithSwitchExpr {
                //@ ensures true;
                public int f(int x) {
                    int r = switch (x) {
                        case 1 -> 1;
                        default -> 0;
                    };
                    return r;
                }
            }
            """.trimIndent()
        )
        assertTrue(r.isSuccessful, r.problems.toString())
        val md = r.result.get().findAll(MethodDeclaration::class.java).first()
        val result = Vcg(VcgContext.of(md), u).verify()
        assertTrue(result.conditions.isNotEmpty(), "no VCs generated for switch expression")
    }

    @Test
    fun testLoopInvariantExitTiesReturnFlag() {
        // regression: with the loop handled by its invariant, the havoced return
        // flag must be tied to "the body did not return" on the exit path, so the
        // post-loop `return -1` runs and `\result == -1` proves (before the fix the
        // post-loop statements were skipped and `\result` stayed pre-loop → FAIL)
        val optsU = u.copy(defaultLoopStrategy = LoopStrategy.INVARIANT)
        val optsB = b.copy(defaultLoopStrategy = LoopStrategy.INVARIANT)
        expectAllProven(vcgFor("loopNoReturn", optsU))
        expectAllProven(vcgFor("loopNoReturn", optsB))
    }

    @Test
    fun testLoopWithoutInvariantRejectedWhenAbstracted() {
        val ex = assertThrows(IllegalArgumentException::class.java) {
            vcgFor("loopWithoutInvariant", VcgOptions(mode = VerificationMode.UNBOUNDED, defaultLoopStrategy = LoopStrategy.INVARIANT))
        }
        assertTrue(ex.message!!.contains("invariant"), ex.message)
    }

    @Test
    fun testBodylessMethodRejected() {
        val r = parser.parse(
            """
            interface WithAbstract {
                //@ requires x >= 0;
                //@ ensures \result >= 0;
                public int m(int x);
            }
            """.trimIndent()
        )
        assertTrue(r.isSuccessful, r.problems.toString())
        val md = r.result.get().findAll(MethodDeclaration::class.java).first()
        val ex = assertThrows(IllegalArgumentException::class.java) {
            Vcg(VcgContext.of(md), u).verify()
        }
        assertTrue(ex.message!!.contains("no body"), ex.message)
    }

    @Test
    fun testUnresolvedCallRejectedByDefault() {
        // P1.3: a call whose callee cannot be resolved (no JML contract, no body)
        // must fail loudly instead of silently producing an unconstrained result
        // while assuming the call touched nothing
        val ex = assertThrows(IllegalStateException::class.java) { vcgFor("callUnresolved", u) }
        assertTrue(ex.message!!.contains("no JML contract and no body"), ex.message)
    }

    @Test
    fun testUnrefinedCallHavocsFrameWithFlag() {
        // with allowUnrefinedCalls the unknown call havocs the caller-visible frame:
        // a postcondition asserting `this.val` is untouched must be falsifiable (the
        // callee may have written it), while a result read back from the field proves
        expectSomeFalsifiable(vcgFor("callUnresolvedPreservesVal", uUnrefined))
        expectAllProven(vcgFor("callUnresolvedRereads", uUnrefined))
    }

    @Test
    fun testMethodWithoutContractHasNoObligations() {
        val res = Vcg(VcgContext.of(method("incScalar")), u).verify()
        assertTrue(res.conditions.isEmpty(), "no contract means no obligations")
    }

    @Test
    fun testObligationIdsAreReadableAndSequential() {
        // ids follow <class>#<method>(<params>)#<kind>-<n>@<line>:<column>
        val res = vcgFor("bodyAssert", u)
        val idRe = Regex("^VcgExamples#bodyAssert\\(int\\)#[a-z-]+-\\d+@\\d+:\\d+$")
        res.conditions.forEachIndexed { i, vc ->
            assertTrue(idRe.matches(vc.id), "unexpected id format: ${vc.id}")
            assertEquals("VcgExamples#bodyAssert(int)", vc.id.substringBeforeLast('#'))
            assertTrue(vc.id.contains("#${vc.kind}-${i + 1}@"), "running number must increment: ${vc.id}")
        }
        assertEquals("postcondition", res.conditions.last().description)
        assertEquals("postcondition", res.conditions.last().kind)
    }

    @Test
    fun testArrayStoreBoundObligationIsEmitted() {
        val res = vcgFor("boundedStore", b.copy(checkIndex = true))
        assertTrue(res.conditions.any { it.description.contains("array store bound") })
        assertTrue(res.conditions.any { it.description.contains("postcondition") })
    }

    /** The covariance type-match obligations (distinct from the bounds `array-store`
     *  obligations, which describe themselves as `array store bound …`). */
    private fun arrayStoreTypeMatches(result: VcgResult) =
        result.conditions.filter { it.description.startsWith("store into array element") }

    /** Asserts the emitted array-store type-match obligation is a real failure. */
    private fun assertArrayStoreTypeFalsifiable(result: VcgResult) {
        Assumptions.assumeTrue(Z3.z3Installed(), "z3 not installed")
        val stores = arrayStoreTypeMatches(result)
        assertTrue(
            stores.isNotEmpty(),
            "expected an array-store type-match obligation: " +
                result.conditions.map { "${it.kind}: ${it.description}" }
        )
        val status = result.check(timeoutMillis = SolverTimeouts.perInstanceMillis)
        assertTrue(
            stores.any { status[it.id] == VcgResult.Status.FAILED },
            "the covariant store must be a falsifiable ArrayStoreException: $status"
        )
        assertTrue(
            status.values.none { it == VcgResult.Status.UNKNOWN },
            "the query must be well-sorted (no solver error/unknown): $status"
        )
    }

    @Test
    fun testArrayStoreCovariantObjectStoreIsFalsifiable() {
        // `Object[] a = new String[1]; a[0] = new Object();` compiles but throws
        // ArrayStoreException; the known runtime component type makes it checkable
        assertArrayStoreTypeFalsifiable(vcgFor("arrayStoreCovariantObject", u))
        assertArrayStoreTypeFalsifiable(vcgFor("arrayStoreCovariantObject", b))
    }

    @Test
    fun testArrayStoreProvablyStorableValuesEmitNoTypeMatch() {
        // a statically assignable value, an Object[] component (everything
        // reference-typed is storable), a primitive element, and an unknown runtime
        // component type (parameter) must not grow new obligations
        for (name in listOf(
            "arrayStoreKnownComponentProvable",
            "arrayStoreCovariantStringValue",
            "arrayStorePrimitiveNoObligation",
            "arrayStoreUnknownComponent",
        )) {
            for (options in listOf(u, b)) {
                val res = vcgFor(name, options)
                assertTrue(
                    arrayStoreTypeMatches(res).isEmpty(),
                    "$name must not emit an array-store type-match obligation: " +
                        res.conditions.map { "${it.kind}: ${it.description}" }
                )
                expectAllProven(res)
            }
        }
    }

    @Test
    fun testArrayStoreNullIsStorable() {
        // null is storable into any reference-component array; disable only the
        // engine's separate element non-null-by-default check to isolate the model
        for (options in listOf(u.copy(checkNull = false), b.copy(checkNull = false))) {
            val res = vcgFor("arrayStoreCovariantNull", options)
            assertTrue(
                arrayStoreTypeMatches(res).isEmpty(),
                "a null store must not emit an array-store type-match obligation: " +
                    res.conditions.map { "${it.kind}: ${it.description}" }
            )
            expectAllProven(res)
        }
    }

    @Test
    fun testArrayStoreTypeMatchDischargedByAllocationFact() {
        // the emitted `instanceof(o, java.lang.String)` discharges through the
        // typeof/instanceof fact of the `new String()` allocation bound to `o`
        val resU = vcgFor("arrayStoreKnownComponentObjectStaticType", u)
        assertTrue(
            arrayStoreTypeMatches(resU).isNotEmpty(),
            "expected the type-match obligation for an Object-typed value"
        )
        expectAllProven(resU)
        expectAllProven(vcgFor("arrayStoreKnownComponentObjectStaticType", b))
    }

    @Test
    fun testDivisionCheckObligationIsEmitted() {
        val res = vcgFor("boundedDiv", b.copy(checkDivision = true))
        assertTrue(res.conditions.any { it.description.contains("division by zero") })
    }

    @Test
    fun testOverflowCheckObligationIsEmitted() {
        val res = vcgFor("boundedAdd", b.copy(checkOverflow = true))
        assertTrue(res.conditions.any { it.description.contains("arithmetic overflow") })
    }

    //region implicit runtime-exception checks (P3.3: the six checks are ON by default;
    // --checks=none / explicit flags opt out)

    @Test
    fun testRuntimeChecksOnByDefault() {
        // P3.3: the default policy emits the six exception checks without flags
        for (name in listOf("derefUnchecked", "fieldDerefUnchecked", "castWrongM", "newArrayNeg", "charAtUnchecked")) {
            // library string calls are unrefined (no contract, no body): opt in so the
            // null/string checks are the only runtime conditions under test
            val res = vcgFor(name, if (name in listOf("derefUnchecked", "charAtUnchecked")) uUnrefined else u)
            assertTrue(
                res.conditions.any { it.kind in RUNTIME_KINDS },
                "expected a runtime condition in $name: " + res.conditions.map { "${it.kind}:${it.description}" }
            )
        }
    }

    @Test
    fun testRuntimeChecksOffWithNonePolicy() {
        // opt-out still works: with every check disabled no runtime condition appears
        val none = VcgOptions(mode = VerificationMode.UNBOUNDED, allowUnrefinedCalls = true).let {
            it.copy(
                checkDivision = false, checkIndex = false, checkNull = false,
                checkCast = false, checkNegativeArraySize = false, checkStringIndex = false
            )
        }
        val res = vcgFor("derefUnchecked", none)
        assertTrue(
            res.conditions.none { it.kind in RUNTIME_KINDS },
            "unexpected runtime condition: " + res.conditions.map { "${it.kind}:${it.description}" }
        )
    }

    @Test
    fun testNullCheckEmittedAndProvable() {
        expectAllProven(vcgFor("derefOk", u.copy(checkNull = true, allowUnrefinedCalls = true)))
        expectAllProven(vcgFor("derefOk", b.copy(checkNull = true, allowUnrefinedCalls = true)))
        expectAllProven(vcgFor("fieldDerefOk", u.copy(checkNull = true)))
        expectAllProven(vcgFor("fieldDerefOk", b.copy(checkNull = true)))
    }

    @Test
    fun testNullCheckFalsifiableOnUnannotatedDereference() {
        expectSomeFalsifiable(vcgFor("derefUnchecked", u.copy(checkNull = true, allowUnrefinedCalls = true)))
        expectSomeFalsifiable(vcgFor("derefUnchecked", b.copy(checkNull = true, allowUnrefinedCalls = true)))
        expectSomeFalsifiable(vcgFor("fieldDerefUnchecked", u.copy(checkNull = true)))
    }

    @Test
    fun testCastCheckProvenAndFalsifiable() {
        expectAllProven(vcgFor("castOk", u.copy(checkCast = true)))
        expectAllProven(vcgFor("castOk", b.copy(checkCast = true)))
        expectSomeFalsifiable(vcgFor("castWrongM", u.copy(checkCast = true)))
        expectSomeFalsifiable(vcgFor("castWrongM", b.copy(checkCast = true)))
    }

    @Test
    fun testNegativeArraySizeCheckFalsifiable() {
        // A negative array dimension is a real runtime failure: the fresh array's
        // length is only bound to the dimension on the successful path (`dim >= 0`),
        // so the negative-array-size obligation is falsifiable instead of being
        // implied by the non-negative length axiom.
        expectAllProven(vcgFor("newArrayOk", u.copy(checkNegativeArraySize = true)))
        expectAllProven(vcgFor("newArrayOk", b.copy(checkNegativeArraySize = true)))
        val optsU = u.copy(checkNegativeArraySize = true)
        val resU = vcgFor("newArrayNeg", optsU)
        assertTrue(
            resU.conditions.any { it.kind == "negative-array-size" },
            "expected a negative-array-size obligation, got " + resU.conditions.map { it.kind }
        )
        assertTrue(
            resU.failedConditions(timeoutMillis = SolverTimeouts.perInstanceMillis)
                .any { it.kind == "negative-array-size" },
            "negative array size must be falsifiable (UNBOUNDED)"
        )
        val optsB = b.copy(checkNegativeArraySize = true)
        val resB = vcgFor("newArrayNeg", optsB)
        assertTrue(resB.conditions.any { it.kind == "negative-array-size" })
        assertTrue(
            resB.failedConditions(timeoutMillis = SolverTimeouts.perInstanceMillis)
                .any { it.kind == "negative-array-size" },
            "negative array size must be falsifiable (BOUNDED)"
        )
    }

    @Test
    fun testNonNullArrayFieldAssumedAtEntry() {
        // P4.2: a `non_null`-declared array field is the type invariant — assumed
        // at (non-constructor) method entry, so the field derefs skip nullchecks
        // and the element store proves against the explicit length bound. The
        // entry state must carry `this.data != $null_array_...`.
        val res = vcgForIn("storeNonNullField", 8, u)
        assertTrue(
            res.query.toString().contains("\$null_array_"),
            "expected the per-sort null-array constant in the query"
        )
        assertTrue(
            res.conditions.none { it.kind == "nullcheck" },
            "a non_null field derefs skip nullchecks: " + res.conditions.map { it.kind }
        )
        expectAllProven(res)
    }

    /** Asserts the `null` store into [key] is a falsifiable, well-sorted nullcheck. */
    private fun assertNullArrayStoreFalsifiable(result: VcgResult, key: String) {
        Assumptions.assumeTrue(Z3.z3Installed(), "z3 not installed")
        val stores = result.conditions.filter {
            it.kind == "nullcheck" && it.description.startsWith("store non-null into $key")
        }
        assertTrue(
            stores.isNotEmpty(),
            "expected a `store non-null into $key` nullcheck: " +
                result.conditions.map { "${it.kind}: ${it.description}" }
        )
        val status = result.check(timeoutMillis = SolverTimeouts.perInstanceMillis)
        for (vc in stores) {
            assertEquals(
                VcgResult.Status.FAILED, status[vc.id],
                "the null store must be a real, falsifiable nullcheck (${vc.description})"
            )
        }
        assertTrue(
            status.values.none { it == VcgResult.Status.UNKNOWN },
            "the query must be well-sorted (no solver error/unknown): $status"
        )
        assertTrue(
            result.query.toString().contains("\$null_array_"),
            "expected the per-sort null-array constant in the query"
        )
    }

    @Test
    fun testNonNullArrayNullStoreIsWellSortedFalsifiable() {
        // P4.2: the `null` literal is the U-sorted reference constant. Storing it
        // into a `non_null` array location must map it onto the per-sort
        // null-array value — otherwise the non-null obligation is vacuously true
        // and the SSA equality compares an array with a `U` constant (ill-sorted).
        assertNullArrayStoreFalsifiable(vcgForCtorIn(8, u), "this.data")
        assertNullArrayStoreFalsifiable(vcgForCtorIn(8, b), "this.data")
        assertNullArrayStoreFalsifiable(vcgForIn("storeNullField", 8, u), "this.data")
        assertNullArrayStoreFalsifiable(vcgForIn("storeNullField", 8, b), "this.data")
    }

    @Test
    fun testNonNullArrayFreshStoreProves() {
        // positive control: a provably non-null array value discharges the
        // `store non-null into this.data` obligation
        expectAllProven(vcgForIn("storeFreshField", 8, u))
        expectAllProven(vcgForIn("storeFreshField", 8, b))
    }

    @Test
    fun testCompoundArrayReadsKeepElementType() {
        // `a[i] /= 2` normalizes to `a[i] = a[i] / 2` over a *cloned* array read
        // that is detached from the compilation unit, so its own resolution fails
        // and the select used to carry no Java type. The array term's declared
        // component type must still drive integer promotion: a `char` element
        // zero-extends (0xFFFF / 2 == 32767) while a `byte` element sign-extends
        // (-1 / 2 == 0).
        for (opts in listOf(u, b)) {
            expectAllProven(vcgFor("charArrayCompoundDivide", opts))
            expectAllProven(vcgFor("byteArrayCompoundDivideNegative", opts))
            // the explicit cast form and the direct (non-compound) reads stay green
            expectAllProven(vcgFor("charArrayExplicitCastDivide", opts))
            expectAllProven(vcgFor("charArrayZeroExtend", opts))
            expectAllProven(vcgFor("byteArraySignExtend", opts))
        }
        // shifts have no UNBOUNDED model (mathematical integers have no width) and
        // SMT's `div` is Euclidean (Java truncates), so the compound `>>= 1` and the
        // negative `-1 / 2` forms are checked in BOUNDED mode only
        expectAllProven(vcgFor("charArrayCompoundShift", b))
        expectAllProven(vcgFor("byteArrayCompoundDivide", b))
    }

    @Test
    fun testNonArraySortedStoreIntoArrayLocationRejected() {
        // Follow-up to #144: `(int[]) o` is a `U`-sorted reference, not an SMT
        // array. Storing it into an array-typed location used to leave an
        // ill-sorted equality (plus a vacuous non-null check); generation now
        // rejects the store with a source-anchored diagnostic. Covered on a
        // `non_null` field and on a plain `int[]` field.
        val cases = listOf(
            { vcgForIn("storeNonArrayToNonNullField", 8, u) },
            { vcgForIn("storeNonArrayToNonNullField", 8, b) },
            { vcgForIn("storeNonArrayToPlainField", 10, u) },
            { vcgForIn("storeNonArrayToPlainField", 10, b) },
        )
        for (case in cases) {
            val ex = assertThrows(UnsupportedFeatureException::class.java) { case() }
            assertTrue(ex.message!!.contains("non-array-sorted"), ex.message)
            assertNotNull(ex.range, "diagnostic must carry the source range: ${ex.message}")
            assertTrue(ex.range!!.begin.line > 0, ex.message)
        }
        // the literal `null` mapping from #144 and a fresh array store stay unchanged
        assertNullArrayStoreFalsifiable(vcgForIn("storeNullField", 8, u), "this.data")
        expectAllProven(vcgForIn("storeFreshField", 8, u))
    }

    @Test
    fun testStringIndexProvenAndFalsifiable() {
        // charAt/substring on a String literal are modeled reads (strval/strsub)
        // under the string-index feature: the bounds obligations against the
        // literal's declared length prove for in-range indices and stay
        // falsifiable for unchecked ones
        expectAllProven(vcgFor("charAtOk", u.copy(checkStringIndex = true)))
        expectAllProven(vcgFor("charAtOk", b.copy(checkStringIndex = true)))
        expectAllProven(vcgFor("subOk", u.copy(checkStringIndex = true)))
        expectSomeFalsifiable(vcgFor("charAtUnchecked", u.copy(checkStringIndex = true)))
        expectSomeFalsifiable(vcgFor("charAtUnchecked", b.copy(checkStringIndex = true)))
    }

    @Test
    fun testStringLengthIsModelReadUnderFlag() {
        // `String.length()` becomes a model length read instead of an opaque
        // contract-call result: the uninterpreted `stringLength` function in
        // BOUNDED mode, the native `(seq.len (strContent s))` term in UNBOUNDED.
        val so = u.copy(checkStringIndex = true, allowUnrefinedCalls = true)
        val res = vcgFor("derefOk", so)
        // default policy (P3.3) also emits a nullcheck for the `s.length()` receiver;
        // it is discharged by `requires s != null`, and the string length still comes
        // from the model
        assertTrue(
            res.conditions.any { it.kind == "nullcheck" },
            "expected a default-on nullcheck: " + res.conditions.map { it.kind }
        )
        expectAllProven(res)
        // the length reads come from the native content sequence in U mode
        assertTrue(res.query.toString().contains("seq.len"), "expected a seq.len model read in U mode")
        assertTrue(res.query.toString().contains("strContent"), "expected a strContent model read in U mode")
        // ...and from the stringLength function in BOUNDED mode
        val bRes = vcgFor("derefOk", b.copy(checkStringIndex = true, allowUnrefinedCalls = true))
        expectAllProven(bRes)
        assertTrue(bRes.query.toString().contains("stringLength"), "expected a stringLength model read in B mode")
    }

    @Test
    fun testStringModeledOperations() {
        // P4.3: equals/charAt/concat/indexOf become abstract-string model reads
        // (steq/strval/strcat/strindex) under the string-index feature instead of
        // opaque unrefined library calls, so String-heavy methods verify
        val so = u.copy(checkStringIndex = true)
        expectAllProven(vcgFor("stringSelfEquals", so))
        expectAllProven(vcgFor("stringCharAtIndexOf", so))
        expectAllProven(vcgFor("stringConcatLen", so))
        expectAllProven(vcgFor("stringConcatLen", b.copy(checkStringIndex = true)))
        expectAllProven(vcgFor("stringIndexOfAbsent", so))
        // without a length guard even a first-position content claim stays
        // unprovable: the bounds obligation and the charAt content are both
        // falsifiable
        expectSomeFalsifiable(vcgFor("stringCharAtUnknown", so))
        // the model must not be needed when the feature is off: the same
        // methods then stay on the unrefined path (rejected without the flag)
        val off = u.copy(checkStringIndex = false, allowUnrefinedCalls = false)
        assertThrows(IllegalStateException::class.java) { vcgFor("stringConcatLen", off) }
    }

    @Test
    fun testStringModelExtended() {
        // P4.3 extension: substring / startsWith / replace(char, char) /
        // indexOf(String) become abstract-string model reads (strsub/strsub2/
        // strpre/strrep/strfind) under the string-index feature, and string
        // literals bind their per-position content so literal-based proofs
        // discharge through the char reads
        val so = u.copy(checkStringIndex = true)
        val soB = b.copy(checkStringIndex = true)
        // substring: length is the slice width (both overloads)
        expectAllProven(vcgFor("substringLen", so))
        expectAllProven(vcgFor("substringLen", soB))
        expectAllProven(vcgFor("substringLen2", so))
        expectAllProven(vcgFor("substringLen2", soB))
        // startsWith: literal prefix + parameter prefix (explicit receiver)
        expectAllProven(vcgFor("literalStartsWith", so))
        expectAllProven(vcgFor("literalStartsWith", soB))
        expectAllProven(vcgFor("startsWithLengthBound", so))
        expectAllProven(vcgFor("startsWithLengthBound", soB))
        // replace(char, char): length-preserving and content-mapping
        expectAllProven(vcgFor("replaceLen", so))
        expectAllProven(vcgFor("replaceLen", soB))
        expectAllProven(vcgFor("replaceContentAt0", so))
        expectAllProven(vcgFor("replaceContentAt0", soB))
        // a prefix claim the model cannot support stays falsifiable: the
        // broken fixture's receiver is too short for the "ab" prefix
        expectSomeFalsifiable(vcgFor("literalStartsWithBroken", so))
        expectSomeFalsifiable(vcgFor("literalStartsWithBroken", soB))
        // indexOf(String) is substring search (strfind): the result-domain
        // axiom bounds a found position, the empty needle matches at 0, a
        // non-negative result pins the matched suffix, and a -1 result rules
        // out any in-range suffix-prefix claim
        expectAllProven(vcgFor("stringIndexOfLen", so))
        expectAllProven(vcgFor("stringIndexOfLen", soB))
        expectAllProven(vcgFor("stringIndexOfEmpty", so))
        expectAllProven(vcgFor("stringIndexOfEmpty", soB))
        expectAllProven(vcgFor("stringIndexOfFoundSuffix", so))
        expectAllProven(vcgFor("stringIndexOfFoundSuffix", soB))
        expectAllProven(vcgFor("stringIndexOfAbsentSuffix", so))
        expectAllProven(vcgFor("stringIndexOfAbsentSuffix", soB))
        expectAllProven(vcgFor("stringIndexOfString", so))
        // minimality is only derivable from a ground non-match at an earlier
        // position: the searched needle occurs at 0, so a later-occurrence
        // model keeps the wrong-position claim satisfiable (real Java: 0).
        // This checks out in UNBOUNDED mode, where indexOf(String) is the
        // native `seq.indexof` and the query carries no quantified string
        // axioms; BOUNDED mode keeps the quantified search axioms, which MBQI
        // cannot decide in the falsifiable direction (model construction must
        // satisfy them: the check churns), so the B-mode run is not part of
        // the suite (documented in doc/vcg-semantics-plan.md).
        expectSomeFalsifiable(vcgFor("stringIndexOfWrong", so))
    }

    //endregion

    //region P4.3 extension: String + concatenation and read-only methods

    @Test
    fun testStringConcatAndReadOnlyMethods() {
        // Java `String +` lowers to the abstract-string model: `strcat` in
        // BOUNDED mode, native `(seq.++)` content in UNBOUNDED, a fresh
        // one-character string for char operands and the literal "null" for a
        // null operand. isEmpty/contains reuse the length and substring-search
        // reads.
        val so = u.copy(checkStringIndex = true)
        val soB = b.copy(checkStringIndex = true)
        // "a" + "b": length and per-position content in both modes
        expectAllProven(vcgFor("stringPlusLiterals", so))
        expectAllProven(vcgFor("stringPlusLiterals", soB))
        // extensional equality against the expected literal (UNBOUNDED-native
        // content equality; BOUNDED steq needs the quantified length/content axioms)
        expectAllProven(vcgFor("stringPlusLiteralsEquals", so))
        // a wrong length stays falsifiable. The BOUNDED run is not part of the
        // suite: its negated length claim must *satisfy* the quantified `strcat`
        // length/content axioms, which MBQI cannot decide (the check churns);
        // UNBOUNDED mode reads the native `(seq.len (seq.++ …))` instead.
        expectSomeFalsifiable(vcgFor("stringPlusWrongLen", so))
        // parameter operands: the concatenation's content/length compose
        expectAllProven(vcgFor("stringPlusParamsEquals", so))
        expectAllProven(vcgFor("stringPlusParamsLen", so))
        expectAllProven(vcgFor("stringPlusParamsLen", soB))
        // char operands append/prepend a one-character string
        expectAllProven(vcgFor("stringPlusChar", so))
        expectAllProven(vcgFor("stringPlusChar", soB))
        expectAllProven(vcgFor("stringPlusCharLeft", so))
        expectAllProven(vcgFor("stringPlusCharLeft", soB))
        // a null literal renders as "null"
        expectAllProven(vcgFor("stringPlusNull", so))
        // isEmpty
        expectAllProven(vcgFor("stringIsEmpty", so))
        expectAllProven(vcgFor("stringIsEmpty", soB))
        expectAllProven(vcgFor("stringNonEmpty", so))
        expectAllProven(vcgFor("stringNonEmpty", soB))
        // contains: found/absent
        expectAllProven(vcgFor("stringContainsFound", so))
        expectAllProven(vcgFor("stringContainsFound", soB))
        expectAllProven(vcgFor("stringContainsAbsent", so))
        expectAllProven(vcgFor("stringContainsAbsent", soB))
        // without the string model the same node is rejected loudly instead of
        // falling into the numeric translator's ill-sorted `+`
        val off = u.copy(checkStringIndex = false, allowUnrefinedCalls = true)
        val ex = assertThrows(UnsupportedFeatureException::class.java) { vcgFor("stringPlusLiterals", off) }
        assertTrue(ex.message!!.contains("concatenation"), ex.message)
        assertNotNull(ex.range, ex.message)
    }

    //endregion

    //region constructor contracts at creation sites (P2.1)

    @Test
    fun testConstructorRequiresViolatedAtCreationSite() {
        // `new Counter(-1)` violates the constructor's requires: the precondition
        // obligation at the creation site is falsifiable
        for (options in listOf(u, b)) {
            val res = vcgFor("ctorRequiresViolated", options)
            assertTrue(
                res.conditions.any { it.kind == "precondition" && it.description.contains("constructor") },
                "expected a constructor-precondition obligation: " +
                    res.conditions.map { "${it.kind}:${it.description}" }
            )
            expectSomeFalsifiable(res)
        }
    }

    @Test
    fun testConstructorRequiresEstablishedAtCreationSite() {
        // `new Counted(5)` discharges the requires; the ensures pins count, so the
        // postcondition holds through the later `get()` contract call
        expectAllProven(vcgFor("useCountedCtor", u))
        expectAllProven(vcgFor("useCountedCtor", b))
    }

    @Test
    fun testConstructorEstablishedInvariantUsableByCaller() {
        // the contract pins nothing via ensures (count stays unconstrained), so the
        // body assert only discharges through the assumed class invariant of the
        // constructed type (P2.1 step 2)
        expectAllProven(vcgFor("ctorInvariantUsable", u))
        expectAllProven(vcgFor("ctorInvariantUsable", b))
    }

    //endregion

    //region constant field initializers (P2.2)

    @Test
    fun testStaticFinalConstantsFoldIntoEntry() {
        // `static final` constant initializers (plus the arithmetic folded through
        // them) are bound at method entry, so the ensures silently discharges where
        // the field used to be unconstrained (havoc)
        expectAllProven(vcgFor("p22StaticFinalBlocks", u))
        expectAllProven(vcgFor("p22StaticFinalBlocks", b))
        expectAllProven(vcgFor("p22StaticFinalBool", u))
        expectAllProven(vcgFor("p22StaticFinalBool", b))
        expectAllProven(vcgFor("p22ConstantShapes", u))
        expectAllProven(vcgFor("p22ConstantShapes", b))
    }

    @Test
    fun testNonConstantInitializerStaysUnconstrained() {
        // a non-constant initializer (method call) is never folded: the field keeps
        // its unconstrained slot, so the spec that depends on it is falsifiable
        expectSomeFalsifiable(vcgFor("p22NonConstInit", u))
        expectSomeFalsifiable(vcgFor("p22NonConstInit", b))
    }

    @Test
    fun testForwardRefInitializerStaysUnconstrained() {
        // JLS 8.3.3 textual order: an initializer only sees earlier-declared
        // fields, so a forward reference is not folded (stays unconstrained)
        expectSomeFalsifiable(vcgFor("p22ForwardRefInstance", u))
        expectSomeFalsifiable(vcgFor("p22ForwardRefInstance", b))
    }

    @Test
    fun testConstantInstanceInitializersProveConstructor() {
        // the initializer (`count = 0`) runs before the ctor body, so an empty
        // default ctor still establishes `count == 0` and `invariant count >= 0`
        expectAllProven(vcgForCtorIn(6, u))
        expectAllProven(vcgForCtorIn(6, b))
    }

    @Test
    fun testFinalInstanceConstantReadableInMethod() {
        // a `final` instance constant can never be rewritten by any constructor,
        // so cap == 5 holds for every instance method entry
        expectAllProven(vcgForIn("capacity", 6, u))
        expectAllProven(vcgForIn("capacity", 6, b))
    }

    @Test
    fun testMutableInstanceInitializerNotUsedInMethods() {
        // soundness boundary: `count` is mutable instance state, so the method may
        // run on an object built by the (int n) ctor that overwrote it — the
        // initializer is NOT folded into method entry, and `\result == 0` stays
        // unprovable even though the default constructor establishes count == 0
        expectSomeFalsifiable(vcgForIn("countAfterAnyCtor", 6, u))
        expectSomeFalsifiable(vcgForIn("countAfterAnyCtor", 6, b))
    }

    //endregion

    //region instance initializer blocks and non-constant field initializers (P2.3)

    /** Parses an inline compilation unit and returns the [typeName] constructor. */
    private fun ctorFromSource(src: String, typeName: String): ConstructorDeclaration {
        val r = parser.parse(src)
        assertTrue(r.isSuccessful, r.problems.toString())
        val cls = r.result.get().findAll(com.github.javaparser.ast.body.ClassOrInterfaceDeclaration::class.java)
            .first { it.nameAsString == typeName }
        return cls.constructors.first()
    }

    /** Parses an inline compilation unit and returns a method of [typeName]. */
    private fun methodFromSource(src: String, typeName: String, methodName: String): MethodDeclaration {
        val r = parser.parse(src)
        assertTrue(r.isSuccessful, r.problems.toString())
        val cls = r.result.get().findAll(com.github.javaparser.ast.body.ClassOrInterfaceDeclaration::class.java)
            .first { it.nameAsString == typeName }
        return cls.methods.first { it.nameAsString == methodName }
    }

    @Test
    fun testInstanceInitializerBlockRunsBeforeConstructorBody() {
        // JLS 12.5: an instance initializer block runs before the constructor body,
        // so a postcondition may rely on the state it establishes
        val ctor = ctorFromSource(
            """
            class InitBlockCtor {
                int count;

                { count = 5; }

                //@ ensures count == 5;
                public InitBlockCtor() {
                }
            }
            """.trimIndent(),
            "InitBlockCtor"
        )
        for (options in listOf(u, b)) {
            val res = Vcg(VcgContext.of(ctor), options).verify()
            assertTrue(res.conditions.isNotEmpty(), "no VCs generated")
            expectAllProven(res)
        }
    }

    @Test
    fun testForwardReferenceReadsDefault() {
        // JLS 8.3.3/12.5: `a` is initialized before `b`, so `this.b` reads the
        // default 0 and `a` becomes 1; the eventual `b = 5` must not leak backwards
        val ctor = ctorFromSource(
            """
            class ForwardRefCtor {
                int a = this.b + 1;
                int b = 5;

                //@ ensures a == 1;
                public ForwardRefCtor() {
                }
            }
            """.trimIndent(),
            "ForwardRefCtor"
        )
        for (options in listOf(u, b)) {
            val res = Vcg(VcgContext.of(ctor), options).verify()
            assertTrue(res.conditions.isNotEmpty(), "no VCs generated")
            expectAllProven(res)
        }
    }

    @Test
    fun testForwardReferenceFalsePostconditionFalsifiable() {
        // the unsound alternative: if the entry pin leaked `b == 5`, `a == 6`
        // would be proved even though Java computes `a == 1`
        val ctor = ctorFromSource(
            """
            class ForwardRefFalse {
                int a = this.b + 1;
                int b = 5;

                //@ ensures a == 6;
                public ForwardRefFalse() {
                }
            }
            """.trimIndent(),
            "ForwardRefFalse"
        )
        for (options in listOf(u, b)) {
            expectSomeFalsifiable(Vcg(VcgContext.of(ctor), options).verify())
        }
    }

    @Test
    fun testInitializerBlockForwardReferenceReadsDefault() {
        // the same default-value rule through an initializer block
        val ctor = ctorFromSource(
            """
            class ForwardRefBlock {
                int a;
                int b;

                { a = b + 1; b = 5; }

                //@ ensures a == 1 && b == 5;
                public ForwardRefBlock() {
                }
            }
            """.trimIndent(),
            "ForwardRefBlock"
        )
        for (options in listOf(u, b)) {
            val res = Vcg(VcgContext.of(ctor), options).verify()
            assertTrue(res.conditions.isNotEmpty(), "no VCs generated")
            expectAllProven(res)
        }
    }

    @Test
    fun testNonNullArrayFieldInitializer() {
        // the synthetic field assignment now carries the declarator's origin; a
        // non_null array field would otherwise NPE in the nullcheck path
        val ctor = ctorFromSource(
            """
            class NonNullArrayInit {
                /*@ non_null @*/ int[] data = new int[3];

                //@ ensures data != null && data.length == 3;
                public NonNullArrayInit() {
                }
            }
            """.trimIndent(),
            "NonNullArrayInit"
        )
        for (options in listOf(u, b)) {
            val res = Vcg(VcgContext.of(ctor), options).verify()
            assertTrue(res.conditions.isNotEmpty(), "no VCs generated")
            expectAllProven(res)
        }
    }

    @Test
    fun testInitializerLoopIdsDoNotCollideWithBody() {
        // a break in an initializer loop must not disable the constructor body's
        // loop: both normalisation passes share one Normalizer, so the IDs differ
        val ctor = ctorFromSource(
            """
            class InitLoopBodyBreak {
                int x;

                {
                    int i = 0;
                    while (i < 3) {
                        if (i == 2) break;
                        i = i + 1;
                    }
                    x = i;
                }

                //@ ensures x == 11;
                public InitLoopBodyBreak() {
                    int j = 0;
                    while (j < 3) {
                        if (j == 1) break;
                        j = j + 1;
                    }
                    x = j + 10;
                }
            }
            """.trimIndent(),
            "InitLoopBodyBreak"
        )
        for (options in listOf(u, b)) {
            val res = Vcg(VcgContext.of(ctor), options).verify()
            assertTrue(res.conditions.isNotEmpty(), "no VCs generated")
            expectAllProven(res)
        }
    }

    @Test
    fun testInitializerLambdaIsRejected() {
        // initializer expressions are now executed, so they must go through the
        // same supported-construct gate as the constructor body
        val ctor = ctorFromSource(
            """
            class LambdaInit {
                Runnable r = () -> {};

                public LambdaInit() {
                }
            }
            """.trimIndent(),
            "LambdaInit"
        )
        val ex = assertThrows(UnsupportedFeatureException::class.java) {
            Vcg(VcgContext.of(ctor), u).verify()
        }
        assertTrue(ex.message!!.contains("lambda expressions"), ex.message)
        assertNotNull(ex.range)
    }

    @Test
    fun testInitializerJmlKeywordIsRejected() {
        // `\fresh` inside an initializer previously failed with an unrelated
        // resolver error; the P3.2 gate must report it with a source range
        val ctor = ctorFromSource(
            """
            class FreshInit {
                Object o;

                {
                    //@ assert \fresh(o);
                }

                public FreshInit() {
                }
            }
            """.trimIndent(),
            "FreshInit"
        )
        val ex = assertThrows(UnsupportedFeatureException::class.java) {
            Vcg(VcgContext.of(ctor), u).verify()
        }
        assertTrue(ex.message!!.contains("\\fresh"), ex.message)
        assertNotNull(ex.range)
    }

    @Test
    fun testNonConstantFieldInitializerRunsBeforeConstructorBody() {
        // a non-constant instance field initializer (a helper call) is executed
        // before the body; the helper's contract supplies its result
        val ctor = ctorFromSource(
            """
            class FieldInitCtor {
                int x = compute();

                //@ ensures \result == 7;
                int compute() {
                    return 7;
                }

                //@ ensures x == 7;
                public FieldInitCtor() {
                }
            }
            """.trimIndent(),
            "FieldInitCtor"
        )
        for (options in listOf(u, b)) {
            val res = Vcg(VcgContext.of(ctor), options).verify()
            assertTrue(res.conditions.isNotEmpty(), "no VCs generated")
            expectAllProven(res)
        }
    }

    @Test
    fun testInstanceInitializersRunInDeclarationOrder() {
        // field initializers and blocks are interleaved in textual order (JLS 12.5),
        // so a block may read a field initialized earlier in the class body
        val ctor = ctorFromSource(
            """
            class InitOrderCtor {
                int a = 2;
                int b;

                { b = a + 3; }

                //@ ensures a == 2 && b == 5;
                public InitOrderCtor() {
                }
            }
            """.trimIndent(),
            "InitOrderCtor"
        )
        for (options in listOf(u, b)) {
            val res = Vcg(VcgContext.of(ctor), options).verify()
            assertTrue(res.conditions.isNotEmpty(), "no VCs generated")
            expectAllProven(res)
        }
    }

    @Test
    fun testConstructorBodyWinsOverInitializer() {
        // initializers run before the body, so the body's write is the final value
        val ctor = ctorFromSource(
            """
            class InitBodyWins {
                int x = 5;

                //@ ensures x == 7;
                public InitBodyWins() {
                    x = 7;
                }
            }
            """.trimIndent(),
            "InitBodyWins"
        )
        for (options in listOf(u, b)) {
            val res = Vcg(VcgContext.of(ctor), options).verify()
            assertTrue(res.conditions.isNotEmpty(), "no VCs generated")
            expectAllProven(res)
        }
    }

    @Test
    fun testConstructorEntryDefaults() {
        // before the instance initializers run, every instance field holds its
        // JLS default (0 / false / null), for primitives, references and arrays
        val ctor = ctorFromSource(
            """
            class EntryDefaultsCtor {
                int i;
                boolean flag;
                Object o;
                int[] arr;

                //@ ensures i == 0 && flag == false && o == null && arr == null;
                public EntryDefaultsCtor() {
                }
            }
            """.trimIndent(),
            "EntryDefaultsCtor"
        )
        for (options in listOf(u, b)) {
            val res = Vcg(VcgContext.of(ctor), options).verify()
            assertTrue(res.conditions.isNotEmpty(), "no VCs generated")
            expectAllProven(res)
        }
    }

    @Test
    fun testOldInConstructorPostcondition() {
        // `\old` in a constructor sees the entry state, i.e. the JLS default, not
        // the value the initializer establishes
        val ctor = ctorFromSource(
            """
            class OldInitCtor {
                int x;

                { x = 5; }

                //@ ensures x == 5 && \old(x) == 0;
                public OldInitCtor() {
                }
            }
            """.trimIndent(),
            "OldInitCtor"
        )
        for (options in listOf(u, b)) {
            val res = Vcg(VcgContext.of(ctor), options).verify()
            assertTrue(res.conditions.isNotEmpty(), "no VCs generated")
            expectAllProven(res)
        }
    }

    @Test
    fun testFinalConstantInitializerInConstructor() {
        // a final instance constant is established by executing its initializer,
        // not by an entry pin (constructors pin no instance fields any more)
        val ctor = ctorFromSource(
            """
            class FinalInitCtor {
                final int f = 3;

                //@ ensures f == 3;
                public FinalInitCtor() {
                }
            }
            """.trimIndent(),
            "FinalInitCtor"
        )
        for (options in listOf(u, b)) {
            val res = Vcg(VcgContext.of(ctor), options).verify()
            assertTrue(res.conditions.isNotEmpty(), "no VCs generated")
            expectAllProven(res)
        }
    }

    @Test
    fun testSuperclassFieldStaysUnconstrained() {
        // boundary: the superclass constructor/initializers are not executed, so an
        // inherited field stays unconstrained in the subclass constructor
        val ctor = ctorFromSource(
            """
            class SuperFieldBase {
                int b = 99;
            }

            class SuperFieldCtor extends SuperFieldBase {
                //@ ensures b == 0;
                public SuperFieldCtor() {
                }
            }
            """.trimIndent(),
            "SuperFieldCtor"
        )
        for (options in listOf(u, b)) {
            expectSomeFalsifiable(Vcg(VcgContext.of(ctor), options).verify())
        }
    }

    @Test
    fun testRequiresOnInstanceFieldSeesDefault() {
        // Defaults are asserted after `assumeRequires()`, so a constructor
        // `requires` that mentions an instance field sees its JLS default. A
        // non-default requirement makes the entry state unsatisfiable, so every
        // postcondition is vacuously proven (documented, sound under the default
        // pre-state).
        val vacuous = ctorFromSource(
            """
            class RequiresFieldVacuous {
                int x = 5;

                //@ requires x == 5;
                //@ ensures x == 6;
                public RequiresFieldVacuous() {
                }
            }
            """.trimIndent(),
            "RequiresFieldVacuous"
        )
        // ...whereas a requirement that matches the default is genuine: the
        // initializer then establishes the postcondition for real.
        val genuine = ctorFromSource(
            """
            class RequiresFieldDefaultOk {
                int x = 5;

                //@ requires x == 0;
                //@ ensures x == 5;
                public RequiresFieldDefaultOk() {
                }
            }
            """.trimIndent(),
            "RequiresFieldDefaultOk"
        )
        for (options in listOf(u, b)) {
            val vacuousRes = Vcg(VcgContext.of(vacuous), options).verify()
            assertTrue(vacuousRes.conditions.isNotEmpty(), "no VCs generated")
            expectAllProven(vacuousRes)

            val genuineRes = Vcg(VcgContext.of(genuine), options).verify()
            assertTrue(genuineRes.conditions.isNotEmpty(), "no VCs generated")
            expectAllProven(genuineRes)
        }
    }

    @Test
    fun testMethodDoesNotRunInstanceInitializers() {
        // soundness boundary: an ordinary method may run on a receiver built by any
        // constructor (which may overwrite the field after the initializer), so
        // methods must NOT assume the instance initializer's effect
        val md = methodFromSource(
            """
            class InitMethodBoundary {
                int count;

                { count = 5; }

                //@ ensures \result == 5;
                public int countViaMethod() {
                    return count;
                }
            }
            """.trimIndent(),
            "InitMethodBoundary",
            "countViaMethod"
        )
        for (options in listOf(u, b)) {
            expectSomeFalsifiable(Vcg(VcgContext.of(md), options).verify())
        }
    }

    @Test
    fun testNonEmptyStaticInitializerBlockRejected() {
        // class initialization is not modeled: a non-empty `static { ... }` block
        // may write mutable static state or call methods, so its effects cannot be
        // executed at callable entry (the field may already differ from the
        // initializer's value). Reject it with a source-anchored diagnostic instead
        // of silently ignoring the block and leaving the field unconstrained.
        val md = methodFromSource(
            """
            class StaticInitMutable {
                static int MUTABLE;

                static { MUTABLE = 5; }

                //@ ensures \result == 5;
                public int probe() {
                    return MUTABLE;
                }
            }
            """.trimIndent(),
            "StaticInitMutable",
            "probe"
        )
        val block = md.findAncestor(ClassOrInterfaceDeclaration::class.java).orElseThrow()
            .members.filterIsInstance<InitializerDeclaration>().first()
        for (options in listOf(u, b)) {
            val ex = assertThrows(UnsupportedFeatureException::class.java) {
                Vcg(VcgContext.of(md), options).verify()
            }
            assertTrue(ex.message!!.contains("static initializer"), ex.message)
            assertEquals(block.range.orElse(null), ex.range, "diagnostic must anchor at the block")
        }
    }

    @Test
    fun testEmptyStaticInitializerBlockAllowed() {
        // an empty `static { }` has no effect, so it stays verifiable
        val md = methodFromSource(
            """
            class EmptyStaticInit {
                static { }

                //@ ensures \result == 1;
                public int one() {
                    return 1;
                }
            }
            """.trimIndent(),
            "EmptyStaticInit",
            "one"
        )
        for (options in listOf(u, b)) {
            expectAllProven(Vcg(VcgContext.of(md), options).verify())
        }
    }

    @Test
    fun testConstantFinalFieldWithoutBlockStillFolded() {
        // existing behavior: a `static final` field initializer is folded at entry,
        // independent of the static-initializer boundary
        val md = methodFromSource(
            """
            class ConstantFinalNoBlock {
                static final int C = 5;

                //@ ensures \result == 5;
                public int get() {
                    return C;
                }
            }
            """.trimIndent(),
            "ConstantFinalNoBlock",
            "get"
        )
        for (options in listOf(u, b)) {
            expectAllProven(Vcg(VcgContext.of(md), options).verify())
        }
    }

    @Test
    fun testConstantFinalAssignmentStaticBlockRejected() {
        // narrower support (documented): assigning a constant to a `static final`
        // field from a static block is still a non-empty block and is rejected
        // rather than executed or folded
        val md = methodFromSource(
            """
            class ConstantFinalInBlock {
                static final int C;

                static { C = 5; }

                //@ ensures \result == 5;
                public int get() {
                    return C;
                }
            }
            """.trimIndent(),
            "ConstantFinalInBlock",
            "get"
        )
        for (options in listOf(u, b)) {
            val ex = assertThrows(UnsupportedFeatureException::class.java) {
                Vcg(VcgContext.of(md), options).verify()
            }
            assertTrue(ex.message!!.contains("static initializer"), ex.message)
        }
    }

    @Test
    fun testStaticInitializerBlockWithMethodCallRejected() {
        // a static block that calls a method may mutate arbitrary state; it must be
        // rejected, not approximated by the field's default or its constant value
        val md = methodFromSource(
            """
            class StaticInitCall {
                static int count;

                private static int assign() { return 9; }

                static { count = assign(); }

                //@ ensures \result == 9;
                public int probe() {
                    return count;
                }
            }
            """.trimIndent(),
            "StaticInitCall",
            "probe"
        )
        val ex = assertThrows(UnsupportedFeatureException::class.java) {
            Vcg(VcgContext.of(md), u).verify()
        }
        assertTrue(ex.message!!.contains("static initializer"), ex.message)
    }

    //endregion

    @Test
    fun testBodyAssertObligationCarriesSourceRange() {
        val res = vcgFor("bodyAssert", u)
        val a = res.conditions.firstOrNull { it.description.contains("assert") }
        assertTrue(a != null, "expected an assert obligation")
        assertTrue(a!!.range != null, "assert obligation should carry a source range")
    }

    @Test
    fun testPreconditionObligationCarriesCalleeName() {
        val res = vcgFor("useInc", uContract)
        assertTrue(res.conditions.any { it.description.contains("precondition of inc") })
    }

    //endregion

    //region options and context helper coverage

    @Test
    fun testExplicitLoopStrategyOverride() {
        // an annotated loop with an explicit loopStrategies entry must use the override
        // instead of the annotation-driven default (LOOP_CONTRACT is never chosen here)
        val loop = method("sumInvariant").findAll(WhileStmt::class.java).first()
        val opts = VcgOptions(
            mode = VerificationMode.UNBOUNDED,
            defaultLoopStrategy = LoopStrategy.UNROLL,
            loopStrategies = mapOf<Node, LoopStrategy>(loop to LoopStrategy.UNROLL),
            loopUnrollDepth = mapOf<Node, Int>(loop to 5),
            // `n` is unbounded: the override is checked within the unrolling depth
            checkUnwinding = false,
        )
        expectAllProven(vcgFor("sumInvariant", opts))
    }

    @Test
    fun testExplicitUnannotatedLoopStrategyOverride() {
        // a *plain* (unannotated) loop forced to UNROLL through the options map
        val loop = method("loopWithoutInvariant").findAll(WhileStmt::class.java).first()
        val opts = VcgOptions(
            mode = VerificationMode.UNBOUNDED,
            loopStrategies = mapOf<Node, LoopStrategy>(loop to LoopStrategy.UNROLL),
            loopUnrollDepth = mapOf<Node, Int>(loop to 3),
            checkUnwinding = false,
        )
        val res = vcgFor("loopWithoutInvariant", opts)
        assertEquals(1, res.conditions.size, "only the postcondition obligation")
        expectAllProven(res)
    }

    @Test
    fun testExplicitCallStrategyOverride() {
        // a call whose callStrategies entry forces INLINE despite the default CONTRACT
        val call = method("useInc").findAll(MethodCallExpr::class.java).first { it.nameAsString == "inc" }
        val opts = VcgOptions(
            mode = VerificationMode.UNBOUNDED,
            defaultCallStrategy = CallStrategy.CONTRACT,
            callStrategies = mapOf(call to CallStrategy.INLINE),
        )
        expectAllProven(vcgFor("useInc", opts))
    }

    //region callee signals / signals_only at contract call sites

    @Test
    fun testCallSignalsOnlyNothingTreatsCallAsNonThrowing() {
        // `signals_only \nothing` restricts the callee to normal completion: the
        // post-call assertion sees the callee's `ensures` (and no `$exc` path).
        for (opts in listOf(uContract, bContract)) {
            expectAllProven(vcgFor("callSignalsOnlyNothing", opts))
        }
    }

    @Test
    fun testCallSignalsOnlyCatchPathProven() {
        // `signals_only ArithmeticException` keeps an exceptional call outcome
        // possible, so the caller's catch clause is live and both paths prove.
        for (opts in listOf(uContract, bContract)) {
            expectAllProven(vcgFor("callSignalsOnlyCatch", opts))
        }
    }

    @Test
    fun testCallSignalsAssumedOnCatchPath() {
        // the catch path assumes `signals (ArithmeticException e) e != null`; the
        // caller's postcondition needs `e != null` to return 0.
        for (opts in listOf(uContract, bContract)) {
            expectAllProven(vcgFor("callSignalsCatchAssumes", opts))
        }
    }

    @Test
    fun testCallSignalsPerSpecCaseProven() {
        // only the second spec case's signals clause guards the exceptional path;
        // the first case's `signals_only \nothing` applies to its own requires.
        for (opts in listOf(uContract, bContract)) {
            expectAllProven(vcgFor("callSignalsTwoCaseCatch", opts))
        }
    }

    @Test
    fun testCallSignalsDoesNotAssumeEnsuresOnExceptionalPath() {
        // The callee's `ensures` is a normal-exit postcondition and the caller's own
        // `ensures` is a normal-completion postcondition, so both directions are
        // pinned: the caller's ensures is proven (the only normal path has the
        // callee's `fieldV == 123`), and an assertion checked *on* the exceptional
        // path (inside the catch) stays falsifiable — an unconditionally assumed
        // callee ensures would prove it.
        Assumptions.assumeTrue(Z3.z3Installed(), "z3 not installed")
        for (opts in listOf(uContract, bContract)) {
            val normal = vcgFor("callSignalsEnsuresNotOnThrow", opts)
                .failedConditions(timeoutMillis = SolverTimeouts.perInstanceMillis)
            assertEquals(
                emptyList<String>(),
                normal.map { it.kind },
                "the caller's ensures is a normal-completion postcondition and follows " +
                    "from the callee's ensures on the only normal path: " +
                    normal.map { "${it.kind}: ${it.description}" }
            )
            val failed = vcgFor("callSignalsCatchEnsuresNotAssumed", opts)
                .failedConditions(timeoutMillis = SolverTimeouts.perInstanceMillis)
            assertEquals(
                listOf("assert"),
                failed.map { it.kind },
                "the exceptional call path must not assume the callee's ensures: " +
                    failed.map { "${it.kind}: ${it.description}" }
            )
        }
    }

    @Test
    fun testCallWithoutSignalsKeepsNormalCompletion() {
        // residual default: a callee without signals clauses keeps the old
        // normal-completion encoding and introduces no exceptional call-outcome
        // state at the call site.
        val res = vcgFor("callBumpEverything", uContract)
        expectAllProven(res)
        assertEquals(1, res.conditions.size, "only the postcondition obligation")
        assertFalse(res.query.toString().contains("\$exc"), res.query.toString())
    }

    //endregion

    @Test
    fun testOptionsLookupBranches() {
        val loop = method("loopWithoutInvariant").findAll(WhileStmt::class.java).first()
        val otherLoop = method("sumBounded").findAll(WhileStmt::class.java).first()
        val call = method("useInc").findAll(MethodCallExpr::class.java).first { it.nameAsString == "inc" }
        val otherCall = method("callIncCounter").findAll(MethodCallExpr::class.java).first()
        val opts = VcgOptions(
            mode = VerificationMode.UNBOUNDED,
            loopStrategies = mapOf<Node, LoopStrategy>(loop to LoopStrategy.INVARIANT),
            loopUnrollDepth = mapOf<Node, Int>(loop to 7),
            callStrategies = mapOf(call to CallStrategy.INLINE),
        )
        assertEquals(LoopStrategy.INVARIANT, opts.loopStrategy(loop))
        assertEquals(LoopStrategy.UNROLL, opts.loopStrategy(otherLoop))
        assertEquals(7, opts.unrollDepth(loop))
        assertEquals(VcgOptions().defaultUnrollDepth, opts.unrollDepth(otherLoop))
        assertEquals(CallStrategy.INLINE, opts.callStrategy(call))
        assertEquals(CallStrategy.CONTRACT, opts.callStrategy(otherCall))
    }

    @Test
    fun testOptionsValueSemantics() {
        val a = VcgOptions()
        val b = VcgOptions()
        assertEquals(a, b)
        assertEquals(a.hashCode(), b.hashCode())
        val c = a.copy(mode = VerificationMode.UNBOUNDED)
        assertNotEquals(a, c)
        assertTrue(a.toString().contains("VcgOptions"), a.toString())
    }

    @Test
    fun testVcgContextEnclosingTypeRejectedForOrphanCallable() {
        // a callable that is not enclosed by any type declaration must be rejected
        // when its enclosing type is requested
        val r = parser.parseBodyDeclaration<MethodDeclaration>("public void m(int x) { }")
        assertTrue(r.isSuccessful, r.problems.toString())
        val md = r.result.get() as MethodDeclaration
        val ctx = VcgContext(md, listOf(com.github.javaparser.ast.jml.clauses.JmlContract()))
        val ex = assertThrows(IllegalArgumentException::class.java) { ctx.enclosingType }
        assertTrue(ex.message!!.contains("enclosed"), ex.message)
    }

    //region class invariants (\invariant_for)

    @Test
    fun testInvariantAssumedInPrecondition() {
        // `readCounterInv` has no requires clause; its postcondition is only
        // provable because the class invariants are folded into `\invariant_for(this)`
        // and assumed at method entry
        expectAllProven(vcgForIn("readCounterInv", 2, u))
        expectAllProven(vcgForIn("readCounterInv", 2, b))
    }

    @Test
    fun testInvariantPreservedByMethod() {
        expectAllProven(vcgForIn("setCounter5", 2, u))
        expectAllProven(vcgForIn("setCounter5", 2, b))
    }

    @Test
    fun testInvariantViolationFalsifiable() {
        // writing -1 to `counter` violates the assumed `counter >= 0` invariant, so
        // the exit obligation must fail
        expectSomeFalsifiable(vcgForIn("setCounterNeg", 2, u))
        expectSomeFalsifiable(vcgForIn("setCounterNeg", 2, b))
    }

    @Test
    fun testHelperMethodExemptFromInvariant() {
        // a `helper` method may break the invariants: no `\invariant_for(this)` is
        // assumed on entry nor preserved on exit
        expectAllProven(vcgForIn("helperBreaksInvariant", 2, u))
    }

    @Test
    fun testExplicitInvariantForExpression() {
        // a literal `\invariant_for(this)` in requires/ensures expands to the same
        // folded conjunction (it is parsed as a `\`-prefixed method call)
        expectAllProven(vcgForIn("explicitInvariantFor", 2, u))
        expectAllProven(vcgForIn("explicitInvariantFor", 2, b))
    }

    @Test
    fun testStaticInvariantForExpression() {
        // `\static_invariant_for(InvariantExamples.class)` is a recognized call shape;
        // on the static method only the explicit requires is in play
        expectAllProven(vcgForIn("staticInvariantDoubles", 2, u))
    }

    @Test
    fun testInvariantForInBodyStatementPosition() {
        // a literal `\invariant_for(this)` inside the *body* (an explicit assert,
        // not a contract clause) exercises the `handleCall` statement-position
        // expansion: the receiver is atomized and the folded conjunction asserted
        // here — `counter = 5` keeps every class invariant satisfied
        expectAllProven(vcgForIn("invariantForInBody", 2, u))
        expectAllProven(vcgForIn("invariantForInBody", 2, b))
    }

    @Test
    fun testInheritedInvariantAssumed() {
        // a subclass method: the base class's `invariant this.limit > 0` is part of
        // the statically-visible set gathered from the context
        expectAllProven(vcgForIn("readBaseInv", 3, u))
        expectAllProven(vcgForIn("readBaseInv", 3, b))
    }

    @Test
    fun testConstructorEstablishingInvariantProven() {
        // a constructor that sets `counter` consistently with the class invariant
        // verifies: `invariant this.counter >= 0` is a postcondition for ctors
        expectAllProven(vcgForCtorIn(4, u))
        expectAllProven(vcgForCtorIn(4, b))
    }

    @Test
    fun testConstructorViolatingInvariantFalsifiable() {
        // the constructor stores -1 — it can never establish `counter >= 0`
        expectSomeFalsifiable(vcgForCtorIn(5, u))
        expectSomeFalsifiable(vcgForCtorIn(5, b))
    }

    @Test
    fun testAssignableNothingRejectsDirectFieldWrite() {
        // an empty frame with a direct heap write is a falsifiable obligation
        val res = vcgFor("assignableNothingWritesField", u)
        val vc = res.conditions.single { it.kind == "assignable" }
        assertTrue(vc.description.contains("this.fieldV"), vc.description)
        assertNotNull(vc.range, "assignable VC must carry the write's source range: ${vc.id}")
        expectSomeFalsifiable(res)
        val resB = vcgFor("assignableNothingWritesField", b)
        assertTrue(resB.conditions.any { it.kind == "assignable" })
        expectSomeFalsifiable(resB)
    }

    @Test
    fun testAssignableNothingIgnoresLocalWrites() {
        // local-variable stores are not heap writes: \nothing stays satisfiable
        for (opts in listOf(u, b)) {
            val res = vcgFor("assignableNothingLocalOnly", opts)
            assertTrue(res.conditions.none { it.kind == "assignable" }, "local writes are not heap writes")
            expectAllProven(res)
        }
    }

    @Test
    fun testAssignableFieldFrames() {
        // this.f / bare f / static field entries cover the matching write
        for (name in listOf("assignableThisFieldCovered", "assignableBareFieldCovered", "assignableStaticFieldCovered")) {
            for (opts in listOf(u, b)) {
                val res = vcgFor(name, opts)
                assertTrue(res.conditions.any { it.kind == "assignable" }, "$name: missing assignable VC")
                expectAllProven(res)
            }
        }
        // a write to a field outside the frame is falsifiable
        for (opts in listOf(u, b)) {
            val res = vcgFor("assignableThisFieldUncovered", opts)
            val vc = res.conditions.single { it.kind == "assignable" }
            assertTrue(vc.description.contains("this.sumResult"), vc.description)
            expectSomeFalsifiable(res)
        }
    }

    @Test
    fun testAssignableArrayFrames() {
        for (opts in listOf(u, b)) {
            // a[*] covers every index
            val wildcard = vcgFor("assignableArrayWildcard", opts)
            assertTrue(wildcard.conditions.any { it.kind == "assignable" })
            expectAllProven(wildcard)
            // a[0] covers index 0 ...
            val covered = vcgFor("assignableArrayIndexCovered", opts)
            assertTrue(covered.conditions.any { it.kind == "assignable" })
            expectAllProven(covered)
            // ... but not index 1
            val uncovered = vcgFor("assignableArrayIndexUncovered", opts)
            val vc = uncovered.conditions.single { it.kind == "assignable" }
            assertTrue(vc.description.contains("a[...]"), vc.description)
            expectSomeFalsifiable(uncovered)
        }
    }

    @Test
    fun testNoAssignableClauseAddsNoSelfCheck() {
        // JML's default is \everything, so a method without a frame clause gets no
        // new obligation from the self-check
        for (opts in listOf(u, b)) {
            val res = vcgFor("assignableAbsentNoCheck", opts)
            assertTrue(res.conditions.none { it.kind == "assignable" }, "default \\everything must not add a check")
            expectAllProven(res)
        }
    }

    @Test
    fun testUnsupportedAssignableFrameRejected() {
        // a conditional frame expression has no model: reject loudly instead of
        // silently treating it as \everything
        val ex = assertThrows(UnsupportedFeatureException::class.java) {
            vcgFor("assignableUnsupportedFrame", u)
        }
        assertTrue(ex.message!!.contains("assignable frame expression"), ex.message)
        assertTrue(ex.message!!.contains("conditional expression"), ex.message)
        assertNotNull(ex.range, "diagnostic must carry the source range: ${ex.message}")
    }

    @Test
    fun testStaticMethodNotConstrainedByInvariant() {
        // `staticCount = -1` violates `invariant staticCount >= 0`, but a static
        // method has no enclosing instance: no `\invariant_for(this)` is assumed on
        // entry nor preserved on exit, so the trivial postcondition proves (unlike
        // `setCounterNeg`, which must fail for the same reason on an instance field)
        expectAllProven(vcgForIn("staticBreaksCount", 2, u))
        expectAllProven(vcgForIn("staticBreaksCount", 2, b))
    }

    @Test
    fun testVisibleStateInvariantHeldAtCall() {
        // P4.1: a call is a visible state — the class invariant established by the
        // body before the call discharges the pre-call check (contract strategy)
        expectAllProven(vcgForIn("callWithInvariantHeld", 2, u))
        expectAllProven(vcgForIn("callWithInvariantHeld", 2, b))
    }

    @Test
    fun testVisibleStateInvariantBrokenBeforeCallFalsifiable() {
        // P4.1 guardrail: breaking the invariant mid-method and only restoring it
        // *after* a non-helper call leaves the call's pre-call check falsifiable
        expectSomeFalsifiable(vcgForIn("breakInvariantBeforeCall", 2, u))
        expectSomeFalsifiable(vcgForIn("breakInvariantBeforeCall", 2, b))
    }

    @Test
    fun testPostCallInvariantAssumeLoadBearing() {
        // P4.1: the callee's ensures says nothing about `counter` after the
        // assignable havoc, yet the post-call assume re-establishes the bounds —
        // the explicit assert (and the exit obligation) discharge through it
        expectAllProven(vcgForIn("relyOnInvariantAfterCall", 2, u))
        expectAllProven(vcgForIn("relyOnInvariantAfterCall", 2, b))
        // the inline strategy is unaffected by the same visible state
        expectAllProven(vcgForIn("relyOnInvariantAfterCall", 2, uInline))
    }

    @Test
    fun testHelperCalleeExemptFromVisibleStateCheck() {
        // P4.1: \helper callees are exempt at the call site — the invariant may be
        // broken across the helper call and restored afterwards
        expectAllProven(vcgForIn("helperCallExempt", 2, u))
        expectAllProven(vcgForIn("helperCallExempt", 2, b))
    }

    @Test
    fun testExplicitReceiverInvariantAtCall() {
        // P4.1: the statically-visible invariant of an explicit receiver's class is
        // checked at `r.m(...)`: held (via the constructor-established invariant)
        // the call proves; broken, the second call's pre-call check is falsifiable
        expectAllProven(vcgForIn("receiverInvariantHeld", 0, u))
        expectAllProven(vcgForIn("receiverInvariantHeld", 0, b))
        expectSomeFalsifiable(vcgForIn("receiverInvariantBroken", 0, u))
        expectSomeFalsifiable(vcgForIn("receiverInvariantBroken", 0, b))
    }

    @Test
    fun testInvariantForLabelsPreservedByFold() {
        // the folding transformation labels every conjunct (\lblpos) so the clauses
        // stay addressable; the label node is transparent to translation
        val cls = cu.types[2].asClassOrInterfaceDeclaration()
        val invs = InvariantFold.invariantsOf(cls)
        // own invariants (counter >= 0, counter <= 10, staticCount >= 0)
        // plus the inherited `invariant this.limit > 0` of the base type
        assertEquals(4, invs.size, "expected own + inherited invariant clauses")
        assertTrue(invs.all { it.label.startsWith("inv_") }, "generated labels: ${invs.map { it.label }}")
        val folded = InvariantFold.fold(invs)
        // the fold is a conjunction of \lblpos-labeled clauses
        val labels = mutableListOf<Pair<String, String>>()
        fun dig(e: com.github.javaparser.ast.expr.Expression) {
            when (e) {
                is com.github.javaparser.ast.expr.BinaryExpr -> {
                    dig(e.left); dig(e.right)
                }

                is JmlLabelExpr -> labels.add(e.label.asString() to e.expression.toString())

                else -> {}
            }
        }
        dig(folded)
        assertEquals(4, labels.size, "all invariants must be \\lblpos-labeled: $labels")
        assertTrue(labels.all { (l, _) -> l.startsWith("inv_") })
        assertTrue(labels.map { it.second }.any { it.contains("counter") })
        assertTrue(labels.map { it.second }.any { it.contains("limit") })
    }
    //endregion

    //region KeY firstTouch examples (key.ui/examples/firstTouch)
    //
    // The real KeY teaching examples (05-ReverseArray, 06-BinarySearch, 08-Java5,
    // 10-SITA) as fixtures, mirroring the original sources. Most are proven through
    // their loop invariants (see the `proven`/`unsupportedConstructs` cases); the
    // ReverseArray methods are heavy quantified-`\old` content proofs that exceed
    // the solver budget, so they are exercised as *generation-only* fixtures whose
    // queries are pinned by the golden snapshots.

    @Test
    fun testKeyReverseArrayGenerationOnly() {
        // KeY firstTouch 05-ReverseArray: in-place reversal. Generation is exact —
        // the loop-invariant-init/preserved/variant and the quantified-`\old`
        // postcondition obligations are all emitted — but the content-level `\old`
        // reasoning does not terminate within the solver budget, so no Z3 verdict
        // is asserted here (the goldens pin the generated queries).
        val res = vcgForIn("reverse", 10, u.copy(defaultLoopStrategy = LoopStrategy.INVARIANT))
        assertTrue(res.conditions.any { it.kind == "loop-invariant-init" }, res.conditions.toString())
        assertTrue(res.conditions.any { it.kind == "loop-invariant-preserved" }, res.conditions.toString())
        assertTrue(res.conditions.any { it.kind == "postcondition" }, res.conditions.toString())
        assertTrue(
            res.query.toString().contains("forall"),
            "expected quantified content reasoning in the query"
        )
        // reverse2 allocates a fresh result array and copies in reverse
        val res2 = vcgForIn("reverse2", 10, u)
        assertTrue(res2.conditions.any { it.kind == "loop-invariant-init" }, res2.conditions.toString())
        assertTrue(res2.conditions.any { it.kind == "postcondition" }, res2.conditions.toString())
    }

    @Test
    fun testKeyBinarySearchViaInvariant() {
        // KeY firstTouch 06-BinarySearch, verbatim except for the explicit
        // `a != null` requires. The loop proves through its invariant; the
        // post-loop `return l/r/-1` cascade stays enabled (same regression the
        // classic `binarySearchInv` fixture guards).
        expectAllProven(vcgForIn("search", 11, u.copy(defaultLoopStrategy = LoopStrategy.INVARIANT)))
    }

    @Test
    fun testKeySITA3CommonEntry() {
        // KeY firstTouch 10-SITA: the first-common-entry search with a `break`
        // inside the loop. The invariant (l <= k <= r, all entries before k differ)
        // discharges both ensures — including the `\result == r` no-common-entry
        // branch — through the invariant strategy.
        expectAllProven(vcgForIn("commonEntry", 14, u))
    }

    @Test
    fun testKeySITA3Swap() {
        // the element swap: two array stores with `\old`-based ensures (both modes)
        expectAllProven(vcgForIn("swap", 14, u))
        expectAllProven(vcgForIn("swap", 14, b))
    }

    //endregion

    //region IEEE-754 float/double (separate fixture resource)
    private val fpCu by lazy {
        val r = parser.parse(javaClass.getResourceAsStream("/FpExamples.java")!!)
        assertTrue(r.isSuccessful, r.problems.toString())
        r.result.get()
    }

    private fun fpMethod(name: String): MethodDeclaration =
        fpCu.findAll(MethodDeclaration::class.java).first { it.nameAsString == name }

    private fun fpVcgFor(name: String, options: VcgOptions = VcgOptions()): VcgResult {
        val res = Vcg(VcgContext.of(fpMethod(name)), options).verify()
        assertTrue(res.conditions.isNotEmpty(), "no VCs generated for $name")
        return res
    }

    @ParameterizedTest(name = "[{index}] {0} {1}")
    @MethodSource("fpProven")
    fun testFpModelProven(name: String, options: VcgOptions) = expectAllProven(fpVcgFor(name, options))

    @ParameterizedTest(name = "[{index}] {0} {1}")
    @MethodSource("fpFalsifiable")
    fun testFpModelFalsifiable(name: String, options: VcgOptions) =
        expectSomeFalsifiable(fpVcgFor(name, options))

    @Test
    fun testFpStringConcatenationRejected() {
        // there is no float/double rendering in the abstract-string model
        val ex = assertThrows(UnsupportedFeatureException::class.java) { fpVcgFor("fpStringConcat", u) }
        assertTrue(ex.message!!.contains("String concatenation"), ex.message)
        assertNotNull(ex.range, "diagnostic must carry the source range: ${ex.message}")
    }
    //endregion

    //region assignable frames at contract call sites and in loop contracts
    //
    // The call-site frame must map every callee `assignable` location into the
    // caller's state (parameters by their already-evaluated arguments, `this` by
    // the receiver), and the loop frame must check the body's heap writes against
    // the loop's `assignable`. Unsupported shapes reject loudly instead of being
    // silently dropped.

    private val frameCu by lazy {
        val r = parser.parse(javaClass.getResourceAsStream("/FrameExamples.java")!!)
        assertTrue(r.isSuccessful, r.problems.toString())
        r.result.get()
    }

    private fun frameMethod(name: String): MethodDeclaration =
        frameCu.types
            .flatMap { t -> if (t is ClassOrInterfaceDeclaration) t.methods else emptyList() }
            .first { it.nameAsString == name }

    private fun frameLoop(name: String): WhileStmt =
        frameMethod(name).findAll(WhileStmt::class.java).single()

    private fun vcgFrame(name: String, options: VcgOptions = VcgOptions()): VcgResult {
        val res = Vcg(VcgContext.of(frameMethod(name)), options).verify()
        assertTrue(res.conditions.isNotEmpty(), "no VCs generated for $name")
        return res
    }

    /** Selects [LoopStrategy.LOOP_CONTRACT] for the single loop of [name]. */
    private fun loopContract(name: String, base: VcgOptions): VcgOptions =
        base.copy(loopStrategies = mapOf(frameLoop(name) to LoopStrategy.LOOP_CONTRACT))

    /** Runs Z3 and returns the falsifiable conditions of [kind] (asserts at least one). */
    private fun expectFalsifiableKind(
        result: VcgResult,
        kind: String,
        label: String,
    ): VerificationCondition {
        Assumptions.assumeTrue(Z3.z3Installed(), "z3 not installed")
        val failed = result.failedConditions(timeoutMillis = SolverTimeouts.perInstanceMillis)
        val hits = failed.filter { it.kind == kind }
        assertTrue(
            hits.isNotEmpty(),
            "$label: expected a falsifiable `$kind` condition; " +
                "failed=${failed.map { "${it.kind}: ${it.description}" }}"
        )
        return hits.first()
    }

    @Test
    fun testCallSiteParameterReceiverFieldIsHavoced() {
        // `assignable b.value` with `b` a callee parameter: CONTRACT does not
        // inline the body, so the caller must not keep its stale `b.value == 1`.
        // Before the frame mapping this silently proved (unsound).
        for (options in listOf(u, b)) {
            val vc = expectFalsifiableKind(
                vcgFrame("callParamReceiverField", options), "assert", "parameter receiver $options"
            )
            assertNotNull(vc.range, "the falsifiable assertion lost its source location: ${vc.id}")
        }
    }

    @Test
    fun testCallSiteArrayParameterIsHavoced() {
        // `assignable a[*]` on an array parameter havocs the caller's argument
        // array; the stale `x[0] == 1` assertion must be falsifiable.
        for (options in listOf(u, b)) {
            expectFalsifiableKind(vcgFrame("callArrayParam", options), "assert", "array parameter $options")
        }
    }

    @Test
    fun testCallSiteArrayNothingControlProves() {
        // a `\nothing` callee frame havocs nothing: the same caller assertion proves
        for (options in listOf(u, b)) {
            expectAllProven(vcgFrame("callArrayParamNothing", options))
        }
    }

    @Test
    fun testCallSiteThisFrameIsHavoced() {
        // `assignable this` on `Box.reset()` havocs every field of the receiver,
        // so the caller's pre-call `b.value == 1` cannot be assumed any more.
        for (options in listOf(u, b)) {
            expectFalsifiableKind(vcgFrame("callThisFrame", options), "assert", "this frame $options")
        }
    }

    @Test
    fun testCallSiteThisNothingControlProves() {
        for (options in listOf(u, b)) {
            expectAllProven(vcgFrame("callThisNothingFrame", options))
        }
    }

    @Test
    fun testCallSiteStaticFrameIsHavoced() {
        // `assignable FrameExamples.counter` names the enclosing class's static
        // field; the caller observes a fresh value.
        for (options in listOf(u, b)) {
            expectFalsifiableKind(vcgFrame("callStaticFrame", options), "assert", "static frame $options")
        }
    }

    @Test
    fun testCallSiteStaticNothingControlProves() {
        for (options in listOf(u, b)) {
            expectAllProven(vcgFrame("callStaticNothingFrame", options))
        }
    }

    @Test
    fun testCallSiteAssignableFreeIsHonored() {
        // `assignable_free \nothing` is in the assignable kind set: the callee
        // frame havocs nothing, so the caller assertion proves.
        for (options in listOf(u, b)) {
            expectAllProven(vcgFrame("callFreeNothingFrame", options))
        }
    }

    @Test
    fun testCallSiteOnlyNamedObjectIsHavoced() {
        // `assignable other.value` names `o`, not `b`: the caller's `b.value`
        // must survive the call (no over-havoc of the whole caller frame).
        for (options in listOf(u, b)) {
            expectAllProven(vcgFrame("callOtherOnly", options))
        }
    }

    @Test
    fun testCallSiteUnsupportedFramesRejected() {
        // nested field selectors, array fields of a non-`this` receiver, and
        // object-parameter entries cannot be mapped soundly: reject loudly with a
        // source-anchored diagnostic instead of silently dropping the frame entry.
        for (name in listOf(
            "callUnsupportedNestedFrame",
            "callUnsupportedArrayFieldFrame",
            "callUnsupportedObjectParamFrame",
        )) {
            val ex = assertThrows(UnsupportedFeatureException::class.java) { vcgFrame(name, u) }
            assertTrue(ex.message!!.contains("unsupported"), "$name: ${ex.message}")
            assertNotNull(ex.range, "$name: diagnostic must carry a source range: ${ex.message}")
            assertTrue(ex.range!!.begin.line > 0, "$name: ${ex.message}")
        }
    }

    @Test
    fun testLoopFrameNothingIsFalsifiable() {
        // a heap write in the loop body with `assignable \nothing` violates the
        // loop frame: a falsifiable `loop-assignable` obligation anchored at write
        for (options in listOf(u, b)) {
            val res = vcgFrame("loopFrameNothing", loopContract("loopFrameNothing", options))
            val vc = expectFalsifiableKind(res, "loop-assignable", "loop \\nothing $options")
            assertNotNull(vc.range, "the loop-assignable obligation lost its source location: ${vc.id}")
        }
    }

    @Test
    fun testLoopFrameThisFieldProves() {
        for (options in listOf(u, b)) {
            expectAllProven(vcgFrame("loopFrameThisField", loopContract("loopFrameThisField", options)))
        }
    }

    @Test
    fun testLoopFrameIgnoresLocalWrites() {
        // a loop body that only writes locals has no heap write to cover
        for (options in listOf(u, b)) {
            expectAllProven(vcgFrame("loopFrameLocalOnly", loopContract("loopFrameLocalOnly", options)))
        }
    }

    @Test
    fun testLoopFrameArrayWildcardProves() {
        for (options in listOf(u, b)) {
            expectAllProven(vcgFrame("loopFrameArray", loopContract("loopFrameArray", options)))
        }
    }

    @Test
    fun testLoopFrameArrayNothingIsFalsifiable() {
        for (options in listOf(u, b)) {
            val res = vcgFrame("loopFrameArrayNothing", loopContract("loopFrameArrayNothing", options))
            expectFalsifiableKind(res, "loop-assignable", "loop array \\nothing $options")
        }
    }

    @Test
    fun testLoopUnmodeledClauseKindsRejected() {
        // a loop contract may only carry the modeled clause kinds; `ensures` in a
        // loop contract must reject instead of being silently dropped
        val ex = assertThrows(UnsupportedFeatureException::class.java) {
            vcgFrame("loopRejectsEnsures", u)
        }
        assertTrue(ex.message!!.contains("ensures"), ex.message)
        assertNotNull(ex.range, "diagnostic must carry the source range: ${ex.message}")
        assertTrue(ex.range!!.begin.line > 0, ex.message)
    }

    //endregion

    //region verification challenges (JJBMC/JBMC comparison)
    //
    // Programs collected while comparing the VCG with JJBMC/JBMC/KeY. The fixtures
    // document the issue each tool had and pin the VCG's corresponding behaviour.

    private val challengeCu by lazy {
        val r = parser.parse(javaClass.getResourceAsStream("/ChallengeExamples.java")!!)
        assertTrue(r.isSuccessful, r.problems.toString())
        r.result.get()
    }

    private fun challengeMethod(name: String): MethodDeclaration =
        challengeCu.findAll(MethodDeclaration::class.java).first { it.nameAsString == name }

    private fun challengeVcg(name: String, options: VcgOptions = VcgOptions()): VcgResult {
        val res = Vcg(VcgContext.of(challengeMethod(name)), options).verify()
        assertTrue(res.conditions.isNotEmpty(), "no VCs generated for $name")
        return res
    }

    @Test
    fun testChallengeContainsDuplicateUsesTheLocalSortContract() {
        // The body calls the local bodyless `sort`, whose JML contract is used at the
        // call site (default CONTRACT strategy) instead of requiring a contract for
        // `java.util.Arrays.sort`; the call no longer fails as unrefined.
        val res = challengeVcg("containsDuplicate")
        assertTrue(res.conditions.any { it.kind == "postcondition" }, "no postcondition VC generated")
    }

    @Test
    fun testChallengeContainsDuplicateQuantifiedContractIsModeled() {
        // The multi-variable binder with interdependent bounds (`0 <= i && i < j &&
        // j < nums.length`), which JJBMC cannot express, is translated against the
        // direct nested-loop implementation. Unrolled loops plus a quantified
        // postcondition are a generation-only fixture (like the `\old` reversal in
        // VcgExamples), so no solver verdict is asserted.
        for (options in listOf(u, b)) {
            val res = challengeVcg("containsDuplicateQuantified", options)
            val query = res.query.toString()
            assertTrue(query.contains("(exists ("), "the \\exists binder is not translated: $query")
            assertTrue(query.contains("(forall ("), "the \\forall binder is not translated: $query")
        }
    }

    @Test
    fun testChallengeConvertTemperatureProves() {
        // JBMC forgets the length of a nondeterministically created array; the VCG
        // binds the length and every element of the literal initializer, and models
        // `double` as IEEE-754 (the elements are `fp.add`/`fp.mul` terms, not REAL).
        for (options in listOf(u, b)) {
            val res = challengeVcg("convertTemperature", options)
            assertTrue(res.query.toString().contains("fp.add"), "the FP model was not used")
            expectAllProven(res)
        }
    }

    @Test
    fun testChallengeEchoUnrollsWithinTheBound() {
        // The plain loop has no upper bound on its iteration count; unrolling proves
        // the postcondition only under the bounded semantics (the cut assumes the
        // loop exits after the unrolling depth), which is the bounded-model-checking
        // issue the fixture documents. No loop-invariant VCs are generated here.
        for (options in listOf(u, b)) {
            val res = challengeVcg("echo", options.copy(checkUnwinding = false))
            assertTrue(res.conditions.none { it.kind.startsWith("loop-invariant") }, "unexpected loop contract")
            expectAllProven(res)
            // by default the cut is reported: the unwinding condition is generated
            // (and is falsifiable, since `x` may exceed the depth)
            val checked = challengeVcg("echo", options)
            assertTrue(checked.conditions.any { it.kind == "loop-unwinding" }, "missing unwinding check")
            expectSomeFalsifiable(checked)
        }
    }

    @Test
    fun testChallengeEchoWithInvariantProvesUnbounded() {
        // An annotated loop is abstracted by its invariant (LoopStrategy.INVARIANT),
        // so the postcondition holds for every `x`, not only within the unroll depth.
        for (options in listOf(u, b)) {
            val res = challengeVcg("echoWithInvariant", options)
            assertTrue(
                res.conditions.any { it.kind == "loop-invariant-init" },
                "the loop was not verified by its invariant: ${res.conditions.map { it.kind }}"
            )
            assertTrue(res.conditions.any { it.kind == "loop-invariant-preserved" })
            expectAllProven(res)
        }
    }
    //endregion

    //region direct \sum soundness (P6.1 recurrence guard)
    @Test
    fun testDirectSumLiteralTotals() {
        // The direct sum over known contents must *prove* the correct total and
        // *refute* the wrong one. Pre-fix the unguarded recurrence axiom was
        // inconsistent, so the wrong total was vacuously PROVEN as well.
        for (options in listOf(u, b)) {
            expectAllProven(vcgFor("sumLiteralRightTotal", options))
            expectSomeFalsifiable(vcgFor("sumLiteralWrongTotal", options))
        }
    }

    @Test
    fun testDirectSumLengthBoundTotals() {
        // `a.length`-bounded sums: a parameter whose length/contents are pinned by
        // the requires clause, and a local initializer (an array copy symbol). The
        // correct total must prove and the wrong total must stay falsifiable in
        // both modes; this also covers the BOUNDED folded-length repair.
        for (options in listOf(u, b)) {
            expectAllProven(vcgFor("sumLengthBoundRightTotal", options))
            expectSomeFalsifiable(vcgFor("sumLengthBoundWrongTotal", options))
            expectAllProven(vcgFor("sumInitializerLengthRightTotal", options))
            expectSomeFalsifiable(vcgFor("sumInitializerLengthWrongTotal", options))
        }
    }

    @Test
    fun testSumLoopInvariantBoundedLimitation() {
        // KeyFor's for-each sum over a symbolic prefix verifies in UNBOUNDED mode,
        // but the `define-fun-rec` unfolding does not terminate on the BOUNDED
        // symbolic range (the unrelated decreasing obligation alone keeps the
        // solver busy). This is the same shape as the count limitation: pin the
        // honest verdicts instead of restoring a vacuous proof.
        val result = vcgFor("sum", b.copy(defaultLoopStrategy = LoopStrategy.INVARIANT))
        assertTrue(
            result.query.toString().contains("(=> (and (bvsle lo hi)"),
            "the BOUNDED sum recurrence must be guarded\n${result.query}"
        )
        val status = boundedStatus(result, timeoutMillis = 15_000)
        for (kind in listOf("loop-invariant-preserved", "variant")) {
            val vc = result.conditions.first { it.kind == kind }
            assertNotEquals(
                VcgResult.Status.PROVEN, status.getOrDefault(vc.id, VcgResult.Status.UNKNOWN),
                "BOUNDED $kind is a known solver limitation and must not be reported proven " +
                    "(${vc.description})\n${result.query}"
            )
        }
    }
    //endregion

    //region count-style \sum (P6.2): `A[j] == v ? 1 : 0`
    private val countCu by lazy {
        val r = parser.parse(javaClass.getResourceAsStream("/MajorityVoting.java")!!)
        assertTrue(r.isSuccessful, r.problems.toString())
        r.result.get()
    }

    private fun countMethod(name: String): MethodDeclaration =
        countCu.findAll(MethodDeclaration::class.java).first { it.nameAsString == name }

    private fun vcgForCount(name: String, options: VcgOptions): VcgResult {
        val res = Vcg(VcgContext.of(countMethod(name)), options).verify()
        assertTrue(res.conditions.isNotEmpty(), "no VCs generated for $name")
        return res
    }

    /** The per-condition status map of a bounded solver run (whole-query deadline). */
    private fun boundedStatus(
        result: VcgResult,
        timeoutMillis: Long = SolverTimeouts.perInstanceMillis,
    ): Map<String, VcgResult.Status> {
        Assumptions.assumeTrue(Z3.z3Installed(), "z3 not installed")
        return result.checkProgressive(onCondition = { _, _, _ -> }, timeoutMillis = timeoutMillis)
    }

    @Test
    fun testCountSumProvesInBothModes() {
        // `\sum int i; 0 <= i && i < 3; a[i] == 1 ? 1 : 0` over a literal array is
        // the count idiom; the literal upper bound keeps the proof independent of
        // the (BOUNDED) array-length model. Symmetric operand order and the zero
        // count must prove too.
        for (options in listOf(u, b)) {
            expectAllProven(vcgForCount("countLiteral", options))
            expectAllProven(vcgForCount("countLiteralSymmetric", options))
            expectAllProven(vcgForCount("countLiteralAbsent", options))
        }
    }

    @Test
    fun testCountSumWrongCountIsFalsifiable() {
        // Soundness probe for the count axiom: a count that is off by one must be
        // falsifiable, i.e. the recurrence axiom is not inconsistent (an unguarded
        // step axiom would make the whole query unsat and prove this too).
        for (options in listOf(u, b)) {
            expectSomeFalsifiable(vcgForCount("countWrongCountFalsifiable", options))
        }
    }

    @Test
    fun testCountSumSimpleExamplesProveInBothModes() {
        // Simple, literal-bounded count cases: all/empty/single-element ranges, a
        // non-zero lower bound, a parameter value pinned by the requires clause, the
        // count in a postcondition, a boolean element array (count result is an
        // integer) and an FP element array (bitwise `=` over exactly representable
        // values). Literal bounds keep every case independent of the BOUNDED
        // array-length model.
        val names = listOf(
            "countAllMatch",
            "countEmptyRange",
            "countSingleElementHit",
            "countSingleElementMiss",
            "countNonZeroLowerBound",
            "countParameterValue",
            "countBooleans",
            "countDoubles",
        )
        for (options in listOf(u, b)) {
            for (name in names) {
                expectAllProven(vcgForCount(name, options))
            }
        }
    }

    @Test
    fun testCountSumContractExample() {
        // The count in a postcondition over an array parameter whose length and
        // contents are pinned by the requires clause: the repaired length term is the
        // real `bv$length`, so this proves in both modes now (the undeclared folded
        // `$len_a` constant used to make BOUNDED unprovable).
        for (options in listOf(u, b)) {
            expectAllProven(vcgForCount("countInEnsures", options))
        }
    }

    @Test
    fun testCountSumOverArrayLengthProvesUnbounded() {
        expectAllProven(vcgForCount("countLiteralLength", u))
    }

    @Test
    fun testCountSumOverArrayLengthBoundedProves() {
        // The length fold was repaired by dropping the undeclared `$len_<symbol>`
        // constant: the query now uses the real `bv$length` function, so a count
        // over `a.length` is provable in BOUNDED mode as well (the initializer
        // ties the copy's length to 3).
        expectAllProven(vcgForCount("countLiteralLength", b))
    }

    @Test
    fun testCountSumLoopInvariantProvesUnbounded() {
        // The real count induction: the prefix-count invariant is established and
        // preserved through the recurrence axiom, and the postcondition follows at
        // loop exit.
        expectAllProven(vcgForCount("countOnes", u.copy(defaultLoopStrategy = LoopStrategy.INVARIANT)))
    }

    @Test
    fun testCountSumLoopInvariantBoundedLimitation() {
        // With the length fold gone, the invariant's `0 <= i && i <= a.length` and
        // the count bounds share the same real length, so the init condition now
        // proves (it used to be rejected with `unknown constant $len_a`). The
        // quantified count induction itself is still not discharged by Z3 in
        // BOUNDED mode; pin the honest verdicts instead of restoring vacuity.
        val result = vcgForCount("countOnes", b.copy(defaultLoopStrategy = LoopStrategy.INVARIANT))
        val status = boundedStatus(result)
        val init = result.conditions.first { it.kind == "loop-invariant-init" }
        assertEquals(
            VcgResult.Status.PROVEN, status[init.id],
            "BOUNDED count invariant init must prove now that the length is real (${init.description})\n${result.query}"
        )
        for (kind in listOf("loop-invariant-preserved", "variant", "postcondition")) {
            val vc = result.conditions.first { it.kind == kind }
            assertNotEquals(
                VcgResult.Status.PROVEN, status[vc.id],
                "BOUNDED $kind is a known solver limitation and must not be reported proven " +
                    "(${vc.description})\n${result.query}"
            )
        }
    }

    @Test
    fun testMajorityVotingCountSumsAreModeledButNotDischarged() {
        // The KeY MajorityVoting challenge is *accepted*: both counting sums (the
        // first loop invariant's `\sum ... < i` and the postcondition's
        // `\forall a; \sum ... == a` over an outer binder) are translated to
        // `jmlCount` VCs. The challenge is *not* verified by the current engine:
        //  - the first invariant's init is falsifiable because `new int[C+1]` does
        //    not assert the JLS default `0` elements,
        //  - `assignable res[*]` havocs the array value, so the loop-body reads and
        //    the post-loop reads of `res` are not provable,
        //  - the count invariant-preservation query needs the quantified count
        //    induction, which Z3 does not complete in the bounded run.
        // The fixture is kept unchanged; the exact per-condition verdicts are pinned.
        for ((modeName, options) in listOf("UNBOUNDED" to u, "BOUNDED" to b)) {
            val result = vcgForCount(
                "majorityVoting",
                options.copy(defaultLoopStrategy = LoopStrategy.INVARIANT)
            )
            assertTrue(
                result.query.toString().contains("(define-fun-rec jmlCount"),
                "$modeName: the count model must be declared\n${result.query}"
            )
            // both loops carry an invariant and the postcondition carries the two sums
            assertEquals(
                2, result.conditions.count { it.kind == "loop-invariant-init" },
                "$modeName: both loop invariants must be generated"
            )
            assertEquals(
                2, result.conditions.count { it.kind == "loop-invariant-preserved" },
                "$modeName: both loop invariants must be preservation obligations"
            )
            assertTrue(
                result.conditions.any { it.kind == "postcondition" },
                "$modeName: the count postcondition must be generated"
            )
            val status = boundedStatus(result, timeoutMillis = 30_000)
            // deterministic, fast verdict: the first invariant is not valid at
            // entry because the freshly allocated `res` elements are unconstrained
            val firstInit = result.conditions.first { it.kind == "loop-invariant-init" }
            assertEquals(
                VcgResult.Status.FAILED, status[firstInit.id],
                "$modeName: first count invariant init expected falsifiable " +
                    "(`new int[n]` default zero is not modeled)\n${result.query}"
            )
            // the count-invariant preservation may be discharged now that the
            // per-array length assumption no longer carries a global quantifier;
            // it must at least remain a generated obligation (never dropped)
            val firstPreserved = result.conditions.first { it.kind == "loop-invariant-preserved" }
            assertTrue(
                firstPreserved.obligation.toString().contains("jmlCount") ||
                    status[firstPreserved.id] != VcgResult.Status.PROVEN,
                "$modeName: count invariant obligation unexpectedly lost its content"
            )
        }
    }
    //endregion
}
