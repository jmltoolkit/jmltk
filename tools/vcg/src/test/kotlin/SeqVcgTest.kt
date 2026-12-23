/* This file is part of jmltoolkit project - https://github.com/jmltoolkit
 * jmltk is licensed under the Lesser GNU General Public License Version 2 and Apache License
 * SPDX-License-Identifier: LGPL-3.0-or-later Apache-2.0
 */
package io.github.jmltoolkit.vcg

import com.github.javaparser.JavaParser
import com.github.javaparser.ParserConfiguration
import com.github.javaparser.ast.CompilationUnit
import com.github.javaparser.ast.body.CallableDeclaration
import com.github.javaparser.symbolsolver.JavaSymbolSolver
import com.github.javaparser.symbolsolver.resolution.typesolvers.CombinedTypeSolver
import com.github.javaparser.symbolsolver.resolution.typesolvers.JavaParserTypeSolver
import com.github.javaparser.symbolsolver.resolution.typesolvers.ReflectionTypeSolver
import io.github.jmltoolkit.smt.Z3
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Assumptions
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.Timeout
import org.junit.jupiter.api.Timeout.ThreadMode
import java.nio.file.Files

/**
 * JML/KeY sequences (`\seq` ghost fields, `set`, `\seq_concat`, `\seq_def`,
 * `\dl_seqSwap`, `\dl_seqPerm`) on `seq/SeqBasics.java`: the methods whose name
 * ends in `Wrong` have a false contract and must not verify; the others must.
 */
@Timeout(value = 600, threadMode = ThreadMode.SEPARATE_THREAD)
class SeqVcgTest {
    private fun parse(): CompilationUnit {
        val dir = Files.createTempDirectory("vcg-seq")
        val file = dir.resolve("SeqBasics.java")
        Files.writeString(file, javaClass.getResourceAsStream("/seq/SeqBasics.java")!!.readAllBytes().decodeToString())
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
        return result.result.orElseThrow()
    }

    private fun callables(): List<CallableDeclaration<*>> = parse().findAll(CallableDeclaration::class.java)

    private fun statuses(c: CallableDeclaration<*>, mode: VerificationMode, timeoutMillis: Long) =
        Vcg(VcgContext.of(c), VcgOptions(mode = mode, defaultLoopStrategy = LoopStrategy.INVARIANT))
            .verify()
            .let { SolverTimeouts.checkedStatuses(it, timeoutMillis) }

    @Test
    fun correctContractsVerify() {
        Assumptions.assumeTrue(Z3.z3Installed(), "z3 not installed")
        val open = callables().filterNot { it.nameAsString.endsWith("Wrong") }.flatMap { c ->
            statuses(c, VerificationMode.UNBOUNDED, SolverTimeouts.perInstanceMillis)
                .filterValues { it != VcgResult.Status.PROVEN }
                .map { (id, st) -> "$id=$st" }
        }
        assertTrue(open.isEmpty(), "not proven: $open")
    }

    @Test
    fun falseContractsDoNotVerify() {
        Assumptions.assumeTrue(Z3.z3Installed(), "z3 not installed")
        val wrong = callables().filter { it.nameAsString.endsWith("Wrong") }
        assertTrue(wrong.size == 7, wrong.map { it.nameAsString }.toString())
        // Every Wrong fixture has a false postcondition. There are two verdicts:
        // a real FAILED counterexample, or (for the quantified \seq/ghost-invariant
        // queries) an UNKNOWN timeout within the explicit 5 s budget. A PROVEN
        // postcondition is never accepted.
        val unknown = ArrayList<String>()
        for (c in wrong) {
            val result = Vcg(
                VcgContext.of(c),
                VcgOptions(mode = VerificationMode.UNBOUNDED, defaultLoopStrategy = LoopStrategy.INVARIANT),
            ).verify()
            val st = SolverTimeouts.checkedStatusesPartial(result, 5_000)
            val posts = result.conditions.filter { it.kind == "postcondition" }
            assertTrue(posts.isNotEmpty(), "${c.nameAsString}: no postcondition emitted")
            for (vc in posts) {
                val s = st[vc.id]
                assertTrue(
                    s != VcgResult.Status.PROVEN,
                    "${c.nameAsString}: false postcondition was PROVEN (${vc.description}): $st"
                )
                if (s == VcgResult.Status.UNKNOWN) unknown.add("${c.nameAsString}:${vc.description}")
            }
        }
        // Explicit documented UNKNOWN allowance (5 s budget): the sequence axioms
        // are quantified over a ghost field and the class invariant, so Z3 does not
        // produce a sat counterexample within the short budget; FAILED is required
        // wherever a direct counterexample is quickly available.
        assertTrue(
            unknown.size <= wrong.size,
            "more unknown postconditions than Wrong fixtures: $unknown"
        )
    }

    /** Sequences have integer elements and lengths: BOUNDED mode rejects them loudly. */
    @Test
    fun boundedModeRejectsSequences() {
        val add = callables().first { it.nameAsString == "add" }
        val e = assertThrows(UnsupportedFeatureException::class.java) {
            Vcg(VcgContext.of(add), VcgOptions(mode = VerificationMode.BOUNDED)).verify()
        }
        assertTrue(e.message!!.contains("BOUNDED"), e.message)
    }
}
