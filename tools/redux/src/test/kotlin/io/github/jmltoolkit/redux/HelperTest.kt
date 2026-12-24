/* This file is part of jmltoolkit project - https://github.com/jmltoolkit
 * jmltk is licensed under the Lesser GNU General Public License Version 2 and Apache License
 * SPDX-License-Identifier: LGPL-3.0-or-later Apache-2.0
 */
package io.github.jmltoolkit.redux

import com.github.javaparser.ast.body.ClassOrInterfaceDeclaration
import com.github.javaparser.ast.body.MethodDeclaration
import com.github.javaparser.ast.expr.StringLiteralExpr
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test

internal class HelperTest {
    @Test
    fun attachContractParsesAndAddsContract() {
        val method = MethodDeclaration()
        method.setName("m")
        method.setType("void")

        attachContract(method, "requires true; ensures true;")

        assertThat(method.contracts).hasSize(1)
        assertThat(method.contracts.single().clauses).hasSize(2)
    }

    @Test
    fun attachContractIgnoresNull() {
        val method = MethodDeclaration()
        attachContract(method, null)
        assertThat(method.contracts).isEmpty()
    }

    @Test
    fun addGeneratedAddsQualifiedAnnotation() {
        val clazz = ClassOrInterfaceDeclaration()

        addGenerated(clazz, "Example")

        assertThat(clazz.annotations).hasSize(1)
        val annotation = clazz.annotations.single()
        assertThat(annotation.nameAsString).isEqualTo("javax.annotation.processing.Generated")
        assertThat((annotation.asSingleMemberAnnotationExpr().memberValue as StringLiteralExpr).asString()).isEqualTo("Example")
    }
}
