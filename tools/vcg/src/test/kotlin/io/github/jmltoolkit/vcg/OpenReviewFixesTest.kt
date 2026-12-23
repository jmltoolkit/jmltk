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
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Assumptions
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.Timeout
import java.nio.file.Files

/**
 * Regression tests for the six open review findings on the VCG review-fix branch:
 * lexical scopes (standalone blocks, loop bodies, switch cases), caller frame
 * enforcement for default/everything/inlined/constructor frames, impure pattern
 * scopes in `while`, non-String index methods, `normal_behavior` no-throw, and
 * field-selector keying by declaring type for same-named same-sort shadowed fields.
 */
@Timeout(240)
class OpenReviewFixesTest {
    private val u = VcgOptions(mode = VerificationMode.UNBOUNDED)
    private val b = VcgOptions(mode = VerificationMode.BOUNDED)

    private fun parseSource(source: String, fileName: String): CompilationUnit {
        val dir = Files.createTempDirectory("vcg-open-review")
        val file = dir.resolve(fileName)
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

    private fun statuses(result: VcgResult): Map<String, VcgResult.Status> {
        Assumptions.assumeTrue(Z3.z3Installed(), "z3 not installed")
        return SolverTimeouts.checkedStatuses(result)
    }

    private fun assertAllProven(result: VcgResult, label: String) {
        val st = statuses(result)
        assertEquals(
            emptySet<VcgResult.Status>(),
            st.values.filter { it != VcgResult.Status.PROVEN }.toSet(),
            "$label must be PROVEN: ${describe(result, st)}"
        )
    }

    private fun assertHasFailed(result: VcgResult, label: String) {
        val st = statuses(result)
        assertTrue(
            st.values.any { it == VcgResult.Status.FAILED },
            "$label must contain a FAILED condition: ${describe(result, st)}"
        )
    }

    private fun describe(result: VcgResult, st: Map<String, VcgResult.Status>): String =
        result.conditions.joinToString(", ") { "${it.kind}:${it.description}=${st[it.id]}" }

    //region finding 1: block/loop/switch lexical scopes

    private val scopeSource = """
        class ScopeFixes {
            int x;

            //@ requires this.x == 0;
            //@ ensures this.x == 0;
            void blockLeakWrong() { { int x = 7; } x = 3; }

            //@ requires this.x == 0;
            //@ ensures this.x == 3;
            void blockLeakRight() { { int x = 7; } x = 3; }

            //@ requires this.x == 0;
            //@ ensures this.x == 0;
            void loopLeakWrong(boolean b) { while (b) { int x = 7; b = false; } x = 3; }

            //@ requires this.x == 0;
            //@ ensures this.x == 3;
            void loopLeakRight(boolean b) { while (b) { int x = 7; b = false; } x = 3; }

            //@ requires this.x == 0;
            //@ ensures this.x == 0;
            void switchLeakWrong(int k) { switch (k) { case 1: int x = 7; break; default: break; } x = 3; }

            //@ requires this.x == 0;
            //@ ensures this.x == 3;
            void switchLeakRight(int k) { switch (k) { case 1: int x = 7; break; default: break; } x = 3; }
        }
    """.trimIndent()

    private val scopeCu by lazy { parseSource(scopeSource, "ScopeFixes.java") }

    @Test
    fun `standalone block local does not leak`() {
        for (opts in listOf(u, b)) {
            assertHasFailed(verify(scopeCu, "blockLeakWrong", opts), "blockLeakWrong $opts")
            assertAllProven(verify(scopeCu, "blockLeakRight", opts), "blockLeakRight $opts")
        }
    }

    @Test
    fun `loop body local does not leak`() {
        for (opts in listOf(u, b)) {
            assertHasFailed(verify(scopeCu, "loopLeakWrong", opts), "loopLeakWrong $opts")
            assertAllProven(verify(scopeCu, "loopLeakRight", opts), "loopLeakRight $opts")
        }
    }

    @Test
    fun `switch case local does not leak`() {
        for (opts in listOf(u, b)) {
            assertHasFailed(verify(scopeCu, "switchLeakWrong", opts), "switchLeakWrong $opts")
            assertAllProven(verify(scopeCu, "switchLeakRight", opts), "switchLeakRight $opts")
        }
    }

    //endregion

    //region finding 2: caller frame writes for default/everything/inline/constructor

    private val frameSource = """
        class FrameFixes {
            int f;
            int g;

            static class Box { int v; }

            // no assignable clause: JML default \everything
            //@ ensures true;
            void noFrameWrite() { this.g = 1; }

            //@ assignable \everything;
            //@ ensures true;
            void everyWrite() { this.g = 1; }

            //@ assignable this.g;
            //@ ensures true;
            void helperWriteG() { this.g = 1; }

            void bareHelperWriteG() { this.g = 1; }

            //@ assignable \nothing;
            //@ ensures true;
            void callNoFrameNothing() { noFrameWrite(); }

            //@ assignable \everything;
            //@ ensures true;
            void callNoFrameEverything() { noFrameWrite(); }

            //@ assignable \nothing;
            //@ ensures true;
            void callEveryNothing() { everyWrite(); }

            //@ assignable \everything;
            //@ ensures true;
            void callEveryEverything() { everyWrite(); }

            //@ assignable \nothing;
            //@ ensures true;
            void callHelperNothing() { helperWriteG(); }

            //@ assignable this.g;
            //@ ensures true;
            void callHelperThisG() { helperWriteG(); }

            //@ assignable \nothing;
            //@ ensures true;
            void callBareHelperNothing() { bareHelperWriteG(); }

            //@ assignable this.g;
            //@ ensures true;
            void callBareHelperThisG() { bareHelperWriteG(); }

            static class CtorEvery {
                int x;
                //@ assignable \everything;
                //@ ensures true;
                CtorEvery() { this.x = 1; }
            }

            static class CtorDefault {
                int x;
                //@ ensures true;
                CtorDefault() { this.x = 1; }
            }

            static class CtorFresh {
                int x;
                //@ assignable this.x;
                //@ ensures true;
                CtorFresh() { this.x = 1; }
            }

            static class CtorParam {
                int x;
                //@ assignable p.v;
                //@ ensures true;
                CtorParam(Box p) { p.v = 1; }
            }

            //@ assignable \nothing;
            //@ ensures true;
            void newEveryNothing() { CtorEvery c = new CtorEvery(); }

            //@ assignable \everything;
            //@ ensures true;
            void newEveryEverything() { CtorEvery c = new CtorEvery(); }

            //@ assignable \nothing;
            //@ ensures true;
            void newDefaultNothing() { CtorDefault c = new CtorDefault(); }

            //@ assignable \nothing;
            //@ ensures true;
            void newFreshNothing() { CtorFresh c = new CtorFresh(); }

            //@ requires b != null;
            //@ assignable \nothing;
            //@ ensures true;
            void newParamNothing(Box b) { CtorParam c = new CtorParam(b); }

            //@ requires b != null;
            //@ assignable b.v;
            //@ ensures true;
            void newParamRight(Box b) { CtorParam c = new CtorParam(b); }
        }
    """.trimIndent()

    private val frameCu by lazy { parseSource(frameSource, "FrameFixes.java") }

    @Test
    fun `default and everything callee frames require caller everything`() {
        assertHasFailed(verify(frameCu, "callNoFrameNothing"), "callNoFrameNothing")
        assertAllProven(verify(frameCu, "callNoFrameEverything"), "callNoFrameEverything")
        assertHasFailed(verify(frameCu, "callEveryNothing"), "callEveryNothing")
        assertAllProven(verify(frameCu, "callEveryEverything"), "callEveryEverything")
    }

    @Test
    fun `inlined callee writes are checked against caller frame`() {
        val inline = u.copy(defaultCallStrategy = CallStrategy.INLINE)
        assertHasFailed(verify(frameCu, "callHelperNothing", inline), "callHelperNothing inline")
        assertAllProven(verify(frameCu, "callHelperThisG", inline), "callHelperThisG inline")
        assertHasFailed(verify(frameCu, "callBareHelperNothing", inline), "callBareHelperNothing inline")
        assertAllProven(verify(frameCu, "callBareHelperThisG", inline), "callBareHelperThisG inline")
    }

    @Test
    fun `constructor call frames are checked`() {
        assertHasFailed(verify(frameCu, "newEveryNothing"), "newEveryNothing")
        assertAllProven(verify(frameCu, "newEveryEverything"), "newEveryEverything")
        assertHasFailed(verify(frameCu, "newDefaultNothing"), "newDefaultNothing")
        // a constructed object's own field is fresh state, not caller heap state
        assertAllProven(verify(frameCu, "newFreshNothing"), "newFreshNothing")
        assertHasFailed(verify(frameCu, "newParamNothing"), "newParamNothing")
        assertAllProven(verify(frameCu, "newParamRight"), "newParamRight")
    }

    //endregion

    //region finding 3: impure pattern scope in while

    private val patternWhileSource = """
        class PatternWhileFixes {
            static class Box { int v; }

            int calls;

            //@ requires true;
            //@ assignable calls;
            //@ ensures calls == \old(calls) + 1 && \result != null;
            Box next() {
                calls = calls + 1;
                return new Box();
            }

            //@ requires calls == 0;
            //@ assignable calls;
            //@ ensures true;
            void impureWhileDirect() {
                while (next() instanceof Box b) {
                    //@ assert b != null;
                    break;
                }
            }

            //@ requires calls == 0;
            //@ assignable calls;
            //@ ensures true;
            void impureWhileNegated() {
                while (!(next() instanceof Box b)) {
                    break;
                }
            }
        }
    """.trimIndent()

    private val patternWhileCu by lazy { parseSource(patternWhileSource, "PatternWhileFixes.java") }

    @Test
    fun `impure pattern scope in while is captured once per condition check`() {
        assertAllProven(verify(patternWhileCu, "impureWhileDirect"), "impureWhileDirect")
        assertAllProven(verify(patternWhileCu, "impureWhileNegated"), "impureWhileNegated")
    }

    //endregion

    //region finding 4: non-String charAt/substring no spurious string-index obligation

    private val stringReceiverSource = """
        class StringReceiverFixes {
            static class Custom {
                //@ ensures \result == 1;
                int charAt(int i) { return 1; }

                //@ ensures \result == 0;
                int substring(int from, int to) { return 0; }
            }

            //@ requires c != null;
            //@ ensures \result == 1;
            int callCharAt(Custom c) { return c.charAt(0); }

            //@ requires c != null;
            //@ ensures \result == 0;
            int callSubstring(Custom c) { return c.substring(0, 1); }
        }
    """.trimIndent()

    private val stringReceiverCu by lazy { parseSource(stringReceiverSource, "StringReceiverFixes.java") }

    @Test
    fun `non-String receiver index methods emit no string-index obligation`() {
        for (name in listOf("callCharAt", "callSubstring")) {
            val result = verify(stringReceiverCu, name)
            assertTrue(
                result.conditions.none { it.kind == "string-index" },
                "$name must not emit a string-index obligation: ${result.conditions.map { "${it.kind}:${it.description}" }}"
            )
            assertAllProven(result, name)
        }
    }

    //endregion

    //region finding 5: normal_behavior forbids exceptional exit

    private val normalBehaviorSource = """
        class NormalBehaviorFixes {
            int x;

            //@ invariant x >= 0;

            //@ normal_behavior
            //@ assignable x;
            //@ ensures true;
            void badThrowing() {
                x = -1;
                throw new RuntimeException();
            }

            //@ normal_behavior
            //@ assignable x;
            //@ ensures x >= 0;
            void goodNonThrowing() {
                x = 1;
            }
        }
    """.trimIndent()

    private val normalBehaviorCu by lazy { parseSource(normalBehaviorSource, "NormalBehaviorFixes.java") }

    @Test
    fun `normal_behavior throwing method violates no-throw contract`() {
        assertHasFailed(verify(normalBehaviorCu, "badThrowing"), "badThrowing")
        assertAllProven(verify(normalBehaviorCu, "goodNonThrowing"), "goodNonThrowing")
    }

    //endregion

    //region finding 6: field selector keyed by declaring type for same-name same-sort fields

    private val shadowFieldSource = """
        class ShadowBase {
            int[] x;
        }

        class ShadowSub extends ShadowBase {
            int[] x;
        }

        class ShadowFieldsCaller {
            //@ requires s != null &&
            //@   ((ShadowBase) s).x != null && s.x != null &&
            //@   ((ShadowBase) s).x.length >= 1 && s.x.length >= 1 &&
            //@   ((ShadowBase) s).x[0] == 1 && s.x[0] == 2;
            //@ ensures ((ShadowBase) s).x[0] == 1 && s.x[0] == 2;
            void shadowFieldsRight(ShadowSub s) { }

            //@ requires s != null &&
            //@   ((ShadowBase) s).x != null && s.x != null &&
            //@   ((ShadowBase) s).x.length >= 1 && s.x.length >= 1 &&
            //@   ((ShadowBase) s).x[0] == 1 && s.x[0] == 2;
            //@ ensures ((ShadowBase) s).x[0] == 2;
            void shadowFieldsWrong(ShadowSub s) { }
        }
    """.trimIndent()

    private val shadowFieldCu by lazy { parseSource(shadowFieldSource, "ShadowFields.java") }

    @Test
    fun `same-name same-sort shadowed fields use distinct selectors`() {
        for (opts in listOf(u, b)) {
            assertAllProven(verify(shadowFieldCu, "shadowFieldsRight", opts), "shadowFieldsRight $opts")
            assertHasFailed(verify(shadowFieldCu, "shadowFieldsWrong", opts), "shadowFieldsWrong $opts")
        }
    }

    //endregion
}
