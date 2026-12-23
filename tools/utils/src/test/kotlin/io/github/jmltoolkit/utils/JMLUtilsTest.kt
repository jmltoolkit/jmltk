/* This file is part of jmltoolkit project - https://github.com/jmltoolkit
 * jmltk is licensed under the Lesser GNU General Public License Version 2 and Apache License
 * SPDX-License-Identifier: LGPL-3.0-or-later Apache-2.0
 */
package io.github.jmltoolkit.utils

import com.github.javaparser.JavaParser
import com.github.javaparser.ParserConfiguration
import com.github.javaparser.StaticJavaParser
import com.github.javaparser.ast.Modifier
import com.github.javaparser.ast.NodeList
import com.github.javaparser.ast.body.MethodDeclaration
import com.github.javaparser.ast.body.VariableDeclarator
import com.github.javaparser.ast.expr.BinaryExpr
import com.github.javaparser.ast.expr.BooleanLiteralExpr
import com.github.javaparser.ast.expr.Expression
import com.github.javaparser.ast.expr.NameExpr
import com.github.javaparser.ast.expr.SimpleName
import com.github.javaparser.ast.jml.clauses.JmlClause
import com.github.javaparser.ast.jml.clauses.JmlClauseKeyword
import com.github.javaparser.ast.jml.clauses.JmlContract
import com.github.javaparser.ast.jml.clauses.JmlContractBehavior
import com.github.javaparser.ast.jml.clauses.JmlBehaviorKeyword
import com.github.javaparser.ast.jml.expr.JmlMultiCompareExpr
import com.github.javaparser.ast.type.ClassOrInterfaceType
import com.github.javaparser.ast.type.Type
import com.github.javaparser.symbolsolver.JavaSymbolSolver
import com.github.javaparser.symbolsolver.resolution.typesolvers.ReflectionTypeSolver
import io.github.jmltoolkit.utils.JMLUtils.findTopMostAncestorConsecutive
import io.github.jmltoolkit.utils.JMLUtils.isInJML
import org.assertj.core.api.Assertions.assertThat
import org.assertj.core.api.Assertions.assertThatThrownBy
import org.junit.jupiter.api.Test

internal class JMLUtilsTest {
    @Test
    fun `unroll leaves parent child list consistent`() {
        val expression: Expression = StaticJavaParser.parseJmlExpression("0 <= x < n")
        val multi = expression as JmlMultiCompareExpr
        val parent = BinaryExpr(multi, BooleanLiteralExpr(true), BinaryExpr.Operator.AND)
        val out = JMLUtils.unroll(multi)
        assertThat(out.parentNode).isEmpty()
        assertThat(parent.childNodes).contains(multi)
        assertThat(parent.childNodes).doesNotContain(out)
    }

    @Test
    fun `single expression returns a clone`() {
        val expression: Expression = StaticJavaParser.parseJmlExpression("0 <= x")
        val multi = JmlMultiCompareExpr(NodeList<Expression>(expression), JmlMultiCompareExpr.Operators(emptyList()))
        val out = JMLUtils.unroll(multi)
        assertThat(out).isNotSameAs(multi.expressions[0])
        assertThat(out.parentNode).isEmpty()
    }

    @Test
    fun `unroll rejects empty expressions`() {
        val multi = JmlMultiCompareExpr(NodeList(), JmlMultiCompareExpr.Operators(emptyList()))
        assertThatThrownBy { JMLUtils.unroll(multi) }
            .isInstanceOf(IllegalArgumentException::class.java)
            .hasMessageContaining("no expressions")
    }

    @Test
    fun `unroll rejects too few operators`() {
        val expressions = NodeList<Expression>(NameExpr("a"), NameExpr("b"), NameExpr("c"))
        val multi = JmlMultiCompareExpr(expressions, JmlMultiCompareExpr.Operators(emptyList()))
        assertThatThrownBy { JMLUtils.unroll(multi) }
            .isInstanceOf(IllegalArgumentException::class.java)
            .hasMessageContaining("operators")
    }

