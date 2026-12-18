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
            .checkProgressive(onCondition = { _, _, _ -> }, timeoutMillis = timeoutMillis)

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
        val proven = wrong.filter { c ->
            statuses(c, VerificationMode.UNBOUNDED, 5_000).values.all { it == VcgResult.Status.PROVEN }
        }
        assertTrue(proven.isEmpty(), "false contracts proven: ${proven.map { it.nameAsString }}")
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
