/* This file is part of jmltoolkit project - https://github.com/jmltoolkit
 * jmltk is licensed under the Lesser GNU General Public License Version 2 and Apache License
 * SPDX-License-Identifier: LGPL-3.0-or-later Apache-2.0
 */
package io.github.jmltoolkit.vcg

import com.github.javaparser.JavaParser
import com.github.javaparser.ParserConfiguration
import com.github.javaparser.ast.CompilationUnit
import com.github.javaparser.ast.body.CallableDeclaration
import com.github.javaparser.ast.body.ConstructorDeclaration
import com.github.javaparser.ast.body.MethodDeclaration
import com.github.javaparser.symbolsolver.JavaSymbolSolver
import com.github.javaparser.symbolsolver.resolution.typesolvers.CombinedTypeSolver
import com.github.javaparser.symbolsolver.resolution.typesolvers.JavaParserTypeSolver
import com.github.javaparser.symbolsolver.resolution.typesolvers.ReflectionTypeSolver
import io.github.jmltoolkit.smt.Z3
import io.github.jmltoolkit.vcg.ir.NfIf
import io.github.jmltoolkit.vcg.ir.NfLoop
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotEquals
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Assumptions
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.Timeout
import java.nio.file.Files
import java.nio.file.Path

/**
 * Regression tests for the `doc/design/tools-review/vcg-impl.md` plan. Every
 * falsifiable fixture asserts a real `FAILED` verdict (never merely `!= PROVEN`),
 * and solver-backed helpers fail on leaked `(error …)` responses.
 */
@Timeout(240)
class PlanReviewVcgTest {
    private val u = VcgOptions(mode = VerificationMode.UNBOUNDED)
    private val b = VcgOptions(mode = VerificationMode.BOUNDED)

    private fun parseSource(source: String, fileName: String = "PlanFixtures.java"): CompilationUnit {
        val dir = Files.createTempDirectory("vcg-plan")
        val file = dir.resolve(fileName)
        Files.writeString(file, source)
        val parser = JavaParser(
            ParserConfiguration()
                .setProcessJml(true)
                .setLanguageLevel(ParserConfiguration.LanguageLevel.JAVA_21)
                .setSymbolResolver(
                    JavaSymbolSolver(
                        CombinedTypeSolver(JavaParserTypeSolver(dir), ReflectionTypeSolver())
                    )
                )
        )
        val result = parser.parse(file)
        assertTrue(result.isSuccessful, "$fileName: ${result.problems}")
        return result.result.orElseThrow()
    }

    private fun callable(cu: CompilationUnit, name: String): CallableDeclaration<*> {
        val methods = cu.findAll(MethodDeclaration::class.java).filter { it.nameAsString == name }
        val ctors = cu.findAll(ConstructorDeclaration::class.java).filter { it.nameAsString == name }
        val found = methods + ctors
        assertEquals(1, found.size, "expected exactly one callable $name")
        return found.single()
    }

    private fun verify(cu: CompilationUnit, name: String, options: VcgOptions = u): VcgResult {
        val res = Vcg(VcgContext.of(callable(cu, name)), options).verify()
        assertTrue(res.conditions.isNotEmpty(), "no VCs generated for $name")
        return res
    }

    private fun statuses(result: VcgResult, options: VcgOptions = u): Map<String, VcgResult.Status> {
        Assumptions.assumeTrue(Z3.z3Installed(), "z3 not installed")
        val timeout = SolverTimeouts.perInstanceMillis
        val map = SolverTimeouts.checkedStatuses(result, timeout)
        val label = result.conditions.firstOrNull()?.id ?: "?"
        assertTrue(
            map.size == result.conditions.size,
            "missing verdicts for $label: $map"
        )
        return map
    }

    private fun assertAllProven(result: VcgResult, label: String, options: VcgOptions = u) {
        val st = statuses(result, options)
        assertEquals(
            emptySet<VcgResult.Status>(),
            st.values.filter { it != VcgResult.Status.PROVEN }.toSet(),
            "$label must be PROVEN: ${describeVerdicts(result, st)}"
        )
    }

    private fun assertHasFailed(result: VcgResult, label: String, options: VcgOptions = u) {
        val st = statuses(result, options)
        assertTrue(
            st.values.any { it == VcgResult.Status.FAILED },
            "$label must contain a FAILED condition: ${describeVerdicts(result, st)}"
        )
    }

    private fun describeVerdicts(result: VcgResult, st: Map<String, VcgResult.Status>): String =
        result.conditions.joinToString(", ") { "${it.kind}:${it.description}=${st[it.id]}" }

    //region Task 1: empty-requires spec cases and default frames

    private val task1Source = """
        class SpecAndFrame {
            int f;
            int g;

            //@ requires x > 100;
            //@ ensures true;
            //@ also
            //@ ensures true;
            void emptyRequiresRight(int x) { }

            //@ requires x > 100;
            //@ ensures true;
            //@ also
            //@ ensures x > 100;
            void emptyRequiresWrong(int x) { }

            //@ requires x == 1;
            //@ assignable this.f;
            //@ ensures true;
            //@ also
            //@ requires x == 2;
            //@ assignable this.f;
            //@ ensures true;
            void explicitFrames(int x) { this.f = 1; }

            //@ requires x == 1;
            //@ ensures g == \old(g);
            void callExplicitFramesRight(int x) { explicitFrames(x); }

            //@ requires x == 1;
            //@ assignable this.f;
            //@ ensures true;
            //@ also
            //@ requires x == 2;
            //@ ensures true;
            void mixedFrames(int x) { this.f = 1; }

            //@ requires x == 1;
            //@ ensures g == \old(g);
            void callMixedFramesWrong(int x) { mixedFrames(x); }
        }
    """.trimIndent()

    private val task1Cu: CompilationUnit by lazy { parseSource(task1Source, "SpecAndFrame.java") }

    @Test
    fun `task1 empty requires case does not assume other cases requires`() {
        assertAllProven(verify(task1Cu, "emptyRequiresRight"), "emptyRequiresRight")
        assertHasFailed(verify(task1Cu, "emptyRequiresWrong"), "emptyRequiresWrong")
    }