    @Test
    fun `resolvedType2Type preserves generic type arguments`() {
        val fieldTypes = parseFieldTypes()
        val listType = fieldTypes.getValue("list")
        val convertedList = JMLUtils.resolvedType2Type(listType.resolve())
        assertThat(convertedList.toString()).isEqualTo(listType.resolve().describe())
        assertThat(convertedList).isInstanceOf(ClassOrInterfaceType::class.java)
        assertThat((convertedList as ClassOrInterfaceType).typeArguments).isPresent
        assertThat(convertedList.typeArguments.get()).hasSize(1)

        val mapType = fieldTypes.getValue("map")
        val convertedMap = JMLUtils.resolvedType2Type(mapType.resolve())
        assertThat(convertedMap.toString()).isEqualTo(mapType.resolve().describe())
        assertThat((convertedMap as ClassOrInterfaceType).typeArguments.get()).hasSize(2)
    }

    @Test
    fun `findTopMostAncestorConsecutive includes a bare clause expression`() {
        val result = parserWithJml().parse(
            """
            class A {
                int size;
                /*@ requires size; @*/
                void m() {}
            }
            """.trimIndent()
        )
        assertThat(result.isSuccessful).isTrue()
        val cu = result.result.get()
        val name = cu.findAll(NameExpr::class.java).first { it.nameAsString == "size" && it.isInJML() }

        val rangeExpression = name.findTopMostAncestorConsecutive<Expression>()

        assertThat(rangeExpression).isSameAs(name)
        assertThat(rangeExpression?.range).isPresent
    }

    @Test
    fun `findTopMostAncestorConsecutive returns the top-level clause expression`() {
        val result = parserWithJml().parse(
            """
            class A {
                int size;
                /*@ requires size > 0; @*/
                void m() {}
            }
            """.trimIndent()
        )
        assertThat(result.isSuccessful).isTrue()
        val cu = result.result.get()
        val name = cu.findAll(NameExpr::class.java).first { it.nameAsString == "size" && it.isInJML() }

        val rangeExpression = name.findTopMostAncestorConsecutive<Expression>()

        assertThat(rangeExpression).isInstanceOf(BinaryExpr::class.java)
        assertThat(rangeExpression?.toString()).isEqualTo("size > 0")
    }

    @Test
    fun `resolvedType2Type maps arrays and primitives`() {
        val fieldTypes = parseFieldTypes()
        val arrayType = fieldTypes.getValue("array")
        val convertedArray = JMLUtils.resolvedType2Type(arrayType.resolve())
        assertThat(convertedArray.toString()).isEqualTo(arrayType.resolve().describe())

        val primitiveType = fieldTypes.getValue("primitive")
        val convertedPrimitive = JMLUtils.resolvedType2Type(primitiveType.resolve())
        assertThat(convertedPrimitive.toString()).isEqualTo("int")
    }

    @Test
    fun `resolvedType2Type rejects type variables and wildcards with named message`() {
        val cu = parser().parse(
            """
            import java.util.List;
            class A<T> {
                List<?> wildcard;
                T value;
                void m() {}
            }
            """.trimIndent()
        ).result.get()
        val declarations = cu.findAll(VariableDeclarator::class.java).associateBy { it.nameAsString }
        val typeVariable = declarations.getValue("value").type.resolve()
        assertThatThrownBy { JMLUtils.resolvedType2Type(typeVariable) }
            .isInstanceOf(IllegalArgumentException::class.java)
            .hasMessage("Unsupported type: T")

        val wildcard = declarations.getValue("wildcard").type.resolve().asReferenceType().typeParametersValues().single()
        assertThatThrownBy { JMLUtils.resolvedType2Type(wildcard) }
            .isInstanceOf(IllegalArgumentException::class.java)
            .hasMessageContaining("?")

        val voidType = cu.findFirst(MethodDeclaration::class.java).get().type.resolve()
        assertThatThrownBy { JMLUtils.resolvedType2Type(voidType) }
            .isInstanceOf(IllegalArgumentException::class.java)
            .hasMessage("Unsupported type: void")
    }

