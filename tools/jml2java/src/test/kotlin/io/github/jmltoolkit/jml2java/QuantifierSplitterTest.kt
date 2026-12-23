/* This file is part of jmltoolkit project - https://github.com/jmltoolkit
 * jmltk is licensed under the Lesser GNU General Public License Version 2 and Apache License
 * SPDX-License-Identifier: LGPL-3.0-or-later Apache-2.0
 */
package io.github.jmltoolkit.jml2java

import com.github.javaparser.StaticJavaParser
import com.github.javaparser.ast.jml.expr.JmlQuantifiedExpr
import com.google.common.truth.Truth.assertThat
import org.junit.jupiter.api.Test

class QuantifierSplitterTest {
    @Test
    fun `three-expression bounded form uses the middle expression as upper bound`() {
        val n = StaticJavaParser.parseJmlExpression("(\\forall int i; 0; n; i < n)") as JmlQuantifiedExpr
        assertThat(QuantifierSplitter.getLowerBound(n).toString()).isEqualTo("0")
        assertThat(QuantifierSplitter.getUpperBound(n).toString()).isEqualTo("n")
    }
}
