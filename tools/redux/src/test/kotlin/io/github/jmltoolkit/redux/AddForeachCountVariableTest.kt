/* This file is part of jmltoolkit project - https://github.com/jmltoolkit
 * jmltk is licensed under the Lesser GNU General Public License Version 2 and Apache License
 * SPDX-License-Identifier: LGPL-3.0-or-later Apache-2.0
 */
package io.github.jmltoolkit.redux

import com.github.javaparser.JavaParser
import com.github.javaparser.ParserConfiguration
import com.github.javaparser.ast.CompilationUnit
import com.github.javaparser.ast.expr.IntegerLiteralExpr
import com.github.javaparser.ast.expr.NameExpr
import com.github.javaparser.ast.expr.UnaryExpr
import com.github.javaparser.ast.expr.VariableDeclarationExpr
import com.github.javaparser.ast.jml.stmt.JmlGhostStmt
import com.github.javaparser.ast.stmt.BlockStmt
import com.github.javaparser.ast.stmt.ExpressionStmt
import com.github.javaparser.ast.stmt.ForEachStmt
import com.github.javaparser.ast.stmt.IfStmt
import com.github.javaparser.ast.stmt.TryStmt
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.Timeout

// Hang-guard for the foreach-count transform (a prior version looped forever).
// A genuine hang must still fail fast, but 5s was exceeded on loaded
// macos-26-intel CI runners by first-load class loading and JaCoCo
// instrumentation alone; 60s keeps that margin while staying well below the
// suite-wide 8-minute method budget.
@Timeout(60)
internal class AddForeachCountVariableTest {
    private fun parse(source: String): CompilationUnit {
        val config = ParserConfiguration()
            .setLanguageLevel(ParserConfiguration.LanguageLevel.JAVA_25)
            .setProcessJml(true)
        val result = JavaParser(config).parse(source)
        result.problems.forEach { System.err.println(it) }
        assertThat(result.isSuccessful).isTrue()
        return result.result.get()
    }

    @Test
    fun transformsCompilationUnitOnceAndReparses() {
        val cu = parse(
            """
            class A {
                void use(int x) { }
                void m(int[] xs) {
                    for (int x : xs) {
                        use(x);
                    }
                }
            }
            """
        )
        val result = AddForeachCountVariable().apply(cu)

        assertThat(result).isSameAs(cu)
        assertThat(cu.findAll(ForEachStmt::class.java)).hasSize(1)
        val ghost = cu.findAll(JmlGhostStmt::class.java).single()
        val declaration = ghost.statement.asExpressionStmt().expression as VariableDeclarationExpr
        val declarator = declaration.variables.single()
        assertThat(declarator.nameAsString).isEqualTo("\\count")
        assertThat(declarator.initializer.orElseThrow()).isInstanceOf(IntegerLiteralExpr::class.java)
        assertThat((declarator.initializer.orElseThrow() as IntegerLiteralExpr).asNumber()).isEqualTo(0)

        val loop = cu.findAll(ForEachStmt::class.java).single()
        val wrapper = loop.parentNode.orElseThrow() as BlockStmt
        assertThat(wrapper.statements).hasSize(2)
        assertThat(wrapper.statements[0]).isInstanceOf(JmlGhostStmt::class.java)
        assertThat(wrapper.statements[1]).isSameAs(loop)

        val reparsed = parse(cu.toString())
        assertThat(reparsed.findAll(ForEachStmt::class.java)).hasSize(1)
        assertThat(reparsed.findAll(JmlGhostStmt::class.java)).hasSize(1)
    }

    @Test
    fun applyDirectlyToForeachReturnsWrappingBlock() {
        val cu = parse(
            """
            class A {
                void use(int x) { }
                void m(int[] xs) {
                    for (int x : xs) {
                        use(x);
                    }
                }
            }
            """
        )
        val loop = cu.findAll(ForEachStmt::class.java).single()

        val result = AddForeachCountVariable().apply(loop)

        assertThat(result).isInstanceOf(BlockStmt::class.java)
        val block = result as BlockStmt
        assertThat(block.statements[0]).isInstanceOf(JmlGhostStmt::class.java)
        assertThat(block.statements[1]).isInstanceOf(ForEachStmt::class.java)
        val wrapper = cu.findAll(ForEachStmt::class.java).single().parentNode.orElseThrow() as BlockStmt
        assertThat(wrapper).isSameAs(block)
        assertThat(cu.findAll(JmlGhostStmt::class.java)).hasSize(1)
    }

    @Test
    fun incrementsAfterBodyInFinallyForBlockBodyAndContinue() {
        val cu = parse(
            """
            class A {
                void use(int x) { }
                void m(int[] xs) {
                    for (int x : xs) {
                        if (x == 0) {
                            continue;
                        }
                        use(x);
                    }
                }
            }
            """
        )
        AddForeachCountVariable().apply(cu)

        val loop = cu.findAll(ForEachStmt::class.java).single()
        val body = loop.body as BlockStmt
        val tryStmt = body.statements.single() as TryStmt
        val tryBlock = tryStmt.tryBlock
        assertThat(tryBlock.statements).hasSize(2)
        assertThat(tryBlock.statements[0]).isInstanceOf(IfStmt::class.java)
        assertThat(tryBlock.statements[1]).isInstanceOf(ExpressionStmt::class.java)
        val tryStatement = tryBlock.statements[0] as IfStmt
        assertThat(tryStatement.thenStmt.asBlockStmt().statements.single().isContinueStmt).isTrue()

        val increment = tryStmt.finallyBlock.orElseThrow().statements.single().asExpressionStmt().expression as UnaryExpr
        assertThat(increment.operator).isEqualTo(UnaryExpr.Operator.PREFIX_INCREMENT)
        assertThat((increment.expression as NameExpr).nameAsString).isEqualTo("\\count")
        assertThat(parse(cu.toString()).findAll(ForEachStmt::class.java)).hasSize(1)
    }

    @Test
    fun wrapsNonBlockBodyWithTryFinally() {
        val cu = parse(
            """
            class A {
                void use(int x) { }
                void m(int[] xs) {
                    for (int x : xs)
                        if (x > 0)
                            use(x);
                }
            }
            """
        )
        AddForeachCountVariable().apply(cu)

        val loop = cu.findAll(ForEachStmt::class.java).single()
        val body = loop.body as BlockStmt
        val tryStmt = body.statements.single() as TryStmt
        assertThat(tryStmt.tryBlock.statements.single()).isInstanceOf(IfStmt::class.java)
        val increment = tryStmt.finallyBlock.orElseThrow().statements.single().asExpressionStmt().expression as UnaryExpr
        assertThat((increment.expression as NameExpr).nameAsString).isEqualTo("\\count")
        assertThat(parse(cu.toString()).findAll(ForEachStmt::class.java)).hasSize(1)
    }
}