    @Test
    fun `nested contracts flatten in deterministic order and leave inputs untouched`() {
        val parent = contract(clause("requires x > 0;"))
        val firstChild = contract(clause("ensures \\result > 0;"))
        val secondChild = contract(clause("ensures true;"))
        parent.setSubContracts(NodeList<JmlContract>(firstChild, secondChild))

        val flattened = JMLUtils.flattenContracts(listOf(parent))

        assertThat(flattened).hasSize(2)
        assertThat(flattened[0].clauses.map { it.kind.value })
            .containsExactly(JmlClauseKeyword.ENSURES, JmlClauseKeyword.REQUIRES)
        assertThat(flattened[1].clauses.map { it.kind.value })
            .containsExactly(JmlClauseKeyword.ENSURES, JmlClauseKeyword.REQUIRES)
        assertThat(flattened[0].clauses[0].toString()).contains("result > 0")
        assertThat(flattened[0]).isNotSameAs(firstChild)
        assertThat(flattened[1]).isNotSameAs(secondChild)

        assertThat(parent.clauses).hasSize(1)
        assertThat(parent.subContracts).containsExactly(firstChild, secondChild)
        assertThat(firstChild.clauses).hasSize(1)
        assertThat(secondChild.clauses).hasSize(1)
    }

    @Test
    fun `unroll does not leave stale subContracts ownership`() {
        val parent = contract(clause("requires x > 0;"))
        val child = contract(clause("ensures \\result > 0;"))
        parent.setSubContracts(NodeList(child))
        val list = NodeList<JmlContract>().apply { add(parent) }

        JMLUtils.unroll(list)

        assertThat(list).hasSize(1)
        val leaf = list.single()
        assertThat(leaf).isNotSameAs(parent)
        assertThat(leaf).isNotSameAs(child)
        assertThat(leaf.subContracts).isEmpty()
        assertThat(leaf.parentNode).isEmpty()
        assertThat(leaf.clauses.map { it.kind.value })
            .containsExactly(JmlClauseKeyword.ENSURES, JmlClauseKeyword.REQUIRES)
        assertThat(parent.subContracts).containsExactly(child)
    }

    @Test
    fun `flattening rejects parent metadata instead of dropping it`() {
        val child = contract(clause("ensures true;"))

        val withBehavior = contract(clause("requires x > 0;")).apply {
            setSubContracts(NodeList(child))
            setBehavior(JmlContractBehavior(JmlBehaviorKeyword.NORMAL))
        }
        assertThatThrownBy { JMLUtils.flattenContracts(listOf(withBehavior)) }
            .isInstanceOf(IllegalArgumentException::class.java)
            .hasMessageContaining("behavior")

        val withName = contract(clause("requires x > 0;")).apply {
            setSubContracts(NodeList(child))
            setName(SimpleName("case"))
        }
        assertThatThrownBy { JMLUtils.flattenContracts(listOf(withName)) }
            .isInstanceOf(IllegalArgumentException::class.java)
            .hasMessageContaining("name")

        val withModifier = contract(clause("requires x > 0;")).apply {
            setSubContracts(NodeList(child))
            setModifiers(NodeList(Modifier(Modifier.DefaultKeyword.PUBLIC)))
        }
        assertThatThrownBy { JMLUtils.flattenContracts(listOf(withModifier)) }
            .isInstanceOf(IllegalArgumentException::class.java)
            .hasMessageContaining("modifiers")
    }

    private fun clause(text: String): JmlClause = StaticJavaParser.parseJmlClause(text)

    private fun contract(vararg clauses: JmlClause): JmlContract = JmlContract().apply {
        setClauses(NodeList(clauses.toList()))
    }

    private fun parseFieldTypes(): Map<String, Type> {
        val result = parser().parse(
            """
            import java.util.List;
            import java.util.Map;
            class A {
                List<String> list;
                Map<String, Integer> map;
                String[] array;
                int primitive;
            }
            """.trimIndent()
        )
        assertThat(result.isSuccessful).isTrue()
        return result.result.get().findAll(VariableDeclarator::class.java).associate { it.nameAsString to it.type }
    }

    private fun parser(): JavaParser {
        val config = ParserConfiguration()
        config.setSymbolResolver(JavaSymbolSolver(ReflectionTypeSolver(true)))
        return JavaParser(config)
    }

    private fun parserWithJml(): JavaParser {
        val config = ParserConfiguration()
        config.setProcessJml(true)
        config.setSymbolResolver(JavaSymbolSolver(ReflectionTypeSolver(true)))
        return JavaParser(config)
    }
}