    @Test
    fun `task1 frame default of one spec case widens call site havoc`() {
        assertAllProven(verify(task1Cu, "callExplicitFramesRight"), "callExplicitFramesRight")
        assertHasFailed(verify(task1Cu, "callMixedFramesWrong"), "callMixedFramesWrong")
    }

    //endregion

    //endregion

    //region Task 2: loop exit paths, guards and modified locations

    private val task2Source = """
        class LoopExits {
            static int k;

            //@ assignable k;
            //@ ensures k == \old(k) + 1 && \result == k;
            static int step() { k = k + 1; return k; }

            //@ requires n > 0;
            //@ ensures \result == 0 || \result == 5;
            int invReturnRight(int n) {
                int i = 0;
                //@ maintaining 0 <= i && i <= n;
                //@ decreasing n - i;
                while (i < n) {
                    return 5;
                }
                return 0;
            }

            //@ requires n > 0;
            //@ ensures \result == 0;
            int invReturnWrong(int n) {
                int i = 0;
                //@ maintaining 0 <= i && i <= n;
                //@ decreasing n - i;
                while (i < n) {
                    return 5;
                }
                return 0;
            }

            //@ requires n >= 1;
            //@ ensures \result == 0 || \result == 1;
            int contractBreakRight(int n) {
                int i = 0;
                int r = 0;
                //@ maintaining 0 <= i && i <= n && r == 0;
                //@ decreasing n - i;
                //@ breaks () r == 1;
                while (i < n) {
                    if (i == n - 1) {
                        r = 1;
                        break;
                    }
                    i = i + 1;
                }
                return r;
            }

            //@ requires n >= 1;
            //@ ensures \result == 0;
            int contractBreakWrong(int n) {
                int i = 0;
                int r = 0;
                //@ maintaining 0 <= i && i <= n && r == 0;
                //@ decreasing n - i;
                //@ breaks () r == 1;
                while (i < n) {
                    if (i == n - 1) {
                        r = 1;
                        break;
                    }
                    i = i + 1;
                }
                return r;
            }

            //@ ensures \result == 1;
            int deadLoopRight(boolean b) {
                return 1;
                while (b) {
                    b = false;
                }
            }

            //@ ensures \result == 2;
            int deadLoopWrong(boolean b) {
                return 1;
                while (b) {
                    b = false;
                }
            }

            //@ requires k == 0;
            //@ assignable k;
            //@ ensures k == 1;
            void throwLoopCondRight() {
                try {
                    while (step() < 10) {
                        throw new RuntimeException();
                    }
                } catch (RuntimeException e) {
                }
            }

            //@ requires k == 0;
            //@ assignable k;
            //@ ensures k == 2;
            void throwLoopCondWrong() {
                try {
                    while (step() < 10) {
                        throw new RuntimeException();
                    }
                } catch (RuntimeException e) {
                }
            }

            //@ ensures \result == 0;
            int unreachableLoopRight(boolean b) {
                return 0;
                int i = 0;
                //@ maintaining false;
                //@ decreasing 0;
                while (b) {
                    i = i + 1;
                }
            }

            //@ requires k == 0;
            //@ assignable k;
            //@ ensures k == 0;
            void condCallWrong() {
                int i = 0;
                //@ maintaining i >= 0;
                while (step() < 100) {
                    i = i + 1;
                }
            }

            //@ requires k == 0;
            //@ assignable k;
            //@ ensures k >= 0;
            void condCallRight() {
                int i = 0;
                //@ maintaining i >= 0 && k >= 0;
                while (step() < 100) {
                    i = i + 1;
                }
            }
        }
    """.trimIndent()

    private val task2Cu: CompilationUnit by lazy { parseSource(task2Source, "LoopExits.java") }

    @Test
    fun `task2 invariant loop preserves failing early return`() {
        assertAllProven(verify(task2Cu, "invReturnRight"), "invReturnRight")
        assertHasFailed(verify(task2Cu, "invReturnWrong"), "invReturnWrong")
    }

    @Test
    fun `task2 contract loop preserves break exit state`() {
        assertAllProven(verify(task2Cu, "contractBreakRight"), "contractBreakRight")
        assertHasFailed(verify(task2Cu, "contractBreakWrong"), "contractBreakWrong")
    }

    @Test
    fun `task2 dead unrolled loop keeps pre-loop state`() {
        assertAllProven(verify(task2Cu, "deadLoopRight"), "deadLoopRight")
        assertHasFailed(verify(task2Cu, "deadLoopWrong"), "deadLoopWrong")
    }

    @Test
    fun `task2 exceptional loop exit stops side-effecting condition`() {
        assertAllProven(verify(task2Cu, "throwLoopCondRight"), "throwLoopCondRight")
        assertHasFailed(verify(task2Cu, "throwLoopCondWrong"), "throwLoopCondWrong")
    }

    @Test
    fun `task2 unreachable loop has no spurious preservation obligation`() {
        assertAllProven(verify(task2Cu, "unreachableLoopRight"), "unreachableLoopRight")
    }

    @Test
    fun `task2 invariant loop havocs condition call effects`() {
        assertAllProven(verify(task2Cu, "condCallRight"), "condCallRight")
        assertHasFailed(verify(task2Cu, "condCallWrong"), "condCallWrong")
    }

    //endregion

    //endregion

    //region Task 3: local/field scoping and callee view hygiene

