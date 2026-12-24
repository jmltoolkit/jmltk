/* This file is part of jmltoolkit project - https://github.com/jmltoolkit
 * jmltk is licensed under the Lesser GNU General Public License Version 2 and Apache License
 * SPDX-License-Identifier: LGPL-3.0-or-later Apache-2.0
 */
package io.github.jmltoolkit.vcg

import com.github.javaparser.JavaParser
import com.github.javaparser.ParserConfiguration
import com.github.javaparser.ast.CompilationUnit
import com.github.javaparser.ast.body.CallableDeclaration
import com.github.javaparser.ast.body.MethodDeclaration
import com.github.javaparser.symbolsolver.JavaSymbolSolver
import com.github.javaparser.symbolsolver.resolution.typesolvers.CombinedTypeSolver
import com.github.javaparser.symbolsolver.resolution.typesolvers.JavaParserTypeSolver
import com.github.javaparser.symbolsolver.resolution.typesolvers.ReflectionTypeSolver
import io.github.jmltoolkit.smt.SmtQuery
import io.github.jmltoolkit.smt.model.SExpr
import io.github.jmltoolkit.smt.solver.AppendableTo
import io.github.jmltoolkit.smt.solver.SExprParser
import io.github.jmltoolkit.smt.solver.Solver
import io.github.jmltoolkit.smt.solver.SolverAnswer
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.Timeout
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Files
import java.nio.file.Path

/**
 * Regression tests for Task 9 of the review plan: refining-block validation in
 * initializers/inlined callees, crash-safe cache persistence, solver-error/UNKNOWN
 * handling in [VcgResult.check], batch exception/cancellation behaviour of
 * [VcgFacade], and tokenizer-aware query normalization.
 */
@Timeout(120)
class Task9InfraTest {
    @TempDir
    lateinit var tempDir: Path

    private fun parse(source: String, fileName: String = "Task9.java"): CompilationUnit {
        val dir = Files.createTempDirectory("vcg-task9")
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
        val r = parser.parse(file)
        assertTrue(r.isSuccessful, "$fileName: ${r.problems}")
        return r.result.orElseThrow()
    }

    private fun callable(cu: CompilationUnit, name: String): CallableDeclaration<*> =
        cu.findAll(CallableDeclaration::class.java).single { it.nameAsString == name }

    private fun statusResult(conditions: Int): VcgResult {
        val query = SmtQuery()
        val conds = List(conditions) { i ->
            VerificationCondition("c$i", "cond $i", SExprParser.parse("true")!!)
        }
        return VcgResult(query, conds)
    }

    private class StubSolver(vararg batches: List<SExpr>) : Solver() {
        private val queue = ArrayDeque(batches.toList())
        val answers = batches.firstOrNull() ?: emptyList()
        var invocations = 0

        override fun run(
            query: AppendableTo,
            onForm: ((SExpr) -> Unit)?,
            isCancelled: () -> Boolean,
            timeoutMillis: Long,
        ): SolverAnswer {
            invocations++
            val current = if (queue.isEmpty()) answers else queue.removeFirst()
            current.forEach { onForm?.invoke(it) }
            return SolverAnswer(current)
        }
    }

    private fun unsat(n: Int): List<SExpr> = List(n) { SExprParser.parse("unsat")!! }
    private fun sat(n: Int): List<SExpr> = List(n) { SExprParser.parse("sat")!! }
    private fun unknown(n: Int): List<SExpr> = List(n) { SExprParser.parse("unknown")!! }

    //region refining blocks in constructor initializers and inlined callees

    private val refiningSource = """
        class Refining9 {
            //@ ensures true;
            Refining9() {
            }

            {
                int y = 0;
                //@ refining
                //@ assignable \nothing;
                //@ begin
                y = 1;
                //@ end
            }

            void helperBadRefining() {
                int y = 0;
                //@ refining
                //@ assignable \nothing;
                //@ begin
                y = 2;
                //@ end
            }

            //@ ensures true;
            void callerInlineRefining() {
                helperBadRefining();
            }
        }
    """.trimIndent()

    @Test
    fun `refining block in constructor initializer is rejected`() {
        val cu = parse(refiningSource, "Refining9.java")
        val ex = assertThrows(UnsupportedFeatureException::class.java) {
            Vcg(VcgContext.of(callable(cu, "Refining9")), VcgOptions()).verify()
        }
        assertTrue(ex.message!!.contains("refining"), ex.message)
    }

    @Test
    fun `refining block in inlined callee is rejected`() {
        val cu = parse(refiningSource, "Refining9b.java")
        val ex = assertThrows(UnsupportedFeatureException::class.java) {
            Vcg(
                VcgContext.of(callable(cu, "callerInlineRefining")),
                VcgOptions(defaultCallStrategy = CallStrategy.INLINE),
            ).verify()
        }
        assertTrue(ex.message!!.contains("refining"), ex.message)
    }

    //endregion

    //region cache persistence

