/* This file is part of jmltoolkit project - https://github.com/jmltoolkit
 * jmltk is licensed under the Lesser GNU General Public License Version 2 and Apache License
 * SPDX-License-Identifier: LGPL-3.0-or-later Apache-2.0
 */
package io.github.jmltoolkit.vcg

import com.github.javaparser.ast.Node
import com.github.javaparser.ast.body.CallableDeclaration
import com.github.javaparser.ast.expr.MethodCallExpr
import com.github.javaparser.ast.jml.clauses.JmlContract
import io.github.jmltoolkit.utils.JMLUtils

/**
 * Verification mode.
 *
 *  * [UNBOUNDED]: Java `int`/`long` are encoded as mathematical integers (`Int` sort),
 *    no overflow. Requires loop invariants/contracts for loops (or unrolling).
 *  * [BOUNDED]: Java primitive types are encoded as bit vectors with Java overflow
 *    semantics (like JBMC). Loops must be unrolled or bounded.
 */
enum class VerificationMode { UNBOUNDED, BOUNDED }

/** How a specific loop is handled. */
enum class LoopStrategy {
    /** Unroll the loop body a fixed number of iterations. */
    UNROLL,

    /** Abstract the loop by its (three-part) loop invariant. */
    INVARIANT,

    /**
     * Abstract the loop by a loop contract, i.e. invariant, decreases, assignable,
     * breaks/continues (abrupt termination inside the loop).
     */
    LOOP_CONTRACT,
}

/** How a method call is handled. */
enum class CallStrategy {
    /** Inline the callee's body (if resolvable and available). */
    INLINE,

    /**
     * Replace the call by its JML contract: assert the precondition, havoc the
     * assignable locations, assume the postcondition.
     */
    CONTRACT,
}

/**
 * Options of the verification condition generator.
 *
 * @param mode bounded or unbounded data types
 * @param defaultLoopStrategy used for loops without an individual entry in [loopStrategies]
 * @param loopStrategies individual strategy per loop AST node
 * @param loopUnrollDepth individual unrolling depth per loop AST node
 * @param defaultUnrollDepth global default unrolling constant
 * @param defaultCallStrategy used for calls without individual entry in [callStrategies]
 * @param callStrategies individual strategy per call site
 * @param maxInlineDepth recursion bound for [CallStrategy.INLINE]
 * @param checkOverflow emit VCs asserting no signed arithmetic overflow (bounded mode).
 *   Off by default: bit-vectors already wrap exactly like Java, so this is a
 *   bug-witness obligation, not a semantic divergence
 * @param checkDivision emit VCs asserting no division/modulo by zero
 * @param checkIndex emit VCs asserting array indices are within bounds
 * @param checkNull emit VCs asserting no null-pointer dereference (receiver of an
 *   instance method call / field read)
 * @param checkCast emit VCs asserting reference casts are type-correct
 * @param checkNegativeArraySize emit VCs asserting no array is created with a negative
 *   size (length is assumed non-negative per array location, not by a global axiom,
 *   so the negative-size obligation stays falsifiable)
 * @param checkStringIndex emit VCs asserting indices into `String`/`StringBuilder` are in
 *   bounds, and model the pure `String` operations (and `length()` on
 *   `String`/`StringBuilder`/`StringBuffer`) as abstract-string model reads
 * @param allowUnrefinedCalls instead of rejecting a call whose callee has no JML
 *   contract and no body (unresolvable, or a bodyless native/abstract method without
 *   a contract), havoc the caller-visible frame (`this.*`, arrays, field maps) and
 *   return an unconstrained result — a sound over-approximation instead of the
 *   default loud diagnostic
 * @param checkUnwinding emit a `loop-unwinding` VC per unrolled loop asserting that the
 *   loop has exited after its unrolling depth. Without it, executions that iterate
 *   longer are silently dropped and later checks hold vacuously on them (bounded
 *   model checking with an unwinding *assumption*)
 *
 * The six runtime-exception checks ([checkNull], [checkDivision], [checkIndex],
 * [checkCast], [checkNegativeArraySize], [checkStringIndex]) are ON by default
 * (P3.3): the encoded model does not throw these exceptions, so without the check a
 * PROVEN method may still crash in Java — the checks restore Java-faithful
 * obligations. Use `--checks=none` / explicit flags to opt out per check.
 * [checkOverflow] stays opt-in because BOUNDED bit-vectors already implement Java
 * wrap-around; it only *flags* unintended wraparounds (and is vacuous in UNBOUNDED).
 */
data class VcgOptions(
    val mode: VerificationMode = VerificationMode.BOUNDED,
    val defaultLoopStrategy: LoopStrategy = LoopStrategy.UNROLL,
    val loopStrategies: Map<Node, LoopStrategy> = emptyMap(),
    val loopUnrollDepth: Map<Node, Int> = emptyMap(),
    val defaultUnrollDepth: Int = 10,
    val defaultCallStrategy: CallStrategy = CallStrategy.CONTRACT,
    val callStrategies: Map<MethodCallExpr, CallStrategy> = emptyMap(),
    val maxInlineDepth: Int = 3,
    val checkOverflow: Boolean = false,
    val checkDivision: Boolean = true,
    val checkIndex: Boolean = true,
    val checkNull: Boolean = true,
    val checkCast: Boolean = true,
    val checkNegativeArraySize: Boolean = true,
    val checkStringIndex: Boolean = true,
    val allowUnrefinedCalls: Boolean = false,
    val checkUnwinding: Boolean = true,
) {
    fun loopStrategy(loop: Node): LoopStrategy = loopStrategies[loop] ?: defaultLoopStrategy

    fun unrollDepth(loop: Node): Int = loopUnrollDepth[loop] ?: defaultUnrollDepth

    fun callStrategy(call: MethodCallExpr): CallStrategy = callStrategies[call] ?: defaultCallStrategy
}

/**
 * Context of a verification task: the callable (method or constructor) to verify,
 * its JML spec cases and the surrounding class members.
 */
data class VcgContext(
    val callable: CallableDeclaration<*>,
    val contracts: List<com.github.javaparser.ast.jml.clauses.JmlContract>,
) {
    val enclosingType: com.github.javaparser.ast.body.TypeDeclaration<*> by lazy {
        callable.findAncestor(com.github.javaparser.ast.body.TypeDeclaration::class.java)
            .orElseThrow { IllegalArgumentException("callable is not enclosed by a type") }
    }

    companion object {
        /**
         * Builds the verification context for a callable (method or constructor).
         * Multiple JML spec cases (`/*@ requires ..; ensures ..; @*/ also ...`) are
         * kept as *separate* cases: JML gives them disjunctive semantics, so they are
         * never merged into a single conjunctive contract here.
         */
        fun of(callable: CallableDeclaration<*>): VcgContext {
            JMLUtils.unroll(callable.contracts)
            return VcgContext(callable, callable.contracts.toList())
        }
    }
}