    private val task3Source = """
        class Scoping {
            int n;
            int x;
            int y;
            int f;

            //@ requires this.n == 7 && n == 3;
            //@ ensures this.n == 7 && \result == 4 && n == 4;
            int paramShadowsField(int n) {
                n = n + 1;
                return n;
            }

            //@ requires this.n == 7 && x == 3;
            //@ ensures this.n == 7 && \result == 4;
            int localShadowsField(int x) {
                int n = x + 1;
                return n;
            }

            //@ requires this.x == 0;
            //@ ensures this.x == 1 && \result == 1;
            int branchLocalRight(boolean b) {
                if (b) {
                    int x = 5;
                }
                x = x + 1;
                return x;
            }

            //@ requires this.x == 0;
            //@ ensures this.x == 0;
            int branchLocalWrong(boolean b) {
                if (b) {
                    int x = 5;
                }
                x = x + 1;
                return x;
            }

            //@ requires this.x == 0;
            //@ ensures this.x == 1;
            void catchParamRight() {
                try {
                    throw new RuntimeException();
                } catch (RuntimeException x) {
                }
                x = x + 1;
            }

            //@ requires this.x == 0;
            //@ ensures this.x == 0;
            void catchParamWrong() {
                try {
                    throw new RuntimeException();
                } catch (RuntimeException x) {
                }
                x = x + 1;
            }

            //@ requires this.y == 0;
            //@ ensures this.y == 1;
            void catchLocalRight() {
                try {
                    throw new RuntimeException();
                } catch (RuntimeException e) {
                    int y = 5;
                }
                y = y + 1;
            }

            //@ requires this.y == 0;
            //@ ensures this.y == 0;
            void catchLocalWrong() {
                try {
                    throw new RuntimeException();
                } catch (RuntimeException e) {
                    int y = 5;
                }
                y = y + 1;
            }

            //@ assignable this.f;
            //@ ensures f == 5;
            void setF() {
                this.f = 5;
            }

            //@ ensures this.f == 5;
            void callFieldFromLocalShadowRight() {
                int f = 10;
                setF();
            }

            //@ ensures this.f == 10;
            void callFieldFromLocalShadowWrong() {
                int f = 10;
                setF();
            }
        }
    """.trimIndent()

    private val task3Cu: CompilationUnit by lazy { parseSource(task3Source, "Scoping.java") }

    @Test
    fun `task3 parameter shadows field`() {
        assertAllProven(verify(task3Cu, "paramShadowsField"), "paramShadowsField")
    }

    @Test
    fun `task3 local declaration shadows field`() {
        assertAllProven(verify(task3Cu, "localShadowsField"), "localShadowsField")
    }

    @Test
    fun `task3 branch local does not leak after the if`() {
        assertAllProven(verify(task3Cu, "branchLocalRight"), "branchLocalRight")
        assertHasFailed(verify(task3Cu, "branchLocalWrong"), "branchLocalWrong")
    }

    @Test
    fun `task3 catch parameter does not leak after the catch`() {
        assertAllProven(verify(task3Cu, "catchParamRight"), "catchParamRight")
        assertHasFailed(verify(task3Cu, "catchParamWrong"), "catchParamWrong")
    }

    @Test
    fun `task3 catch body local does not leak after the catch`() {
        assertAllProven(verify(task3Cu, "catchLocalRight"), "catchLocalRight")
        assertHasFailed(verify(task3Cu, "catchLocalWrong"), "catchLocalWrong")
    }

    @Test
    fun `task3 callee contract field is not shadowed by caller local`() {
        assertAllProven(verify(task3Cu, "callFieldFromLocalShadowRight"), "callFieldFromLocalShadowRight")
        assertHasFailed(verify(task3Cu, "callFieldFromLocalShadowWrong"), "callFieldFromLocalShadowWrong")
    }

    //endregion

    //endregion

    //region Task 4: attached AST, foreach, patterns, origins and invariant folding

    private val task4Source = """
        class PatternsAndLoops4 {
            static class Box { int v; }
            record BoxString(String value) { }
            record Pair(Object a, Object b) { }
            static class Holder { int[] arr; }
            static class Foo {
                int v;
                //@ requires x > 0;
                //@ ensures v == x;
                Foo(int x) { this.v = x; }
            }

            int[] arr;

            //@ ensures true;
            void forInitCtorRight() {
                for (Foo f = new Foo(1); false; ) { }
            }

            //@ ensures true;
            void forInitCtorWrong() {
                for (Foo f = new Foo(-1); false; ) { }
            }

            //@ requires b != null;
            //@ ensures b.v == 1;
            void doWhileLocalRight(Box b) {
                do { Box x = b; x.v = 1; } while (false);
            }

            //@ requires b != null;
            //@ ensures b.v == 0;
            void doWhileLocalWrong(Box b) {
                do { Box x = b; x.v = 1; } while (false);
            }

            //@ requires o instanceof Box && ((Box) o).v == 0;
            //@ ensures ((Box) o).v == 1;
            void doWhileCastRight(Object o) {
                do { Box x = (Box) o; x.v = 1; } while (false);
            }

            static int k;

            //@ assignable k;
            //@ ensures k == \old(k) + 1 && \result == 1;
            static int nextOne() { k = k + 1; return 1; }

            //@ requires k == 0;
            //@ assignable k;
            //@ ensures k == 1 && \result == 1;
            int switchCallSelectorRight() {
                switch (nextOne()) {
                    case 1: return 1;
                    default: return 0;
                }
            }

            //@ requires k == 0;
            //@ assignable k;
            //@ ensures k == 0;
            int switchCallSelectorWrong() {
                switch (nextOne()) {
                    case 1: return 1;
                    default: return 0;
                }
            }

            //@ requires h != null && h.arr != null && h.arr.length == 2 && h.arr[0] == 1 && h.arr[1] == 2;
            //@ ensures \result == 3;
            int foreachReceiverField(Holder h) {
                int s = 0;
                for (int x : h.arr) {
                    s = s + x;
                }
                return s;
            }

            //@ requires this.arr != null && this.arr.length == 2 && this.arr[0] == 1 && this.arr[1] == 2;
            //@ ensures \result == 3;
            int foreachFieldModified() {
                int s = 0;
                for (int x : this.arr) {
                    s = s + x;
                    this.arr = new int[0];
                }
                return s;
            }

            //@ requires b != null && b.value == null;
            //@ ensures \result == false;
            boolean recordWrongComponent(BoxString b) {
                return b instanceof BoxString(String s);
            }

            //@ requires o == null;
            //@ ensures false;
            void negatedWhileBreakWrong(Object o) {
                while (!(o instanceof String s)) {
                    break;
                }
            }
        }
    """.trimIndent()

    private val task4Cu: CompilationUnit by lazy { parseSource(task4Source, "PatternsAndLoops4.java") }

