/* This file is part of jmltoolkit project - https://github.com/jmltoolkit
 * jmltk is licensed under the Lesser GNU General Public License Version 2 and Apache License
 * SPDX-License-Identifier: LGPL-3.0-or-later Apache-2.0
 */
import com.github.javaparser.JavaParser
import com.github.javaparser.ParserConfiguration
import com.github.javaparser.ast.Node
import com.github.javaparser.ast.expr.Expression
import com.github.javaparser.symbolsolver.JavaSymbolSolver
import com.github.javaparser.symbolsolver.resolution.typesolvers.ClassLoaderTypeSolver
import io.github.jmltoolkit.smt.SMTFacade
import io.github.jmltoolkit.smt.SmtQuery
import org.junit.jupiter.api.Assertions
import org.junit.jupiter.api.Test

/**
 * Element-domain quantifiers over {@code Iterable} (kind 4) domains have no
 * formal SMT model yet; the backend must fail loudly instead of silently
 * producing a wrong encoding. Kinds 2 (range) and 3 (array) are covered by the
 * {@code expr.yaml} fixtures.
 *
 * @author Alexander Weigl
 */
class ElementQuantifierSmtTest {
    private val parser: JavaParser
    private val parent: Node

    init {
        val config = ParserConfiguration()
        config.setSymbolResolver(JavaSymbolSolver(ClassLoaderTypeSolver(ClassLoader.getSystemClassLoader())))
        parser = JavaParser(config)
        val r = parser.parse(javaClass.getResourceAsStream("Test.java"))
        parent = r.result.get().getType(0)
    }

    @Test
    fun iterableDomainIsNotSupportedYet() {
        val e = parser.parseJmlExpression<Expression>("(\\forall String s : words; s.length() > 0)").result.get()
        e.setParentNode(parent)
        Assertions.assertThrows(UnsupportedOperationException::class.java) {
            SMTFacade.toSmt(e, SmtQuery(), true)
        }
    }

    @Test
    fun referenceTypeBinderUsesTheObjectSort() {
        val result = parser.parseJmlExpression<Expression>("(\\forall Object o; o != null)")
        Assertions.assertTrue(result.isSuccessful, "Error during parsing: ${result.problems}")
        val expr = result.result.get()
        expr.setParentNode(parent)
        val query = SmtQuery()
        val smt = SMTFacade.toSmt(expr, query, true)
        Assertions.assertEquals("(declare-sort U 0)\n", query.toString())
        Assertions.assertEquals("(forall ((o U)) (not (= o null)))", smt.toString())
    }

    @Test
    fun aggregateQuantifiersAreRejectedLoudly() {
        for (input in listOf(
            "(\\sum int i; 0 <= i && i < ary.length; i)",
            "(\\product int i; 0 <= i && i < ary.length; i)",
            "(\\min int i; 0 <= i && i < ary.length; i)",
            "(\\max int i; 0 <= i && i < ary.length; i)"
        )) {
            val result = parser.parseJmlExpression<Expression>(input)
            Assertions.assertTrue(result.isSuccessful, "Error during parsing $input: ${result.problems}")
            val expr = result.result.get()
            expr.setParentNode(parent)
            Assertions.assertThrows(UnsupportedOperationException::class.java, {
                SMTFacade.toSmt(expr, SmtQuery(), true)
            }, "aggregate quantifier must be rejected: $input")
        }
    }
}
