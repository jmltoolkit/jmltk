/* This file is part of jmltoolkit project - https://github.com/jmltoolkit
 * jmltk is licensed under the Lesser GNU General Public License Version 2 and Apache License
 * SPDX-License-Identifier: LGPL-3.0-or-later Apache-2.0
 */
package io.github.jmltoolkit.utils

import com.github.javaparser.StaticJavaParser
import com.github.javaparser.ast.expr.MethodCallExpr
import com.github.javaparser.ast.expr.NameExpr
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test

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
}