    @Test
    fun `task4 for-init constructor contract resolves`() {
        assertAllProven(verify(task4Cu, "forInitCtorRight"), "forInitCtorRight")
        assertHasFailed(verify(task4Cu, "forInitCtorWrong"), "forInitCtorWrong")
    }

    @Test
    fun `task4 do-while body keeps attached resolution`() {
        assertAllProven(verify(task4Cu, "doWhileLocalRight"), "doWhileLocalRight")
        assertHasFailed(verify(task4Cu, "doWhileLocalWrong"), "doWhileLocalWrong")
        assertAllProven(verify(task4Cu, "doWhileCastRight"), "doWhileCastRight")
    }

    @Test
    fun `task4 switch method call selector resolves`() {
        assertAllProven(verify(task4Cu, "switchCallSelectorRight"), "switchCallSelectorRight")
        assertHasFailed(verify(task4Cu, "switchCallSelectorWrong"), "switchCallSelectorWrong")
    }

    @Test
    fun `task4 foreach over receiver field captures iterable once`() {
        assertAllProven(verify(task4Cu, "foreachReceiverField"), "foreachReceiverField")
        assertAllProven(verify(task4Cu, "foreachFieldModified"), "foreachFieldModified")
    }

    @Test
    fun `task4 record pattern expression checks its components`() {
        assertAllProven(verify(task4Cu, "recordWrongComponent"), "recordWrongComponent")
    }

    @Test
    fun `task4 negated while post-loop assumptions are guarded on break`() {
        assertHasFailed(verify(task4Cu, "negatedWhileBreakWrong"), "negatedWhileBreakWrong")
    }

    @Test
    fun `task4 nested statement origins are preserved`() {
        val cu = parseSource(
            """
            class Origins {
                //@ ensures true;
                void m(boolean c) {
                    if (c) {
                        int x = 1;
                    }
                    while (c) {
                        int y = 2;
                    }
                }
            }
            """.trimIndent(),
            "Origins.java",
        )
        val method = cu.findAll(MethodDeclaration::class.java).single { it.nameAsString == "m" }
        val nf = Normalizer().normalize(method.body.get())
        val nfIf = nf.filterIsInstance<NfIf>().first()
        val innerIf = nfIf.thenStmts.first()
        assertEquals(5, innerIf.origin?.range?.orElse(null)?.begin?.line, "if branch inner origin")
        val nfLoop = nf.filterIsInstance<NfLoop>().first()
        val innerLoop = nfLoop.body.first()
        assertEquals(8, innerLoop.origin?.range?.orElse(null)?.begin?.line, "loop body inner origin")
    }

    @Test
    fun `task4 inherited invariant resolves across files`() {
        val dir = Files.createTempDirectory("vcg-invariants")
        Files.writeString(
            dir.resolve("Base.java"),
            """
            class Base {
                int x;
                //@ invariant x >= 0;
                void baseSet() { x = 0; }
            }
            """.trimIndent(),
        )
        Files.writeString(
            dir.resolve("Child.java"),
            """
            class Child extends Base {
                //@ ensures true;
                void m() { }
            }
            """.trimIndent(),
        )
        val parser = JavaParser(
            ParserConfiguration()
                .setProcessJml(true)
                .setLanguageLevel(ParserConfiguration.LanguageLevel.JAVA_21)
                .setSymbolResolver(
                    JavaSymbolSolver(CombinedTypeSolver(JavaParserTypeSolver(dir), ReflectionTypeSolver()))
                )
        )
        val childCu = parser.parse(dir.resolve("Child.java")).result.orElseThrow()
        val child = childCu.types.first()
        val invariants = InvariantFold.invariantsOf(child)
        assertTrue(invariants.isNotEmpty(), "inherited invariant from another file must be collected")
        assertTrue(
            invariants.any { it.expression.toString().contains("x") },
            "the base invariant must be present: $invariants"
        )
    }

    //endregion

    //endregion

    //region Task 5: Java evaluation order for stores, calls and compound assignments

    private val task5Source = """
        class EvalOrder {
            static int k;
            static Box box;
            static int[] arr;

            static class Box { int f; }
            static class M {
                //@ requires x == k;
                //@ ensures true;
                //@ assignable \nothing;
                int m(int x) { return 0; }
            }
            static M mbox;

            //@ assignable k;
            //@ ensures k == \old(k) + 1 && \result == k;
            static int next() { k = k + 1; return k; }

            //@ assignable k;
            //@ ensures k == \old(k) + 1 && \result == box;
            static Box getBox() { k = k + 1; return box; }

            //@ assignable k;
            //@ ensures k == \old(k) + 1 && \result == arr;
            static int[] getArr() { k = k + 1; return arr; }

            //@ assignable k;
            //@ ensures k == \old(k) + 1 && \result == mbox;
            static M getM() { k = k + 1; return mbox; }

            //@ requires a != null && a.length == 2 && a[0] == 0 && a[1] == 0;
            //@ ensures a[0] == 1 && a[1] == 0;
            static void postIncIndexRight(int[] a) { int i = 0; a[i++] = i; }

            //@ requires a != null && a.length == 2 && a[0] == 0 && a[1] == 0;
            //@ ensures a[0] == 0 && a[1] == 1;
            static void postIncIndexWrong(int[] a) { int i = 0; a[i++] = i; }

            //@ requires a != null && a.length == 3 && a[0] == 0 && a[1] == 0 && a[2] == 0 && k == 0;
            //@ assignable a[*], k;
            //@ ensures a[1] == 2 && a[0] == 0 && a[2] == 0 && k == 2;
            static void bothNextRight(int[] a) { a[next()] = next(); }

            //@ requires a != null && a.length == 3 && a[0] == 0 && a[1] == 0 && a[2] == 0 && k == 0;
            //@ assignable a[*], k;
            //@ ensures a[2] == 2;
            static void bothNextWrong(int[] a) { a[next()] = next(); }

            //@ requires box != null && box.f == 0 && k == 0;
            //@ ensures box.f == 1 && k == 1;
            static void fieldCompoundOnceRight() { getBox().f += 1; }

            //@ requires box != null && box.f == 0 && k == 0;
            //@ ensures box.f == 2;
            static void fieldCompoundOnceWrong() { getBox().f += 1; }

            //@ requires arr != null && arr.length == 2 && arr[0] == 1 && arr[1] == 1 && k == 0;
            //@ ensures arr[0] == 2 && arr[1] == 1 && k == 1;
            static void arrCompoundOnceRight() { int i = 0; getArr()[i] += 1; }

            //@ requires arr != null && arr.length == 2 && arr[0] == 1 && arr[1] == 1 && k == 0;
            //@ ensures arr[0] == 3;
            static void arrCompoundOnceWrong() { int i = 0; getArr()[i] += 1; }

            //@ requires mbox != null && k == 0;
            //@ assignable k;
            //@ ensures k == 2;
            static void receiverBeforeArgRight() { getM().m(next()); }

            //@ requires mbox != null && k == 0;
            //@ assignable k;
            //@ ensures k == 1;
            static void receiverBeforeArgWrong() { getM().m(next()); }
        }
    """.trimIndent()

