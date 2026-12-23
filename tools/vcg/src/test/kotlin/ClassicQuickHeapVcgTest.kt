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
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Assumptions
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.Timeout
import org.junit.jupiter.api.Timeout.ThreadMode
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.CsvSource
import java.nio.file.Files

/**
 * The KeY case study `ClassicQuickHeap` (a min-QuickHeap, Navarro & Paredes), adapted
 * to the constructs the VCG models (see the fixture header): every callable must
 * verify in UNBOUNDED mode with loop invariants and contract calls. Mutants of the
 * code must not verify, which guards the proof against vacuity.
 */
@Timeout(value = 600, threadMode = ThreadMode.SEPARATE_THREAD)
class ClassicQuickHeapVcgTest {
    private val fixture: String =
        javaClass.getResourceAsStream("/quickheap/ClassicQuickHeap.java")!!.readAllBytes().decodeToString()

    private val options = VcgOptions(mode = VerificationMode.UNBOUNDED, defaultLoopStrategy = LoopStrategy.INVARIANT)

    private fun parse(source: String): CompilationUnit {
        val dir = Files.createTempDirectory("vcg-quickheap")
        val file = dir.resolve("ClassicQuickHeap.java")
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
        return result.result.orElseThrow()
    }

    private fun statuses(
        callable: CallableDeclaration<*>,
        timeoutMillis: Long = SolverTimeouts.perInstanceMillis,
    ): Map<String, VcgResult.Status> {
        val result = Vcg(VcgContext.of(callable), options).verify()
        assertTrue(result.conditions.isNotEmpty(), "no VCs for ${callable.nameAsString}")
        return SolverTimeouts.checkedStatuses(result, timeoutMillis)
    }

    @Test
    fun everyCallableVerifies() {
        Assumptions.assumeTrue(Z3.z3Installed(), "z3 not installed")
        // the seeded constructor and the 18 methods of the original (the model
        // methods `coupled()`/`siftInv(...)` are definitions, not verified)
        val callables = parse(fixture).findAll(CallableDeclaration::class.java).filter { it.contracts.isNotEmpty() }
        assertEquals(19, callables.size, callables.map { it.nameAsString }.toString())
        val open = callables.flatMap { c ->
            statuses(c).filterValues { it != VcgResult.Status.PROVEN }.map { (id, st) -> "$id=$st" }
        }
        assertTrue(open.isEmpty(), "not proven: $open")
    }

    /** A one-place code mutation of [method] (`from` occurs once in the fixture). */
    @ParameterizedTest
    @CsvSource(
        delimiter = '#',
        value = [
            "removeMin   # int x = a[first];                      # int x = a[last - 1];",
            "siftStep    # return sp;                             # return sp + 1;",
            "lomuto      # store++;                               # store = store + 2;",
            "pushPivot   # ns++;                                  # ns = ns + 2;",
            "grow        # t[k] = s[k] - first;                   # t[k] = s[k];",
            "randomIndex # m = m + len;                           # m = m - len;",
            "pop         # while (ns == 0 || s[ns - 1] != first) # while (ns == 0)",
            "swap        # a[j] = t;                              # a[j] = a[i];",
            // ghost-state mutants: the code is right, the abstract contents are not
            "swap        # \\dl_seqSwap(elems, i - first, j - first);  # \\dl_seqSwap(elems, i - first, i - first);",
            "removeMin   # set elems = (\\seq_def int q; first + 1; # set elems = (\\seq_def int q; first;",
            // frame mutant: the code writes `s[ns]`, outside the narrowed frame
            "pushPivot   # assignable s[ns], ns;                  # assignable s[ns + 1], ns;",
            "push        # set elems = \\seq_concat(elems, \\seq_singleton(x)); # set elems = \\seq_concat(elems, \\seq_singleton(0));",
        ]
    )
    fun mutantsDoNotVerify(method: String, from: String, to: String) {
        Assumptions.assumeTrue(Z3.z3Installed(), "z3 not installed")
        assertEquals(1, fixture.split(from).size - 1, "mutation site `$from` must be unique")
        val cu = parse(fixture.replace(from, to))
        val callable = cu.findAll(CallableDeclaration::class.java).single { it.nameAsString == method }
        // a refuted condition under quantified assumptions is often `unknown`
        // rather than `sat`: the mutant must just not be proven
        // a mutant only needs one condition that is not proven: an UNKNOWN after a
        // short budget shows that as well as a FAILED (a timeout never proves)
        val result = Vcg(VcgContext.of(callable), options).verify()
        val st = SolverTimeouts.checkedStatusesPartial(result, 5_000)
        assertTrue(
            st.values.any { it == VcgResult.Status.FAILED || it == VcgResult.Status.UNKNOWN },
            "mutant of $method verified: $st"
        )
    }
}
