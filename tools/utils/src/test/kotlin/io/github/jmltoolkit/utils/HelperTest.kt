/* This file is part of jmltoolkit project - https://github.com/jmltoolkit
 * jmltk is licensed under the Lesser GNU General Public License Version 2 and Apache License
 * SPDX-License-Identifier: LGPL-3.0-or-later Apache-2.0
 */
package io.github.jmltoolkit.utils

import com.github.javaparser.StaticJavaParser
import com.github.javaparser.ast.comments.LineComment
import com.github.javaparser.ast.expr.BinaryExpr
import com.github.javaparser.ast.expr.LambdaExpr
import com.github.javaparser.ast.expr.MethodCallExpr
import com.github.javaparser.ast.expr.NameExpr
import com.github.javaparser.ast.stmt.BlockStmt
import com.github.javaparser.ast.stmt.ExpressionStmt
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.Timeout

internal class HelperTest {
    @Test
    fun findAndApplyReplacesNestedTargetsInCompilationUnit() {
        val cu = StaticJavaParser.parse(
            """
            class A {
                int f() {
                    return old + old;
                }
            }
            """
        )
        var applications = 0

        val result = Helper.findAndApply(NameExpr::class.java, cu) { expression ->
            if (expression.nameAsString == "old") {
                applications++
                NameExpr("new")
            } else {
                expression
            }
        }

        assertThat(result).isSameAs(cu)
        assertThat(applications).isEqualTo(2)
        assertThat(cu.findAll(NameExpr::class.java).map { it.nameAsString })
            .containsExactly("new", "new")
    }

    @Test
    fun findAndApplyHandlesNestedMatches() {
        val cu = StaticJavaParser.parse(
            """
            class A {
                int f() {
                    return foo(bar(1));
                }
            }
            """
        )
        val visited = mutableListOf<String>()

        Helper.findAndApply(MethodCallExpr::class.java, cu) { expression ->
            visited += expression.nameAsString
            expression.setName("${expression.nameAsString}2")
            expression
        }

        assertThat(visited).containsExactlyInAnyOrder("foo", "bar")
        assertThat(cu.toString()).contains("foo2(bar2(1))")
    }

    @Test
    fun findAndApplyReturnsDirectResultWhenRootMatches() {
        val root = NameExpr("old")

        val result = Helper.findAndApply(NameExpr::class.java, root) { NameExpr("new") }

        assertThat((result as NameExpr).nameAsString).isEqualTo("new")
    }

    @Test
    fun `root match still visits descendants`() {
        val cu = StaticJavaParser.parse("class A { void m() { Runnable r = () -> { Runnable s = () -> {}; }; } }")
        val outerLambda = cu.findFirst(LambdaExpr::class.java).get()
        var seen = 0
        val result = Helper.findAndApply(LambdaExpr::class.java, outerLambda) {
            seen++
            it
        }
        assertThat(result).isSameAs(outerLambda)
        assertThat(seen).isEqualTo(2)
    }

    @Test
    fun `replacement children are visited and detached replacement is not re-wrapped`() {
        val cu = StaticJavaParser.parse("class A { void m() { int b = a; } }")
        val wrapped = Helper.findAndApply(NameExpr::class.java, cu) { n ->
            if (n.nameAsString == "a") NameExpr("b") else n
        }
        assertThat(wrapped.findAll(NameExpr::class.java).map { it.nameAsString }).containsExactly("b")
    }

    @Test
    fun `children of a detached replacement are traversed`() {
        val cu = StaticJavaParser.parse("class A { void m() { int x = a; } }")
        val seen = mutableListOf<String>()

        Helper.findAndApply(NameExpr::class.java, cu) { n ->
            seen += n.nameAsString
            if (n.nameAsString == "a") {
                BinaryExpr(NameExpr("b"), NameExpr("c"), BinaryExpr.Operator.PLUS)
            } else {
                n
            }
        }

        assertThat(seen).containsExactly("a", "b", "c")
        assertThat(cu.findAll(NameExpr::class.java).map { it.nameAsString }).containsExactly("b", "c")
    }

    @Test
    @Timeout(5)
    fun `replacement containing the visited node does not create a cycle`() {
        val cu = StaticJavaParser.parse("class A { void m() { int a = 1; } }")
        val stmt = cu.findAll(ExpressionStmt::class.java).single()
        var calls = 0

        Helper.findAndApply(ExpressionStmt::class.java, cu) { n ->
            calls++
            if (n === stmt) {
                BlockStmt().apply { addStatement(n) }
            } else {
                n
            }
        }

        assertThat(calls).isEqualTo(1)
        assertThat(stmt.parentNode).isPresent
    }

    @Test
    fun `failed replacement leaves the original subtree unchanged`() {
        val cu = StaticJavaParser.parse("class A { }")
        val orphan = LineComment("// orphan")
        cu.addOrphanComment(orphan)
        val replacement = LineComment("// replacement")

        val result = Helper.findAndApply(LineComment::class.java, cu) { replacement }

        assertThat(result).isSameAs(cu)
        assertThat(cu.orphanComments).containsExactly(orphan)
        assertThat(cu.orphanComments).doesNotContain(replacement)
        assertThat(orphan.parentNode).contains(cu)
        assertThat(replacement.parentNode).isEmpty()
    }
}