    private val task5Cu: CompilationUnit by lazy { parseSource(task5Source, "EvalOrder.java") }

    @Test
    fun `task5 array store evaluates index before rhs`() {
        assertAllProven(verify(task5Cu, "postIncIndexRight"), "postIncIndexRight")
        assertHasFailed(verify(task5Cu, "postIncIndexWrong"), "postIncIndexWrong")
        assertAllProven(verify(task5Cu, "bothNextRight"), "bothNextRight")
        assertHasFailed(verify(task5Cu, "bothNextWrong"), "bothNextWrong")
    }

    @Test
    fun `task5 compound field receiver is evaluated once`() {
        assertAllProven(verify(task5Cu, "fieldCompoundOnceRight"), "fieldCompoundOnceRight")
        assertHasFailed(verify(task5Cu, "fieldCompoundOnceWrong"), "fieldCompoundOnceWrong")
        assertAllProven(verify(task5Cu, "arrCompoundOnceRight"), "arrCompoundOnceRight")
        assertHasFailed(verify(task5Cu, "arrCompoundOnceWrong"), "arrCompoundOnceWrong")
    }

    @Test
    fun `task5 call receiver is evaluated before arguments`() {
        val opts = u.copy(checkNull = false, checkStringIndex = false)
        assertAllProven(verify(task5Cu, "receiverBeforeArgRight", opts), "receiverBeforeArgRight", opts)
        assertHasFailed(verify(task5Cu, "receiverBeforeArgWrong", opts), "receiverBeforeArgWrong", opts)
    }

    //endregion

    //endregion

    //region Task 6: frames for callee fields, initializers and frame syntax

    private val task6Source = """
        class Frames6 {
            int f;
            int g;

            static class ArrHolder { int[] arr; }
            static class AA { int[] x; }
            static class BB { long[] x; }
            static class Inner { int g; }
            static class Box { Inner f; int[] arr; }

            //@ assignable this.f;
            //@ ensures true;
            void setF() { this.f = 1; }

            //@ assignable \nothing;
            //@ ensures true;
            void callSetFNothing() { setF(); }

            //@ assignable this.f;
            //@ ensures true;
            void callSetFThis() { setF(); }

            static class InitBad {
                int a = 1;
                //@ assignable \nothing;
                //@ ensures true;
                InitBad() { }
            }

            static class InitRight {
                int a = 1;
                //@ assignable this.a;
                //@ ensures true;
                InitRight() { }
            }

            //@ requires h != null && h.arr != null && h.arr.length == 1 && h.arr[0] == 0;
            //@ ensures h.arr != null && h.arr.length == 1 && h.arr[0] == 5;
            void setHolderArrRight(ArrHolder h) { h.arr = new int[]{5}; }

            //@ requires h != null && h.arr != null && h.arr.length == 1 && h.arr[0] == 0;
            //@ ensures h.arr[0] == 0;
            void setHolderArrWrong(ArrHolder h) { h.arr = new int[]{5}; }

            //@ requires a != null && b != null && a.x != null && b.x != null
            //@     && a.x.length == 1 && b.x.length == 1 && a.x[0] == 1 && b.x[0] == 2;
            //@ ensures \result == 3;
            long diffSortFields(AA a, BB b) { return a.x[0] + b.x[0]; }

            //@ requires true;
            //@ assignable p;
            void badFrameParam(Box p) { }

            //@ requires true;
            //@ assignable p.f.g;
            void badFrameNested(Box p) { }

            //@ requires a != null && a.length >= 1;
            //@ assignable (int[]) a;
            //@ ensures a[0] == 3;
            void castedFrameRight(int[] a) { a[0] = 3; }
        }
    """.trimIndent()

    private val task6Cu: CompilationUnit by lazy { parseSource(task6Source, "Frames6.java") }

    @Test
    fun `task6 callee field frame is checked against caller frame`() {
        assertAllProven(verify(task6Cu, "callSetFThis"), "callSetFThis")
        assertHasFailed(verify(task6Cu, "callSetFNothing"), "callSetFNothing")
    }

    @Test
    fun `task6 constructor initializer writes are checked against constructor frame`() {
        assertAllProven(verify(task6Cu, "InitRight"), "InitRight")
        assertHasFailed(verify(task6Cu, "InitBad"), "InitBad")
    }

    @Test
    fun `task6 non-this array field store is modeled`() {
        assertAllProven(verify(task6Cu, "setHolderArrRight"), "setHolderArrRight")
        assertHasFailed(verify(task6Cu, "setHolderArrWrong"), "setHolderArrWrong")
    }

    @Test
    fun `task6 field selector distinguishes same-named fields with different sorts`() {
        assertAllProven(verify(task6Cu, "diffSortFields", u), "diffSortFields U")
        assertAllProven(verify(task6Cu, "diffSortFields", b), "diffSortFields B")
    }

    @Test
    fun `task6 unsupported frame shapes are rejected without writes`() {
        for (name in listOf("badFrameParam", "badFrameNested")) {
            assertThrows(UnsupportedFeatureException::class.java) {
                verify(task6Cu, name)
            }
        }
    }

    @Test
    fun `task6 casted frame is accepted`() {
        assertAllProven(verify(task6Cu, "castedFrameRight"), "castedFrameRight")
    }

