/* This file is part of jmltoolkit project - https://github.com/jmltoolkit
 * jmltk is licensed under the Lesser GNU General Public License Version 2 and Apache License
 * SPDX-License-Identifier: LGPL-3.0-or-later Apache-2.0
 */
package io.github.jmltoolkit.vcg

import com.github.javaparser.JavaParser
import com.github.javaparser.ParserConfiguration
import com.github.javaparser.ast.body.MethodDeclaration
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class AdtDeclarationTest {
    private fun method(src: String): MethodDeclaration {
        val cu = JavaParser(ParserConfiguration().setProcessJml(true)).parse(src).result.orElseThrow()
        return cu.findAll(MethodDeclaration::class.java).first { it.nameAsString == "m" }
    }

    private fun query(src: String): String {
        val cu = JavaParser(ParserConfiguration().setProcessJml(true)).parse(src).result.orElseThrow()
        val md = cu.findAll(MethodDeclaration::class.java).first { it.nameAsString == "m" }
        return Vcg(VcgContext.of(md), VcgOptions()).verify().query.toString()
    }

    @Test
    fun declaresDatatypeSort() {
        val q =
            query(
                """
                class T {
                  /*@ \datatype List { nil(); cons(int head, List tail); }; @*/
                  //@ ensures true;
                  void m(List xs) {}
                }"""
                    .trimIndent()
            )
        assertTrue(q.contains("(declare-datatypes"))
        assertTrue(q.contains("jml_dt_List_nil"))
        assertTrue(q.contains("jml_dt_List_cons_head"))
    }

    @Test
    fun parametricDatatypeUsesItsDeclaredSort() {
        val q =
            query(
                """
                class T {
                  /*@ \datatype List<A> { nil(); cons(A head, List<A> tail); }; @*/
                  //@ ensures true;
                  void m(List<Integer> xs) {}
                }"""
                    .trimIndent()
            )
        assertTrue(q.contains("(declare-const xs (jml_dt_List jml_sort_A))"), q)
    }

    @Test
    fun rejectsFloatDoubleDatatypeComponents() {
        // `DatatypeEncoder.sortOf` used to map a component's `float`/`double`
        // (including arrays) to a REAL/FP sort that the arithmetic translators do
        // not implement. Such components must be rejected before the datatype sort
        // is declared, pointing at the offending component type.
        val cases =
            listOf(
                listOf(
                    "float constructor component",
                    "/*@ \\datatype Sample { value(float f); }; @*/",
                    "constructor value component f"
                ),
                listOf(
                    "double array constructor component",
                    "/*@ \\datatype Sample { value(double[] xs); }; @*/",
                    "constructor value component xs"
                ),
                listOf(
                    "double function result",
                    "/*@ \\datatype Sample { empty(); double size(); }; @*/",
                    "function size result"
                ),
                listOf(
                    "float function parameter",
                    "/*@ \\datatype Sample { empty(); int size(float scale); }; @*/",
                    "function size parameter scale"
                ),
            )
        for ((name, declaration, detail) in cases) {
            for (options in listOf(VcgOptions(), VcgOptions(mode = VerificationMode.UNBOUNDED))) {
                val md =
                    method(
                        """
                        class T {
                          $declaration
                          //@ ensures true;
                          void m() {}
                        }
""".trimIndent()
                    )
                val ex =
                    assertThrows(
                        UnsupportedFeatureException::class.java,
                        { Vcg(VcgContext.of(md), options).verify() },
                        name
                    )
                assertTrue(ex.message!!.contains("\\datatype Sample"), "$name: ${ex.message}")
                assertTrue(ex.message!!.contains("float/double types"), "$name: ${ex.message}")
                assertTrue(ex.message!!.contains(detail), "$name: missing detail '$detail': ${ex.message}")
                assertNotNull(ex.range, "$name: diagnostic must carry the source range: ${ex.message}")
                assertEquals(2, ex.range?.begin?.line, "$name: diagnostic must point at the component: ${ex.message}")
            }
        }
    }
}