    @Test
    fun `cache load clears stale entries when the file becomes corrupt`() {
        val file = tempDir.resolve("vcg-cache.properties")
        Files.writeString(file, "good=PROVEN\n")
        val cache = FileVcgCache(file)
        cache.load()
        assertEquals(listOf(VcgResult.Status.PROVEN), cache.get("good"))
        Files.writeString(file, "key=\\uZZZZ\n")
        cache.load()
        assertEquals(0, cache.size)
        assertNull(cache.get("good"))
    }

    @Test
    fun `cache load clears entries when file is deleted`() {
        val file = tempDir.resolve("vcg-cache-missing.properties")
        Files.writeString(file, "good=PROVEN\n")
        val cache = FileVcgCache(file)
        cache.load()
        assertEquals(1, cache.size)
        Files.delete(file)
        cache.load()
        assertEquals(0, cache.size)
    }

    @Test
    fun `cache load rejects comma-only status encoding`() {
        val file = tempDir.resolve("vcg-cache-comma.properties")
        Files.writeString(file, "bad=,\ngood=PROVEN\n")
        val cache = FileVcgCache(file)
        cache.load()
        assertNull(cache.get("bad"), "a lone comma is corrupt, not an empty status list")
        assertEquals(listOf(VcgResult.Status.PROVEN), cache.get("good"))
    }

    @Test
    fun `cache save writes atomically and cleans up the temp file`() {
        val file = tempDir.resolve("nested").resolve("vcg-cache.properties")
        val cache = FileVcgCache(file)
        cache.put("k", listOf(VcgResult.Status.PROVEN, VcgResult.Status.FAILED))
        cache.save()
        assertTrue(Files.isRegularFile(file))
        val reloaded = FileVcgCache(file).also { it.load() }
        assertEquals(listOf(VcgResult.Status.PROVEN, VcgResult.Status.FAILED), reloaded.get("k"))
        val leftovers = Files.list(file.parent).use { s ->
            s.filter { it != file }.toList()
        }
        assertTrue(leftovers.isEmpty(), "atomic save left temporary files behind: $leftovers")
    }

    @Test
    fun `cache save failure leaves the target untouched and never throws`() {
        val dir = tempDir.resolve("cache-dir")
        Files.createDirectories(dir)
        Files.writeString(dir.resolve("keep.txt"), "keep")
        val cache = FileVcgCache(dir)
        cache.put("k", listOf(VcgResult.Status.PROVEN))
        cache.save()
        assertTrue(Files.isDirectory(dir))
        assertEquals("keep", Files.readString(dir.resolve("keep.txt")))
        val leftovers = Files.list(tempDir).use { s -> s.filter { it != dir }.toList() }
        assertTrue(leftovers.isEmpty(), "failed atomic save left temporary files behind: $leftovers")
    }

    //endregion

    //region VcgResult memoization and solver errors

    @Test
    fun `unknown verdicts are not memoized and a longer timeout can retry`() {
        val res = statusResult(1)
        val solver = StubSolver(unknown(1), unsat(1))
        val first = res.check(solver, timeoutMillis = 10)
        assertEquals(VcgResult.Status.UNKNOWN, first["c0"])
        val second = res.check(solver, timeoutMillis = 1000)
        assertEquals(VcgResult.Status.PROVEN, second["c0"])
        assertEquals(2, solver.invocations)
    }

    @Test
    fun `solver and timeout arguments participate in memoization`() {
        val res = statusResult(1)
        val a = StubSolver(unsat(1))
        val b = StubSolver(sat(1))
        assertEquals(VcgResult.Status.PROVEN, res.check(a, timeoutMillis = 10)["c0"])
        assertEquals(VcgResult.Status.FAILED, res.check(b, timeoutMillis = 10)["c0"])
        assertEquals(1, a.invocations)
        assertEquals(1, b.invocations)
        // same solver, different timeout -> not served from the 10 ms memo
        assertEquals(VcgResult.Status.PROVEN, res.check(a, timeoutMillis = 20)["c0"])
        assertEquals(2, a.invocations)
    }

    @Test
    fun `partial unknown is not cached as a whole result`() {
        val res = statusResult(2)
        val solver = StubSolver(
            listOf(SExprParser.parse("unsat")!!, SExprParser.parse("unknown")!!),
            listOf(SExprParser.parse("unsat")!!, SExprParser.parse("unsat")!!),
        )
        val first = res.check(solver)
        assertEquals(VcgResult.Status.PROVEN, first["c0"])
        assertEquals(VcgResult.Status.UNKNOWN, first["c1"])
        val second = res.check(solver)
        assertEquals(VcgResult.Status.PROVEN, second["c1"])
        assertEquals(2, solver.invocations)
    }

