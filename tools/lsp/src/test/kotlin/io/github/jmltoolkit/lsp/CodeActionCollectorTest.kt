/* This file is part of jmltoolkit project - https://github.com/jmltoolkit
 * jmltk is licensed under the Lesser GNU General Public License Version 2 and Apache License
 * SPDX-License-Identifier: LGPL-3.0-or-later Apache-2.0
 */
package io.github.jmltoolkit.lsp

import com.google.common.truth.Truth.assertThat
import org.junit.jupiter.api.Test

class CodeActionCollectorTest {

    @Test
    fun `collect gathers actions for all matching nodes`() {
        val cu = JmlTestSupport.parse(
            """
            class A {
                int size;

                /*@ requires size > 0; @*/
                int getSize() { return size; }
            }
            """.trimIndent()
        )
        val actions = CodeActionCollector(testActions).collect("file:///A.java", cu)
        val titles = actions.mapNotNull { it.left?.title ?: it.right?.title }
        assertThat(titles).contains("Add a behavior keyword")
        assertThat(titles).contains("Add a name to clause or contract")
        assertThat(titles).contains("Add Quantification")
    }

    @Test
    fun `collect ignores nodes with no matching action`() {
        val cu = JmlTestSupport.parse("public class A { }")
        assertThat(CodeActionCollector(testActions).collect("file:///A.java", cu)).isEmpty()
    }

    @Test
    fun `collect with null node returns empty list`() {
        assertThat(CodeActionCollector(testActions).collect("file:///A.java", null)).isEmpty()
    }

    @Test
    fun `createCodeAction filters actions per node`() {
        val cu = JmlTestSupport.parse(
            """
            class A {
                int size;

                /*@ requires size > 0; @*/
                int getSize() { return size; }
            }
            """.trimIndent()
        )
        val type = cu.types.first()
        val actions = CodeActionCollector(testActions).createCodeAction("file:///A.java", type)
        assertThat(actions).isEmpty()
    }

    @Test
    fun `text document edits carry no version`() {
        // A version that does not match the open buffer (e.g. -1) makes
        // version-checking clients reject the edit; null means "any version".
        val cu = JmlTestSupport.parse(
            """
            class A {
                int size;
                int[] a;
                //@ invariant (\forall int i; a[i] > 0);
                //@ invariant (\forall int e : a; e > 0);

                /*@ requires size > 0; @*/
                int getSize() { return size; }
            }
            """.trimIndent()
        )
        val edits = CodeActionCollector(testActions).collect("file:///A.java", cu)
            .mapNotNull { it.right?.edit }
            .flatMap { it.documentChanges.orEmpty() }
            .mapNotNull { it.left }
        assertThat(edits.size).isAtLeast(4)
        assertThat(edits.map { it.textDocument.version }.distinct()).containsExactly(null)
    }
}