    //endregion

    //endregion

    //region Task 7: expression encoding, strings, switches, casts and quantifiers

    private val task7Source = """
        class Expr7 {
            static int c;

            //@ assignable c;
            //@ ensures c == \old(c) + 1 && \result == 1;
            static int touch() { c = c + 1; return 1; }

            //@ requires x == 2 && c == 0;
            //@ assignable c;
            //@ ensures c == 0 && \result == 0;
            int switchArmNotSelectedRight(int x) {
                return switch (x) {
                    case 1 -> touch();
                    default -> 0;
                };
            }

            //@ requires x == 2 && c == 0;
            //@ assignable c;
            //@ ensures c == 1;
            int switchArmNotSelectedWrong(int x) {
                return switch (x) {
                    case 1 -> touch();
                    default -> 0;
                };
            }

            //@ ensures \result == "a\tb";
            String escapedLiteralRight() { return "a\tb"; }

            //@ ensures \result == "a\tb";
            String escapedLiteralWrong() { return "x"; }

            //@ ensures \result == "true";
            String literalTrue() { return "true"; }

            //@ ensures \result == "null";
            String literalNull() { return "null"; }

            //@ ensures (b ? 1 : 2L) == 1L || (b ? 1 : 2L) == 2L;
            void conditionalSpec(boolean b) { }

            static class CBox { long v; }

            //@ requires o instanceof CBox && ((CBox) o).v == 7L;
            //@ ensures ((CBox) o).v == 7L;
            long castFieldLong(Object o) { return ((CBox) o).v; }

            //@ ensures (\forall Object o; o == null; o == null);
            void forallObject() { }

            //@ requires a != null && a.length == 3 && i == 1;
            //@ ensures \result == a[1];
            int byteIndexRight(byte[] a, byte i) { return a[i]; }

            //@ requires a != null && a.length == 3 && i == 1;
            //@ ensures \result == 0;
            int byteIndexWrong(byte[] a, byte i) { return a[i]; }

            //@ ensures true;
            long divideByZero(long x) { return x / 0L; }
        }
    """.trimIndent()

    private val task7Cu: CompilationUnit by lazy { parseSource(task7Source, "Expr7.java") }

    @Test
    fun `task7 unselected switch arm call has no effect`() {
        for (opts in listOf(u, b)) {
            assertAllProven(verify(task7Cu, "switchArmNotSelectedRight", opts), "switchArmRight $opts", opts)
            assertHasFailed(verify(task7Cu, "switchArmNotSelectedWrong", opts), "switchArmWrong $opts", opts)
        }
    }

    @Test
    fun `task7 string literals use one declared allocator`() {
        for (opts in listOf(u, b)) {
            assertAllProven(verify(task7Cu, "escapedLiteralRight", opts), "escapedRight $opts", opts)
            assertHasFailed(verify(task7Cu, "escapedLiteralWrong", opts), "escapedWrong $opts", opts)
            assertAllProven(verify(task7Cu, "literalTrue", opts), "literalTrue $opts", opts)
            assertAllProven(verify(task7Cu, "literalNull", opts), "literalNull $opts", opts)
        }
    }

    @Test
    fun `task7 conditional in specification promotes numeric branches`() {
        for (opts in listOf(u, b)) {
            assertAllProven(verify(task7Cu, "conditionalSpec", opts), "conditionalSpec $opts", opts)
        }
    }

    @Test
    fun `task7 reference cast preserves field sort`() {
        for (opts in listOf(u, b)) {
            assertAllProven(verify(task7Cu, "castFieldLong", opts), "castFieldLong $opts", opts)
        }
    }

    @Test
    fun `task7 reference quantifier binder uses object sort`() {
        for (opts in listOf(u, b)) {
            assertAllProven(verify(task7Cu, "forallObject", opts), "forallObject $opts", opts)
        }
    }

    @Test
    fun `task7 byte index is promoted and long division zero is falsifiable`() {
        for (opts in listOf(u, b)) {
            assertAllProven(verify(task7Cu, "byteIndexRight", opts), "byteIndexRight $opts", opts)
            assertHasFailed(verify(task7Cu, "byteIndexWrong", opts), "byteIndexWrong $opts", opts)
            val div = verify(task7Cu, "divideByZero", opts)
            val st = statuses(div, opts)
            assertTrue(
                div.conditions.any { it.kind == "divbyzero" && st[it.id] == VcgResult.Status.FAILED },
                "long division by zero must be a real FAILED obligation: ${describeVerdicts(div, st)}"
            )
        }
    }

    //endregion

    //region Task 8: datatypes, strings, spec calls and exception paths

