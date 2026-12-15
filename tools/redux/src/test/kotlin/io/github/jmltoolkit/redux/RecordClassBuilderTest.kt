/* This file is part of jmltoolkit project - https://github.com/jmltoolkit
 * jmltk is licensed under the Lesser GNU General Public License Version 2 and Apache License
 * SPDX-License-Identifier: LGPL-3.0-or-later Apache-2.0
 */
package io.github.jmltoolkit.redux

import com.github.javaparser.JavaParser
import com.github.javaparser.ParserConfiguration
import com.github.javaparser.ast.Modifier
import com.github.javaparser.ast.body.ClassOrInterfaceDeclaration
import com.github.javaparser.ast.body.RecordDeclaration
import com.github.javaparser.ast.expr.BinaryExpr
import com.github.javaparser.ast.expr.Expression
import com.github.javaparser.ast.expr.MethodCallExpr
import com.github.javaparser.ast.expr.NameExpr
import com.github.javaparser.ast.jml.body.JmlClassExprDeclaration
import com.github.javaparser.ast.jml.expr.JmlQuantifiedExpr
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test

internal class RecordClassBuilderTest {
    private fun parse(source: String): RecordDeclaration {
        val config = ParserConfiguration()
            .setLanguageLevel(ParserConfiguration.LanguageLevel.JAVA_25)
            .setProcessJml(true)
        val result = JavaParser(config).parse(source)
        result.problems.forEach { System.err.println(it) }
        assertThat(result.isSuccessful).isTrue()
        return result.result.get().findFirst(RecordDeclaration::class.java).orElseThrow()
    }

    @Test
    fun transitiveInvariantUsesCorrectReceiver() {
        val record = parse("record Point(int x, int y) {}")

        val clazz = RecordClassBuilder().apply(record) as ClassOrInterfaceDeclaration

        val eqTrans = clazz.members
            .filterIsInstance<JmlClassExprDeclaration>()
            .single { it.name.orElse(null)?.asString() == "eq_trans" }
        val invariant = eqTrans.invariant as JmlQuantifiedExpr
        assertThat(invariant.expressions).hasSize(2)

        val premise = invariant.expressions[0] as BinaryExpr
        assertThat(callName(premise.left)).isEqualTo("equals")
        assertThat(receiverName(premise.left)).isEqualTo("a")
        assertThat(argumentName(premise.left)).isEqualTo("b")
        assertThat(callName(premise.right)).isEqualTo("equals")
        assertThat(receiverName(premise.right)).isEqualTo("b")
        assertThat(argumentName(premise.right)).isEqualTo("c")

        val conclusion = invariant.expressions[1]
        assertThat(callName(conclusion)).isEqualTo("equals")
        assertThat(receiverName(conclusion)).isEqualTo("a")
        assertThat(argumentName(conclusion)).isEqualTo("c")
        assertThat(clazz.toString()).contains("a.equals(c)")
    }

    @Test
    fun nestedRecordBecomesStaticClass() {
        val record = parse(
            """
            class Outer {
                record Inner(int x) {}
            }
            """
        )

        val clazz = RecordClassBuilder().apply(record) as ClassOrInterfaceDeclaration

        assertThat(clazz.modifiers.map { it.keyword })
            .contains(Modifier.DefaultKeyword.STATIC, Modifier.DefaultKeyword.FINAL)
    }

    @Test
    fun localRecordBecomesStaticClass() {
        val record = parse(
            """
            class Outer {
                void m() {
                    record Local(int x) {}
                }
            }
            """
        )

        val clazz = RecordClassBuilder().apply(record) as ClassOrInterfaceDeclaration

        assertThat(clazz.modifiers.map { it.keyword })
            .contains(Modifier.DefaultKeyword.STATIC, Modifier.DefaultKeyword.FINAL)
    }

    @Test
    fun topLevelRecordIsNotStatic() {
        val record = parse("record Point(int x, int y) {}")

        val clazz = RecordClassBuilder().apply(record) as ClassOrInterfaceDeclaration

        assertThat(clazz.modifiers.map { it.keyword })
            .doesNotContain(Modifier.DefaultKeyword.STATIC)
    }

    private fun callName(expression: Expression): String =
        (expression as MethodCallExpr).nameAsString

    private fun receiverName(expression: Expression): String =
        ((expression as MethodCallExpr).scope.orElse(null) as NameExpr).nameAsString

    private fun argumentName(expression: Expression): String =
        ((expression as MethodCallExpr).arguments.single() as NameExpr).nameAsString
}
