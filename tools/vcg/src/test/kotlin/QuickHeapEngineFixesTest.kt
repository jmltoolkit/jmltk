/* This file is part of jmltoolkit project - https://github.com/jmltoolkit
 * jmltk is licensed under the Lesser GNU General Public License Version 2 and Apache License
 * SPDX-License-Identifier: LGPL-3.0-or-later Apache-2.0
 */
package io.github.jmltoolkit.vcg

import com.github.javaparser.JavaParser
import com.github.javaparser.ParserConfiguration
import com.github.javaparser.ast.CompilationUnit
import com.github.javaparser.ast.body.MethodDeclaration
import com.github.javaparser.symbolsolver.JavaSymbolSolver
import com.github.javaparser.symbolsolver.resolution.typesolvers.CombinedTypeSolver
import com.github.javaparser.symbolsolver.resolution.typesolvers.JavaParserTypeSolver
import com.github.javaparser.symbolsolver.resolution.typesolvers.ReflectionTypeSolver
import io.github.jmltoolkit.smt.Z3
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Assumptions
import org.junit.jupiter.api.Timeout
import org.junit.jupiter.api.Timeout.ThreadMode
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.ValueSource
import java.nio.file.Files

/**
 * Regression tests for the engine defects found while verifying the `ClassicQuickHeap`
 * case study (see `ClassicQuickHeapVcgTest`). Each fixture is a pair: `<name>Right`
 * holds in Java and must be proven, `<name>Wrong` does not hold and must not be.
 * Before the fixes, the `Wrong` half of `calleeOld`, `loopCallHavoc` and
 * `shortCircuitCall` was proven (unsound), and the `Right` half of every other pair
 * failed (spurious failures).
 */
@Timeout(value = 300, threadMode = ThreadMode.SEPARATE_THREAD)
class QuickHeapEngineFixesTest {
    private val source = """
        class Probe {
            int x;

            //@ ensures x == \old(x) + 1;
            //@ assignable x;
            void inc() { x = x + 1; }

            //@ ensures x == \old(x) + 1 && \result == x;
            //@ assignable x;
            int incR() { x = x + 1; return x; }

            /*@ requires a != null;
              @ ensures (\forall int q; 0 <= q && q < a.length; a[q] == \old(a[q]));
              @ assignable a[*];
              @*/
            static void keep(int[] a) { }

            // a callee's \old is the state at the call, not the caller's entry state
            //@ ensures x == \old(x) + 2;
            void calleeOldRight() { inc(); inc(); }

            //@ ensures x == \old(x) + 1;
            void calleeOldWrong() { inc(); inc(); }

            // \old(a[q]) under a quantifier keeps the binder q
            //@ requires a != null && a.length == 2 && a[0] == 1 && a[1] == 2;
            //@ ensures \result == 1;
            static int oldBinderRight(int[] a) { keep(a); return a[0]; }

            //@ requires a != null && a.length == 2 && a[0] == 1 && a[1] == 2;
            //@ ensures \result == a[1];
            static int oldBinderWrong(int[] a) { keep(a); return a[0]; }

            // a loop that changes x only through a call havocs x
            //@ ensures x == \old(x) + 3;
            void loopCallHavocRight() {
                int i = 0;
                //@ loop_invariant 0 <= i && i <= 3 && x == \old(x) + i;
                //@ decreases 3 - i;
                while (i < 3) { inc(); i++; }
            }

            //@ ensures x == \old(x);
            void loopCallHavocWrong() {
                int i = 0;
                //@ loop_invariant 0 <= i && i <= 3;
                //@ decreases 3 - i;
                while (i < 3) { inc(); i++; }
            }

            // a field havocked by a call in one branch keeps its value on the other
            //@ ensures !b ==> x == \old(x);
            void branchCallRight(boolean b) { if (b) inc(); }

            //@ ensures !b ==> x == \old(x) + 1;
            void branchCallWrong(boolean b) { if (b) inc(); }

            // `assignable a[*]` changes elements, not the array's identity or length
            //@ requires a != null && a.length == 3;
            //@ ensures \result == 3;
            static int elementHavocRight(int[] a) { keep(a); return a.length; }

            //@ requires a != null && a.length == 3;
            //@ ensures \result == 4;
            static int elementHavocWrong(int[] a) { keep(a); return a.length; }

            // the right operand of && is evaluated only when the left one is true
            //@ ensures !b ==> x == \old(x);
            void shortCircuitCallRight(boolean b) { boolean t = b && incR() > 0; }

            //@ ensures !b ==> x == \old(x) + 1;
            void shortCircuitCallWrong(boolean b) { boolean t = b && incR() > 0; }

            //@ requires a != null;
            //@ ensures \result <==> (a.length > 0 && a[0] == 0);
            static boolean shortCircuitIndexRight(int[] a) { return a.length > 0 && a[0] == 0; }

            //@ requires a != null;
            //@ ensures \result <==> a.length > 0;
            static boolean shortCircuitIndexWrong(int[] a) { return a.length > 0 && a[0] == 0; }

            // the loop condition's runtime checks may use the invariant
            //@ requires a != null && a.length > 0 && a[a.length - 1] == 0;
            //@ ensures 0 <= \result && \result < a.length && a[\result] == 0;
            static int conditionUnderInvariantRight(int[] a) {
                int i = 0;
                //@ loop_invariant 0 <= i && i <= a.length - 1;
                //@ decreases a.length - i;
                while (a[i] != 0) { i++; }
                return i;
            }

            //@ requires a != null && a.length > 0 && a[a.length - 1] == 0;
            //@ ensures \result == 0;
            static int conditionUnderInvariantWrong(int[] a) {
                int i = 0;
                //@ loop_invariant 0 <= i && i <= a.length - 1;
                //@ decreases a.length - i;
                while (a[i] != 0) { i++; }
                return i;
            }

            // an exception thrown before an abstracted loop survives the loop
            /*@ public exceptional_behavior
              @   requires b;
              @   signals_only IllegalArgumentException;
              @ also public normal_behavior
              @   requires !b;
              @   ensures \result == 2;
              @*/
            int throwBeforeLoopRight(boolean b) {
                if (b) throw new IllegalArgumentException();
                int i = 0;
                //@ loop_invariant 0 <= i && i <= 2;
                //@ decreases 2 - i;
                while (i < 2) { inc(); i++; }
                return 2;
            }

            /*@ public exceptional_behavior
              @   requires b;
              @   signals_only ArithmeticException;
              @ also public normal_behavior
              @   requires !b;
              @   ensures \result == 2;
              @*/
            int throwBeforeLoopWrong(boolean b) {
                if (b) throw new IllegalArgumentException();
                int i = 0;
                //@ loop_invariant 0 <= i && i <= 2;
                //@ decreases 2 - i;
                while (i < 2) { inc(); i++; }
                return 2;
            }

            // two allocations are distinct objects
            //@ ensures \result;
            static boolean freshDistinctRight() { int[] p = new int[1]; int[] q = new int[1]; return p != q; }

            //@ ensures !\result;
            static boolean freshDistinctWrong() { int[] p = new int[1]; int[] q = new int[1]; return p != q; }

            // a frame never restricts writes to a fresh array
            //@ ensures \result == 5;
            //@ assignable \nothing;
            static int freshWriteRight() { int[] p = new int[2]; p[0] = 5; return p[0]; }

            //@ requires a != null && a.length > 0;
            //@ assignable \nothing;
            static void freshWriteWrong(int[] a) { a[0] = 1; }

            // shifts by a constant distance
            //@ requires x >= 0;
            //@ ensures \result == x / 4;
            static int shiftRight(int x) {
                int m = -1;
                int n = -7;
                long v = 5;
                int u = m >>> 28;
                int w = n >> 1;
                long y = v << 3;
                long z = -1L >>> 60;
                //@ assert u == 15 && w == -4 && y == 40 && z == 15;
                return x >> 2;
            }

            //@ ensures \result == -1;
            static int shiftWrong() { int m = -1; return m >>> 28; }
        }
    """.trimIndent()

