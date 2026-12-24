/* This file is part of jmltoolkit project - https://github.com/jmltoolkit
 * jmltk is licensed under the Lesser GNU General Public License Version 2 and Apache License
 * SPDX-License-Identifier: LGPL-3.0-or-later Apache-2.0
 */
package io.github.jmltoolkit.lsp

import com.github.javaparser.ast.jml.expr.JmlQuantifiedExpr
import com.google.common.truth.Truth.assertThat
import io.github.jmltoolkit.lsp.actions.AddBoundary
import org.eclipse.lsp4j.CodeAction
import org.eclipse.lsp4j.Command
import org.eclipse.lsp4j.Range
import org.eclipse.lsp4j.jsonrpc.messages.Either
import org.junit.jupiter.api.Test

/**
 * The "Add boundary" quick-fix inserts the array-length guard of the classic
 * quantifier form before the body expression:
 * `(\forall int i; a[i] > 0)` becomes `(\forall int i; 0 <= i && i < a.length; a[i] > 0)`.
 */
class AddBoundaryTest {
    private val unguarded = """
        class T {
            int[] a;
            //@ invariant (\forall int i; a[i] > 0);
        }
    """.trimIndent()

    private fun quantifier(code: String): JmlQuantifiedExpr =
        JmlTestSupport.parse(code).findAll(JmlQuantifiedExpr::class.java).single()

    private fun boundary(code: String): Either<Command, CodeAction>? =
        AddBoundary().createCodeAction("file:///A.java", quantifier(code))

    @Test
    fun `inserts the array length guard`() {
        val action = boundary(unguarded)!!.right!!
        val edit = action.edit.documentChanges.single().left.edits.single().left!!
        assertThat(edit.newText).isEqualTo("0 <= i && i < a.length; ")
        assertThat(action.edit.documentChanges.single().left.textDocument.version).isNull()
        val start = quantifier(unguarded).expressions.first().begin.get().asPosition
        assertThat(edit.range).isEqualTo(Range(start, start))
    }

    @Test
    fun `offers nothing without an array access`() {
        assertThat(
            boundary(
                """
                class T {
                    //@ invariant (\forall int i; i > 0);
                }
                """.trimIndent()
            )
        ).isNull()
    }

    @Test
    fun `combines guards for multiple arrays without duplicates`() {
        val action = boundary(
            """
            class T {
                int[] a;
                int[] b;
                //@ invariant (\forall int i; a[i] > 0 && b[i] > 0 && a[i] < 10);
            }
            """.trimIndent()
        )!!.right!!
        val edit = action.edit.documentChanges.single().left.edits.single().left!!
        assertThat(edit.newText).isEqualTo("0 <= i && i < a.length && i < b.length; ")
    }

    @Test
    fun `ignores accesses shadowed by a nested quantifier`() {
        val code = """
            class T {
                int[] a;
                int[] b;
                //@ invariant (\forall int i; (\forall int i; a[i] > 0) && b[i] > 0);
            }
        """.trimIndent()
        val cus = JmlTestSupport.parse(code)
        val quantifiers = cus.findAll(JmlQuantifiedExpr::class.java)
        val actions = quantifiers.map { AddBoundary().createCodeAction("file:///A.java", it) }
        assertThat(actions).hasSize(2)
        val outer = actions.first { it!!.right!!.title == "Add boundary" && it.right!!.edit.documentChanges.single().left.edits.single().left!!.newText.contains("b.length") }
        assertThat(outer!!.right!!.edit.documentChanges.single().left.edits.single().left!!.newText)
            .isEqualTo("0 <= i && i < b.length; ")
        val inner = actions.first { it!!.right!!.edit.documentChanges.single().left.edits.single().left!!.newText.contains("a.length") }
        assertThat(inner!!.right!!.edit.documentChanges.single().left.edits.single().left!!.newText)
            .isEqualTo("0 <= i && i < a.length; ")
    }

    @Test
    fun `offers nothing when a guard is already present`() {
        assertThat(
            boundary(
                """
                class T {
                    int[] a;
                    int n;
                    //@ invariant (\exists int i; 0 <= i && i < n; a[i] > 0);
                }
                """.trimIndent()
            )
        ).isNull()
    }
}
