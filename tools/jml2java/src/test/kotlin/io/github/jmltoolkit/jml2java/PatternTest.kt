/* This file is part of jmltoolkit project - https://github.com/jmltoolkit
 * jmltk is licensed under the Lesser GNU General Public License Version 2 and Apache License
 * SPDX-License-Identifier: LGPL-3.0-or-later Apache-2.0
 */
package io.github.jmltoolkit.jml2java

import com.github.javaparser.StaticJavaParser
import com.github.javaparser.ast.expr.NameExpr
import com.github.javaparser.ast.stmt.ExpressionStmt
import com.github.javaparser.ast.stmt.IfStmt
import com.google.common.truth.Truth
import io.github.jmltoolkit.utils.Pattern
import org.junit.jupiter.api.Test

/**
 * @author Alexander Weigl
 * @version 1 (11.10.22)
 */
internal class PatternTest {
    @Test
    fun matchIf() {
        val cond = NameExpr("_")
        val then = ExpressionStmt()
        val other = ExpressionStmt()
        val ifPattern = Pattern(IfStmt(cond, then, other))
        ifPattern.addPlaceholder(cond, "c")
        ifPattern.addPlaceholder(then, "t")
        ifPattern.addPlaceholder(other, "o")

        val candidate = StaticJavaParser.parseStatement("if(a<b+1) print(a); else print(b);")
        val result = ifPattern.match(candidate)
        Truth.assertThat(result).isNotNull()
        Truth.assertThat(result!!["c"].toString()).isEqualTo("a < b + 1")
        Truth.assertThat(result["t"].toString()).contains("print(a)")
        Truth.assertThat(result["o"].toString()).contains("print(b)")
        Truth.assertThat(ifPattern.match(StaticJavaParser.parseStatement("while (a < b) ;"))).isNull()
    }
}