    private val task8Source = """
        class Datatypes8 {
            /*@ \datatype RefList { rnil(); rcons(Object head, RefList tail); }; @*/
            /*@ \datatype BoxDt { box(); int value(int x); }; @*/

            //@ ensures rcons(null, rnil()) != rnil();
            void refDatatypeField() {}

            //@ ensures \result == 7;
            int value(int x) { return 7; }

            //@ ensures \result == 7;
            int callJavaMethodNamedLikeDatatype(int x) { return value(x); }

            /*@ private model boolean positive(long x) { return x > 0L; } @*/
            //@ ensures positive(1);
            void modelLongArgument() {}

            int c;

            //@ assignable c;
            //@ ensures c == \old(c) + 1 && \result == 1;
            int touch() { c = c + 1; return 1; }

            //@ ensures touch() == 1;
            void impureSpecCall() {}

            //@ requires a != null && a.length == 2 && a[0] == 0.0 && a[1] == -0.0;
            //@ ensures (\sum int j; 0 <= j && j < 2; a[j] == 0.0 ? 1 : 0) == 2;
            void countSignedZeros(double[] a) {}

            //@ requires a != null && a.length == 1 && a[0] != a[0];
            //@ ensures (\sum int j; 0 <= j && j < 1; a[j] == a[0] ? 1 : 0) == 0;
            void countNaN(double[] a) {}

            //@ ensures \result == 1;
            int badReservedParam(int ${'$'}result) { return ${'$'}result; }

            //@ ensures true;
            void badReservedLocal() { int ${'$'}tmp = 1; }
        }

        class StringThis8 {
            //@ ensures \result == 5;
            int length() { return 5; }

            //@ ensures \result == 5;
            int useLengthRight() { return this.length(); }

            //@ ensures \result == 6;
            int useLengthWrong() { return this.length(); }
        }

        class CallsIn8 {
            static class Box { int v; }
            static int c;

            //@ assignable c;
            //@ ensures c == 1 && \result == b;
            static Box stepBox(Box b) { c = 1; return b; }

            //@ assignable c;
            //@ ensures c == 1 && \result == 0;
            static int step() { c = 1; return 0; }

            //@ requires b != null && c == 0 && n >= 0;
            //@ assignable \everything;
            //@ ensures c >= 0;
            void loopReceiverCallRight(Box b, int n) {
                int i = 0;
                //@ maintaining 0 <= i && i <= n && c >= 0;
                //@ decreasing n - i;
                while (i < n) { stepBox(b).v = 1; i = i + 1; }
            }

            //@ requires b != null && c == 0 && n >= 0;
            //@ assignable \everything;
            //@ ensures c == 0;
            void loopReceiverCallWrong(Box b, int n) {
                int i = 0;
                //@ maintaining 0 <= i && i <= n && c >= 0;
                //@ decreasing n - i;
                while (i < n) { stepBox(b).v = 1; i = i + 1; }
            }

            //@ requires c == 0 && n > 0;
            //@ assignable c;
            //@ ensures c >= 0;
            void loopSwitchSelectorRight(int n) {
                int i = 0;
                //@ maintaining 0 <= i && i <= n && c >= 0;
                //@ decreasing n - i;
                while (i < n) { switch (step()) { default: i = i + 1; } }
            }

            //@ requires c == 0 && n > 0;
            //@ assignable c;
            //@ ensures c == 0;
            void loopSwitchSelectorWrong(int n) {
                int i = 0;
                //@ maintaining 0 <= i && i <= n && c >= 0;
                //@ decreasing n - i;
                while (i < n) { switch (step()) { default: i = i + 1; } }
            }
        }

        class InlineExc8 {
            static int c;

            //@ assignable c;
            //@ signals (\everything e) c == 1;
            //@ ensures c == 1;
            static void thrower() { c = 1; throw new RuntimeException(); }

            //@ requires c == 0;
            //@ assignable c;
            //@ ensures c == 2;
            void inlineCatchRight() {
                try { thrower(); } catch (RuntimeException e) { c = 2; }
            }

            //@ requires c == 0;
            //@ assignable c;
            //@ ensures c == 1;
            void inlineCatchWrong() {
                try { thrower(); } catch (RuntimeException e) { c = 2; }
            }

            //@ requires c == 0;
            //@ assignable c;
            //@ signals (\everything e) c == 1;
            void inlineSignalsRight() { thrower(); }

            //@ requires c == 0;
            //@ assignable c;
            //@ signals (\everything e) c == 0;
            void inlineSignalsWrong() { thrower(); }
        }

        class CtorExc8 {
            int x;

            //@ requires v < 0;
            //@ assignable this.x;
            //@ signals (\everything e) true;
            CtorExc8(int v) { this.x = v; throw new RuntimeException(); }
        }

        class CtorCaller8 {
            //@ ensures true;
            //@ signals (\everything e) true;
            void ctorSignalRight() { CtorExc8 x = new CtorExc8(-1); }

            //@ ensures true;
            //@ signals_only \nothing;
            void ctorSignalWrong() { CtorExc8 x = new CtorExc8(-1); }
        }

        class InvExc8 {
            int x;

            //@ invariant x >= 0;
            //@ assignable x;
            //@ signals (\everything e) true;
            void breakAndThrow() { x = -1; throw new RuntimeException(); }

            //@ invariant x >= 0;
            //@ assignable x;
            //@ signals (\everything e) true;
            void preserveAndThrow() { throw new RuntimeException(); }

            //@ invariant x >= 0;
            //@ assignable x;
            //@ signals (\everything e) true;
            //@ helper
            void helperBreakAndThrow() { x = -1; throw new RuntimeException(); }
        }

        class LoopFrameIdentity8 {
            int[] a;

            //@ requires a != null && a.length == 2 && a[0] == 0 && a[1] == 5 && i == 0;
            //@ assignable a[i];
            //@ ensures a[0] == 42 && a[1] == 5;
            void stableIndexFrameRight(int i) {
                int k = 0;
                //@ maintaining 0 <= k && k <= 1 && a != null && a.length == 2 && i == 0 &&
                //@   a[1] == 5 && (k == 0 ==> a[0] == 0) && (k == 1 ==> a[0] == 42);
                //@ decreasing 1 - k;
                //@ assignable a[i];
                while (k < 1) { a[i] = 42; k = k + 1; }
            }

            //@ requires a != null && a.length == 2 && a[0] == 0 && a[1] == 5 && i == 0;
            //@ assignable a[i];
            //@ ensures a[0] == 42 && a[1] == 6;
            void stableIndexFrameWrong(int i) {
                int k = 0;
                //@ maintaining 0 <= k && k <= 1 && a != null && a.length == 2 && i == 0 &&
                //@   a[1] == 5 && (k == 0 ==> a[0] == 0) && (k == 1 ==> a[0] == 42);
                //@ decreasing 1 - k;
                //@ assignable a[i];
                while (k < 1) { a[i] = 42; k = k + 1; }
            }
        }

    """.trimIndent()

    private val task8Cu: CompilationUnit by lazy { parseSource(task8Source, "Task8.java") }

    private val task8AritySource = """
        class DatatypesArity8 {
            /*@ \datatype RefList { rnil(); rcons(Object head, RefList tail); }; @*/
            /*@ \datatype BoxDt { box(); int value(int x); }; @*/

            //@ ensures value(1, 2) == 0;
            void wrongFunctionArity() {}

            //@ ensures rcons(1) != rnil();
            void wrongConstructorArity() {}
        }
    """.trimIndent()

    private val task8ArityCu: CompilationUnit by lazy { parseSource(task8AritySource, "Task8Arity.java") }

