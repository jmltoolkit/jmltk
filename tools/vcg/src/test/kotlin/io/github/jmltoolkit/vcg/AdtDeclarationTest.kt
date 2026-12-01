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
}
