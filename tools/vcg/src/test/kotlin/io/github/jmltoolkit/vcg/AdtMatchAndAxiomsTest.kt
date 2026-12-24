/* This file is part of jmltoolkit project - https://github.com/jmltoolkit
 * jmltk is licensed under the Lesser GNU General Public License Version 2 and Apache License
 * SPDX-License-Identifier: LGPL-3.0-or-later Apache-2.0
 */
package io.github.jmltoolkit.vcg

import com.github.javaparser.JavaParser
import com.github.javaparser.ParserConfiguration
import com.github.javaparser.ast.body.MethodDeclaration
import io.github.jmltoolkit.smt.Z3
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Assumptions
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.Timeout
import org.junit.jupiter.api.Timeout.ThreadMode

@Timeout(value = 120, threadMode = ThreadMode.SEPARATE_THREAD)
class AdtMatchAndAxiomsTest {
    private fun verify(function: String, ensures: String): VcgResult {
        val src =
            """
            class T {
              /*@ \datatype List { nil(); cons(int head, List tail); $function }; @*/
              //@ ensures $ensures;
              void m(List xs) {}
            }"""
                .trimIndent()
        val cu = JavaParser(ParserConfiguration().setProcessJml(true)).parse(src).result.orElseThrow()
        val md = cu.findAll(MethodDeclaration::class.java).first { it.nameAsString == "m" }
        return Vcg(VcgContext.of(md), VcgOptions(mode = VerificationMode.UNBOUNDED)).verify()
    }

    private fun query(function: String, ensures: String): String = verify(function, ensures).query.toString()

    @Test
    fun lowersMatchToIteWithTestersAndSelectors() {
        val q = query("", "\\match xs { case nil() => 0; case cons(h, t) => 1; } == 0")
        assertTrue(q.contains("((_ is jml_dt_List_nil) xs)"))
        assertTrue(q.contains("jml_dt_List_cons_head"))
    }

    @Test
    fun rejectsNonExhaustiveMatchInVcg() {
        val error =
            org.junit.jupiter.api.Assertions.assertThrows(
                UnsupportedFeatureException::class.java,
            ) {
                verify("", "\\match xs { case nil() => 0; } == 0")
            }
        assertTrue(error.message!!.contains("exhaustive"))
    }

    @Test
    fun groundDatatypeFactIsDischarged() {
        Assumptions.assumeTrue(Z3.z3Installed(), "z3 not installed")
        val result =
            verify(
                "int length(List xs) = \\match xs { case nil() => 0; case cons(h, t) => 1 + length(t); };",
                "length(cons(1, nil())) == 1",
            )
        val answer = SolverTimeouts.runQuery(result)
        for (vc in result.conditions) {
            SolverTimeouts.assertNoSolverErrors(answer, result)
            assertTrue(answer.isSymbol("unsat"), "VC ${vc.id} not proven\n${result.query}")
            answer.consume()
        }
    }

    @Test
    fun recursiveFunctionGetsAQuantifiedAxiom() {
        val q =
            query(
                "int length(List xs) = \\match xs { case nil() => 0; case cons(h, t) => 1 + length(t); };",
                "length(xs) >= 0",
            )
        assertTrue(q.contains("(declare-fun jml_dt_List_length"))
        assertTrue(q.contains("(assert (forall"))
        assertTrue(q.contains("jml_dt_List_length"))
    }
}
