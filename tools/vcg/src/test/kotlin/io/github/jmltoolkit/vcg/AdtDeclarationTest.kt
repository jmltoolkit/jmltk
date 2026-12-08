/* This file is part of jmltoolkit project - https://github.com/jmltoolkit
 * jmltk is licensed under the Lesser GNU General Public License Version 2 and Apache License
 * SPDX-License-Identifier: LGPL-3.0-or-later Apache-2.0
 */
package io.github.jmltoolkit.vcg

import com.github.javaparser.JavaParser
import com.github.javaparser.ParserConfiguration
import com.github.javaparser.ast.body.MethodDeclaration
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class AdtDeclarationTest {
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
    fun floatingPointDatatypeComponentsUseIeee754Sorts() {
        // `float`/`double` components (scalar and array) map to FP32/FP64 in both
        // modes instead of being rejected. Datatype terms are compared with SMT-LIB
        // `=` (bitwise on FP), which is the documented residual limit: a datatype
        // component does not get `fp.eq` semantics. The array component is checked
        // for its declared sort only: the datatype array sort uses the `Int` index
        // (independent of the verification mode), so mixing it with a Java array
        // parameter would be ill-sorted in BOUNDED mode.
        val q =
            query(
                """
                class T {
                  /*@ \datatype Sample {
                        sample(double value, float weight);
                        double value(Sample s);
                      };
                      \datatype Boxed { boxed(double[] xs); };
                      @*/
                  //@ requires true;
                  //@ ensures value(sample(2.5, 1.5f)) == 2.5;
                  void m(Sample s) {}
                }"""
                    .trimIndent()
            )
        assertTrue(q.contains("(_ FloatingPoint 11 53)"), q)
        assertTrue(q.contains("(_ FloatingPoint 8 24)"), q)
        assertTrue(q.contains("jml_dt_Sample_sample_value"), q)
        assertTrue(q.contains("(Array Int (_ FloatingPoint 11 53))"), q)
    }
}