    @Test
    fun `solver error before a verdict marks that condition unknown not proven`() {
        val res = statusResult(2)
        val solver = StubSolver(
            listOf(
                SExprParser.parse("unsat")!!,
                SExprParser.parse("(error \"malformed assertion\")")!!,
                SExprParser.parse("unsat")!!,
            )
        )
        val st = res.check(solver)
        assertEquals(VcgResult.Status.PROVEN, st["c0"])
        assertEquals(VcgResult.Status.UNKNOWN, st["c1"], "an error response must never yield PROVEN")
    }

    @Test
    fun `solver error replacing a verdict does not shift alignment`() {
        val res = statusResult(2)
        val solver = StubSolver(
            listOf(
                SExprParser.parse("(error \"bad\")")!!,
                SExprParser.parse("unsat")!!,
                SExprParser.parse("unsat")!!,
            )
        )
        val st = res.check(solver)
        assertFalse(
            st.values.any { it == VcgResult.Status.PROVEN },
            "after an error response no condition may be reported PROVEN: $st"
        )
    }

    @Test
    fun `trailing solver error prevents all conditions from being proven`() {
        val res = statusResult(1)
        val solver = StubSolver(
            listOf(SExprParser.parse("unsat")!!, SExprParser.parse("(error \"bad\")")!!)
        )
        val st = res.check(solver)
        assertFalse(
            st.values.any { it == VcgResult.Status.PROVEN },
            "a trailing solver error invalidates the run: $st"
        )
    }

    //endregion

    //region VcgFacade batch exceptions, callbacks and normalization

    private val facadeSource = """
        class Facade9 {
            //@ ensures true;
            void good1() { }

            //@ ensures true;
            void good2() { }

            //@ ensures true;
            void bad() {
                Runnable r = () -> { };
            }
        }
    """.trimIndent()

    @Test
    fun `verifyAll unwraps execution exception cause`() {
        val cu = parse(facadeSource, "Facade9.java")
        val facade = VcgFacade(VcgOptions(mode = VerificationMode.UNBOUNDED))
        val bad = callable(cu, "bad")
        val ex = assertThrows(UnsupportedFeatureException::class.java) {
            facade.verifyAll(listOf(bad))
        }
        assertTrue(ex.message!!.contains("lambda"), ex.message)
        val ex2 = assertThrows(UnsupportedFeatureException::class.java) {
            facade.verifyAndCheckAll(listOf(bad))
        }
        assertTrue(ex2.message!!.contains("lambda"), ex2.message)
    }

    @Test
    fun `checkAll unwraps execution exception cause`() {
        val res = statusResult(1)
        val boom = object : Solver() {
            override fun run(query: AppendableTo, onForm: ((SExpr) -> Unit)?, isCancelled: () -> Boolean, timeoutMillis: Long): SolverAnswer = throw IllegalStateException("boom")
        }
        val facade = VcgFacade(solver = { boom })
        val ex = assertThrows(IllegalStateException::class.java) {
            facade.checkAll(listOf(res))
        }
        assertTrue(ex.message == "boom", ex.toString())
    }

    @Test
    fun `callback errors are separated from verification failures and all suppressed`() {
        val cu = parse(facadeSource, "Facade9b.java")
        val facade = VcgFacade(
            options = VcgOptions(mode = VerificationMode.UNBOUNDED),
            solver = { StubSolver(unsat(1)) },
        )
        val good = listOf(callable(cu, "good1"), callable(cu, "good2"))
        val cbEx = assertThrows(IllegalStateException::class.java) {
            facade.verifyAndCheckAll(good) { throw IllegalStateException("callback failed") }
        }
        assertEquals("callback failed", cbEx.message)
        // a verification failure is the primary exception; callback failures are suppressed
        val callables = listOf(callable(cu, "good1"), callable(cu, "bad"))
        val sequential = VcgFacade(
            options = VcgOptions(mode = VerificationMode.UNBOUNDED),
            pool = java.util.concurrent.ForkJoinPool(1),
            solver = { StubSolver(unsat(1)) },
        )
        val workEx = assertThrows(UnsupportedFeatureException::class.java) {
            sequential.verifyAndCheckAll(callables) { throw IllegalStateException("callback failed") }
        }
        assertTrue(workEx.message!!.contains("lambda"), workEx.message)
        assertTrue(workEx.suppressed.any { it is IllegalStateException && it.message == "callback failed" })
    }

    @Test
    fun `normalize preserves whitespace and semicolons inside string literals and quoted symbols`() {
        val text = "(assert\n  (= s \"a  b;c\")) ; comment\n(assert (= t |x  ; y|)) (assert (= u \":named x\"))"
        val normalized = VcgFacade.normalize(text)
        assertEquals(
            "(assert (= s \"a  b;c\")) (assert (= t |x  ; y|)) (assert (= u \":named x\"))",
            normalized
        )
    }

    @Test
    fun `normalize handles doubled quotes in SMT strings`() {
        val text = "(assert (= s \"a\"\"b;c\")) ; trailing\n(assert true)"
        assertEquals("(assert (= s \"a\"\"b;c\")) (assert true)", VcgFacade.normalize(text))
    }

    //endregion
}