    private val cu: CompilationUnit by lazy {
        val dir = Files.createTempDirectory("vcg-quickheap-fixes")
        val file = dir.resolve("Probe.java")
        Files.writeString(file, source)
        val parser = JavaParser(
            ParserConfiguration()
                .setProcessJml(true)
                .setLanguageLevel(ParserConfiguration.LanguageLevel.JAVA_21)
                .setSymbolResolver(
                    JavaSymbolSolver(CombinedTypeSolver(JavaParserTypeSolver(dir), ReflectionTypeSolver()))
                )
        )
        val result = parser.parse(file)
        assertTrue(result.isSuccessful, result.problems.toString())
        result.result.orElseThrow()
    }

    private fun statuses(name: String, mode: VerificationMode): Map<String, VcgResult.Status> {
        val method = cu.findAll(MethodDeclaration::class.java).single { it.nameAsString == name }
        val options = VcgOptions(mode = mode, defaultLoopStrategy = LoopStrategy.INVARIANT)
        val result = Vcg(VcgContext.of(method), options).verify()
        assertTrue(result.conditions.isNotEmpty(), "no VCs for $name")
        // a Wrong method only needs one condition that is not proven, and a timeout
        // never proves: a short budget keeps its unsettled queries cheap
        val timeoutMillis = if (name.endsWith("Wrong")) 5_000L else SolverTimeouts.perInstanceMillis
        return result.checkProgressive(onCondition = { _, _, _ -> }, timeoutMillis = timeoutMillis)
    }

    @ParameterizedTest
    @ValueSource(
        strings = [
            "calleeOld", "oldBinder", "loopCallHavoc", "branchCall", "elementHavoc", "shortCircuitCall",
            "shortCircuitIndex", "conditionUnderInvariant", "throwBeforeLoop", "freshDistinct", "freshWrite",
            "shift",
        ]
    )
    fun rightIsProvenAndWrongIsNot(fixture: String) {
        Assumptions.assumeTrue(Z3.z3Installed(), "z3 not installed")
        for (mode in listOf(VerificationMode.UNBOUNDED, VerificationMode.BOUNDED)) {
            val right = statuses("${fixture}Right", mode)
            assertTrue(right.values.all { it == VcgResult.Status.PROVEN }, "${fixture}Right ($mode): $right")
            val wrong = statuses("${fixture}Wrong", mode)
            assertTrue(wrong.values.any { it != VcgResult.Status.PROVEN }, "${fixture}Wrong ($mode) must not verify: $wrong")
        }
    }
}