    private val task8ContradictorySource = """
        class ContradictoryAdt8 {
            /*@ \datatype List {
              @   nil();
              @   cons(int head, List tail);
              @   int bad(List xs);
              @   bad(nil()) = 0;
              @   bad(cons(h, t)) = 1;
              @   bad(nil()) = 2;
              @ };
              @*/
            //@ ensures true;
            void m() {}
        }
    """.trimIndent()

    private val task8ContradictoryCu: CompilationUnit by lazy {
        parseSource(task8ContradictorySource, "Task8Contradictory.java")
    }

    @Test
    fun `task8 reference datatype field is well sorted and solved`() {
        for (opts in listOf(u, b)) {
            assertAllProven(verify(task8Cu, "refDatatypeField", opts), "refDatatypeField $opts", opts)
        }
    }

    @Test
    fun `task8 Java method wins over same-named datatype function`() {
        for (opts in listOf(u, b)) {
            assertAllProven(
                verify(task8Cu, "callJavaMethodNamedLikeDatatype", opts),
                "callJavaMethodNamedLikeDatatype $opts", opts
            )
        }
    }

    @Test
    fun `task8 datatype terms validate arity`() {
        val fn = assertThrows(UnsupportedFeatureException::class.java) {
            verify(task8ArityCu, "wrongFunctionArity")
        }
        assertTrue(fn.message!!.contains("expects 1 argument"), fn.message)
        val ctor = assertThrows(UnsupportedFeatureException::class.java) {
            verify(task8ArityCu, "wrongConstructorArity")
        }
        assertTrue(ctor.message!!.contains("expects 2 argument"), ctor.message)
    }

    @Test
    fun `task8 model method long parameter converts int argument`() {
        for (opts in listOf(u, b)) {
            assertAllProven(verify(task8Cu, "modelLongArgument", opts), "modelLongArgument $opts", opts)
        }
    }

    @Test
    fun `task8 impure specification expression call is rejected`() {
        val ex = assertThrows(UnsupportedFeatureException::class.java) {
            verify(task8Cu, "impureSpecCall")
        }
        assertTrue(ex.message!!.contains("specification expression"), ex.message)
    }

    @Test
    fun `task8 fp count uses IEEE equality for zeros and NaN`() {
        for (opts in listOf(u, b)) {
            assertAllProven(verify(task8Cu, "countSignedZeros", opts), "countSignedZeros $opts", opts)
            assertAllProven(verify(task8Cu, "countNaN", opts), "countNaN $opts", opts)
        }
    }

    @Test
    fun `task8 reserved dollar identifiers are rejected`() {
        val p = assertThrows(UnsupportedFeatureException::class.java) {
            verify(task8Cu, "badReservedParam")
        }
        assertTrue(p.message!!.contains("reserved internal"), p.message)
        val l = assertThrows(UnsupportedFeatureException::class.java) {
            verify(task8Cu, "badReservedLocal")
        }
        assertTrue(l.message!!.contains("reserved internal"), l.message)
    }

    @Test
    fun `task8 non-string this length call resolves to Java method`() {
        for (opts in listOf(u, b)) {
            assertAllProven(verify(task8Cu, "useLengthRight", opts), "useLengthRight $opts", opts)
            assertHasFailed(verify(task8Cu, "useLengthWrong", opts), "useLengthWrong $opts", opts)
        }
    }

    @Test
    fun `task8 callsIn sees assignment receivers and switch selectors`() {
        for (opts in listOf(u, b)) {
            assertAllProven(verify(task8Cu, "loopReceiverCallRight", opts), "loopReceiverCallRight $opts", opts)
            assertHasFailed(verify(task8Cu, "loopReceiverCallWrong", opts), "loopReceiverCallWrong $opts", opts)
            assertAllProven(verify(task8Cu, "loopSwitchSelectorRight", opts), "loopSwitchSelectorRight $opts", opts)
            assertHasFailed(verify(task8Cu, "loopSwitchSelectorWrong", opts), "loopSwitchSelectorWrong $opts", opts)
        }
    }

    @Test
    fun `task8 inline calls propagate exceptional paths`() {
        val inline = u.copy(defaultCallStrategy = CallStrategy.INLINE)
        assertAllProven(verify(task8Cu, "inlineCatchRight", inline), "inlineCatchRight", inline)
        assertHasFailed(verify(task8Cu, "inlineCatchWrong", inline), "inlineCatchWrong", inline)
        assertAllProven(verify(task8Cu, "inlineSignalsRight", inline), "inlineSignalsRight", inline)
        assertHasFailed(verify(task8Cu, "inlineSignalsWrong", inline), "inlineSignalsWrong", inline)
    }

    @Test
    fun `task8 constructor contracts model exceptional outcome`() {
        val opts = u
        assertAllProven(verify(task8Cu, "ctorSignalRight", opts), "ctorSignalRight", opts)
        assertHasFailed(verify(task8Cu, "ctorSignalWrong", opts), "ctorSignalWrong", opts)
    }

    @Test
    fun `task8 class invariant is checked on exceptional exit`() {
        val opts = u
        assertHasFailed(verify(task8Cu, "breakAndThrow", opts), "breakAndThrow", opts)
        assertAllProven(verify(task8Cu, "preserveAndThrow", opts), "preserveAndThrow", opts)
        assertAllProven(verify(task8Cu, "helperBreakAndThrow", opts), "helperBreakAndThrow", opts)
    }

    @Test
    fun `task8 loop array frame uses identical pre-state index`() {
        for (opts in listOf(u, b)) {
            assertAllProven(verify(task8Cu, "stableIndexFrameRight", opts), "stableIndexFrameRight $opts", opts)
            assertHasFailed(verify(task8Cu, "stableIndexFrameWrong", opts), "stableIndexFrameWrong $opts", opts)
        }
    }

    @Test
    fun `task8 contradictory datatype clauses are rejected`() {
        val ex = assertThrows(UnsupportedFeatureException::class.java) {
            verify(task8ContradictoryCu, "m")
        }
        assertTrue(ex.message!!.contains("datatype clauses") || ex.message!!.contains("contradictory"), ex.message)
    }

    //endregion
}
