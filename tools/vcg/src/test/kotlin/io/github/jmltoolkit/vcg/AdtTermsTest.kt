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

class AdtTermsTest {
    private fun query(ensures: String): String {
        val src =
            """
            class T {
              /*@ \datatype List { nil(); cons(int head, List tail); int length(List xs); }; @*/
              //@ ensures $ensures;
              void m(List xs) {}
            }"""
                .trimIndent()
        val cu = JavaParser(ParserConfiguration().setProcessJml(true)).parse(src).result.orElseThrow()
        val md = cu.findAll(MethodDeclaration::class.java).first { it.nameAsString == "m" }
        return Vcg(VcgContext.of(md), VcgOptions(mode = VerificationMode.UNBOUNDED)).verify().query.toString()
    }

    @Test
    fun translatesConstructorSelectorAndFunction() {
        val q = query("length(cons(1, nil())) == 1")
        assertTrue(q.contains("(jml_dt_List_length (jml_dt_List_cons 1 jml_dt_List_nil))"))
        val s = query("cons.head(cons(1, nil())) == 1")
        assertTrue(s.contains("(jml_dt_List_cons_head (jml_dt_List_cons 1 jml_dt_List_nil))"))
    }
}
