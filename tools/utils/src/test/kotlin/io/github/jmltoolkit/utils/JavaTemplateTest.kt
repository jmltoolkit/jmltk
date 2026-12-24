/* This file is part of jmltoolkit project - https://github.com/jmltoolkit
 * jmltk is licensed under the Lesser GNU General Public License Version 2 and Apache License
 * SPDX-License-Identifier: LGPL-3.0-or-later Apache-2.0
 */
package io.github.jmltoolkit.utils

import com.github.javaparser.StaticJavaParser
import com.github.javaparser.ast.Node
import com.github.javaparser.ast.expr.MethodCallExpr
import com.github.javaparser.ast.expr.NameExpr
import com.github.javaparser.ast.expr.SimpleName
import com.github.javaparser.ast.stmt.ExpressionStmt
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test

internal class JavaTemplateTest {
    @Test
    fun `replacing direct children does not cause concurrent modification`() {
        val template = JavaTemplate.fromBlock("{ a(); b(); }")
        val factory = object : JavaTemplate.SubstitutionFactory {
            override fun replacable(node: Node): Boolean = when {
                node is ExpressionStmt ->
                    node.expression is MethodCallExpr &&
                    (node.expression as MethodCallExpr).nameAsString in setOf("a", "b")

                node is SimpleName -> node.asString() == "placeholder"

                else -> false
            }

            override fun substitutionOf(node: Node): Node? = when {
                node is ExpressionStmt -> {
                    val name = (node.expression as MethodCallExpr).nameAsString
                    val replacement = if (name == "a") "x" else "y"
                    StaticJavaParser.parseStatement("$replacement(placeholder);")
                }

                node is SimpleName -> {
                    node.setIdentifier("substituted")
                    node
                }

                else -> null
            }
        }

        val instantiated = template.instantiate(factory)

        assertThat(instantiated.findAll(MethodCallExpr::class.java).map { it.nameAsString })
            .containsExactly("x", "y")
        assertThat(instantiated.findAll(NameExpr::class.java).map { it.nameAsString })
            .containsExactly("substituted", "substituted")
    }

    @Test
    fun `identifier substitution leaves missing keys unchanged`() {
        val template = JavaTemplate.fromBlock("{ a(); }")
        val substitution = JavaTemplate.IdentifierSubstitution(mapOf("other" to "x"))

        val instantiated = template.instantiate(substitution)

        assertThat(instantiated.findAll(MethodCallExpr::class.java).map { it.nameAsString })
            .containsExactly("a")
    }

    @Test
    fun `identifier substitution copies the constructor map`() {
        val map = mutableMapOf("a" to "b")
        val substitution = JavaTemplate.IdentifierSubstitution(map)
        map["a"] = "changed"

        val instantiated = JavaTemplate.fromBlock("{ a(); }").instantiate(substitution)

        assertThat(instantiated.findAll(MethodCallExpr::class.java).map { it.nameAsString })
            .containsExactly("b")
    }

    @Test
    fun `identifier substitution supports adding mappings`() {
        val substitution = JavaTemplate.IdentifierSubstitution()
        substitution.add("a", "renamed")

        val instantiated = JavaTemplate.fromBlock("{ a(); }").instantiate(substitution)

        assertThat(instantiated.findAll(MethodCallExpr::class.java).map { it.nameAsString })
            .containsExactly("renamed")
    }

    @Test
    fun `substitution factory returning null leaves the node unchanged`() {
        val template = JavaTemplate.fromBlock("{ a(); }")
        val factory = object : JavaTemplate.SubstitutionFactory {
            override fun replacable(node: Node): Boolean = node is SimpleName && node.asString() == "a"

            override fun substitutionOf(node: Node): Node? = null
        }

        val instantiated = template.instantiate(factory)

        assertThat(instantiated.findAll(MethodCallExpr::class.java).map { it.nameAsString })
            .containsExactly("a")
    }

    @Test
    fun `from factories parse non-null source`() {
        assertThat(JavaTemplate.fromBlock("{ a(); }").instantiate(JavaTemplate.IdentifierSubstitution())).isNotNull()
        assertThat(JavaTemplate.fromStatement("a();").instantiate(JavaTemplate.IdentifierSubstitution())).isNotNull()
        assertThat(JavaTemplate.fromType("class A {}").instantiate(JavaTemplate.IdentifierSubstitution())).isNotNull()
        assertThat(JavaTemplate.fromBodyDecl("int a;").instantiate(JavaTemplate.IdentifierSubstitution())).isNotNull()
    }
}
