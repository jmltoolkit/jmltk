/* This file is part of jmltoolkit project - https://github.com/jmltoolkit
 * jmltk is licensed under the Lesser GNU General Public License Version 2 and Apache License
 * SPDX-License-Identifier: LGPL-3.0-or-later Apache-2.0
 */
package io.github.jmltoolkit.jmlstub

import com.github.javaparser.JavaParser
import com.github.javaparser.ParserConfiguration
import com.github.javaparser.ast.CompilationUnit
import com.github.javaparser.ast.body.ClassOrInterfaceDeclaration
import com.github.javaparser.ast.body.MethodDeclaration
import com.github.javaparser.ast.jml.clauses.JmlClauseKeyword
import com.github.javaparser.ast.jml.clauses.JmlContract
import com.github.javaparser.ast.jml.clauses.JmlSimpleExprClause
import com.google.common.truth.Truth.assertThat
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrowsExactly

/**
 * Tests for [JmlStubCombiner] merging policy.
 */
class JmlStubCombinerTest {
    private val combiner = JmlStubCombiner()

    @Test
    fun `merge adds methods and contracts from both units and unions imports`() {
        val first = parseWithJml(
            """
            package com.example;
            import java.util.List;
            public class A {
                public void m() {}
            }
            """.trimIndent()
        )
        val second = parseWithJml(
            """
            package com.example;
            import java.util.Map;
            public class A {
                /*@ ensures true; @*/
                public void n() {}
            }
            """.trimIndent()
        )

        val merged = combiner.combine(listOf(first, second))

        assertThat(merged.types()).hasSize(1)
        val type = merged.types().single() as ClassOrInterfaceDeclaration
        assertThat(type.nameAsString).isEqualTo("A")
        assertThat(type.methods.map { it.nameAsString }).containsExactly("m", "n").inOrder()

        val n = type.methods.single { it.nameAsString == "n" }
        val clauses = n.findAll(JmlSimpleExprClause::class.java)
        assertThat(clauses.map { it.kind.value }).contains(JmlClauseKeyword.ENSURES)
        assertThat(n.findAll(JmlContract::class.java)).hasSize(1)

        val imports = merged.imports.map { it.nameAsString }
        assertThat(imports).contains("java.util.List")
        assertThat(imports).contains("java.util.Map")
        assertThat(imports).hasSize(2)
    }

    @Test
    fun `merge deduplicates signatures first declaration wins and merges latest contracts`() {
        val first = parseWithJml(
            """
            public class A {
                /*@ requires true; @*/
                public void m(int x) {}
            }
            """.trimIndent()
        )
        val second = parseWithJml(
            """
            public class A {
                /*@ ensures true; @*/
                public void m(int x) {}
            }
            """.trimIndent()
        )

        val merged = combiner.combine(listOf(first, second))
        val type = merged.types().single() as ClassOrInterfaceDeclaration
        assertThat(type.methods).hasSize(1)
        val m = type.methods.single()
        val kinds = m.findAll(JmlSimpleExprClause::class.java).map { it.kind.value }
        assertThat(kinds).contains(JmlClauseKeyword.REQUIRES)
        assertThat(kinds).contains(JmlClauseKeyword.ENSURES)
    }

    @Test
    fun `merge clones members without parent aliasing and is deterministic`() {
        val first = parseWithJml("public class A { public void m() {} }")
        val second = parseWithJml("public class A { public void n() {} }")
        val originalM = first.findFirst(MethodDeclaration::class.java).orElseThrow()
        val originalParent = originalM.parentNode.orElseThrow()

        val merged = combiner.combine(listOf(first, second))
        val mergedM = merged.findFirst(MethodDeclaration::class.java) { it.nameAsString == "m" }.orElseThrow()

        assertThat(mergedM).isNotSameInstanceAs(originalM)
        assertThat(mergedM.parentNode.orElseThrow()).isNotSameInstanceAs(originalParent)
        assertThat(combiner.combine(listOf(first, second)).toString())
            .isEqualTo(merged.toString())
        assertThat((first.types().single() as ClassOrInterfaceDeclaration).methods).hasSize(1)
    }

    @Test
    fun `empty input is rejected`() {
        assertThrowsExactly<IllegalArgumentException> {
            combiner.combine(emptyList<CompilationUnit>())
        }
    }

    private fun parseWithJml(source: String): CompilationUnit {
        val parserConfig = ParserConfiguration()
        parserConfig.setProcessJml(true)
        return JavaParser(parserConfig).parse(source).result.orElseThrow()
    }
}
