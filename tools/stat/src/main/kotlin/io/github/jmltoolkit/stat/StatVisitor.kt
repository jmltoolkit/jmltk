/* This file is part of jmltoolkit project - https://github.com/jmltoolkit
 * jmltk is licensed under the Lesser GNU General Public License Version 2 and Apache License
 * SPDX-License-Identifier: LGPL-3.0-or-later Apache-2.0
 */
package io.github.jmltoolkit.stat

import com.github.javaparser.ast.CompilationUnit
import com.github.javaparser.ast.Node
import com.github.javaparser.ast.NodeList
import com.github.javaparser.ast.body.*
import com.github.javaparser.ast.expr.*
import com.github.javaparser.ast.jml.NodeWithJmlTags
import com.github.javaparser.ast.jml.body.JmlClassExprDeclaration
import com.github.javaparser.ast.jml.body.JmlLemmaDeclaration
import com.github.javaparser.ast.jml.body.JmlPredicateDeclaration
import com.github.javaparser.ast.jml.body.JmlMethodDeclaration
import com.github.javaparser.ast.jml.body.JmlRepresentsDeclaration
import com.github.javaparser.ast.jml.clauses.*
import com.github.javaparser.ast.jml.doc.*
import com.github.javaparser.ast.jml.expr.*
import com.github.javaparser.ast.jml.stmt.*
import com.github.javaparser.ast.modules.ModuleDeclaration
import com.github.javaparser.ast.nodeTypes.NodeWithModifiers
import com.github.javaparser.ast.nodeTypes.NodeWithName
import com.github.javaparser.ast.nodeTypes.NodeWithSimpleName
import com.github.javaparser.ast.stmt.LocalClassDeclarationStmt
import com.github.javaparser.ast.visitor.GenericVisitorAdapter
import com.github.javaparser.ast.visitor.VoidVisitorAdapter
import com.github.javaparser.jml.JmlDocSanitizer
import org.w3c.dom.Document
import org.w3c.dom.Element
import java.util.*

/**
 * Legacy XML statistics visitor that serializes selected JML constructs under the supplied DOM
 * root. For example:
 * ```
 * val root = document.createElement("statistics-model")
 * cu.accept(StatVisitor(document, emptyList(), ExpressionCosts()), root)
 * ```
 * The legacy XML shape is documented as partial: it emits elements for JML-tagged declarations,
 * clauses, statements, and Java type/method/constructor wrappers, while plain Java fields,
 * initializers, and non-JML expressions are not represented. Use [JmlStatisticsReporter] for the
 * complete table/JSON/CSV metrics.
 *
 * @author Alexander Weigl
 * @version 1 (24.05.22)
 */
class StatVisitor(
    private val xmlDocument: Document,
    private val keys: List<String>,
    private val expressionCosts: ExpressionCosts
) : VoidVisitorAdapter<Element>() {
    //region Java Stuff
    override fun visit(n: CompilationUnit, arg: Element) {
        val name =
            n.storage.map { it.fileName }.orElse(
                n.primaryTypeName.orElse("<unknown>")
            )
        super.visit(n, newJavaContext(arg, n.javaClass.getSimpleName(), name))
    }

    override fun visit(n: MethodDeclaration, arg: Element) {
        val arg = newJavaContext(
            arg, n.javaClass.getSimpleName(),
            n.getDeclarationAsString(false, false, true)
        )
        super.visit(n, arg)
    }

    override fun visit(n: ClassOrInterfaceDeclaration, arg: Element) {
        val e = newJavaContext(arg, n)
        super.visit(n, e)
    }

    override fun visit(n: ConstructorDeclaration, arg: Element) {
        var e = newJavaContext(
            arg, n.javaClass.getSimpleName(),
            n.getDeclarationAsString(false, false, true)
        )
        super.visit(n, e)
    }

    override fun visit(n: AnnotationDeclaration, arg: Element) {
        val e = newJavaContext(arg, n)
        super.visit(n, e)
    }

    override fun visit(n: AnnotationMemberDeclaration, arg: Element) {
        super.visit(n, arg)
    }

    override fun visit(n: EnumDeclaration, arg: Element) {
        super.visit(n, newJavaContext(arg, n))
    }

    override fun visit(n: LocalClassDeclarationStmt, arg: Element) {
        super.visit(n, arg)
    }

    override fun visit(n: ModuleDeclaration, arg: Element) {
        super.visit(n, newJavaContext(arg, n))
    }

    private fun newJavaContext(parent: Element, node: NodeWithName<*>): Element =
        newJavaContext(parent, node.javaClass.getSimpleName(), node.nameAsString)

    private fun newJavaContext(parent: Element, node: NodeWithSimpleName<*>): Element =
        newJavaContext(parent, node.javaClass.getSimpleName(), node.nameAsString)

    private fun newJavaContext(parent: Element, simpleName: String, name: String): Element {
        val e = xmlDocument.createElement(simpleName)
        e.setAttribute("name", name)
        parent.appendChild(e)
        return e
    }

    //endregion
    //region plain text reporting
    override fun visit(n: JmlDocDeclaration, arg: Element) {
        reportPlainText(n, arg)
    }

    override fun visit(n: JmlDoc, arg: Element) {
    }

    override fun visit(n: JmlDocStmt, arg: Element) {
        reportPlainText(n, arg)
    }

    override fun visit(n: JmlDocType, arg: Element) {
        reportPlainText(n, arg)
    }

    private fun reportPlainText(n: JmlDocContainer, arg: Element) {
        val doc = JmlDocSanitizer(keys.toSet())
        val san: String = doc.asString(n.jmlComments, false)
        val newlines = newlines(san)
        val e = xmlDocument.createElement("jml-comment")
        arg.appendChild(e)
        e.setAttribute("newlines", "" + newlines)
        e.setAttribute("type", n.javaClass.getSimpleName())
        e.setAttribute("chars", "" + san.length)
    }

    //endregion
    override fun visit(n: JmlClassExprDeclaration, arg: Element) {
        if (active(n)) {
            val e = newElement(arg, n.kind.value.jmlSymbol)
            val expr = getExpressionStat(n.invariant)
            e.appendChild(expr)
            if (n.name.isPresent) {
                e.setAttribute("name", n.name.get().asString())
            }
            setModifierAsAttributes(n, e)
        }
    }

    override fun visit(n: JmlLemmaDeclaration, arg: Element) {
        if (active(n)) {
            val e = newElement(arg, "jml-lemma")
            e.setAttribute("name", n.name.asString())
            setModifierAsAttributes(n, e)
        }
        super.visit(n, arg)
    }

    override fun visit(n: JmlPredicateDeclaration, arg: Element) {
        if (active(n)) {
            val e = newElement(arg, "predicate")
            e.setAttribute("name", n.nameAsString)
            setModifierAsAttributes(n, e)
            e.appendChild(getExpressionStat(n.body))
        }
    }

    private fun setModifierAsAttributes(n: NodeWithModifiers<*>, e: Element) {
        for (modifier in n.modifiers) {
            e.setAttribute("has" + modifier.keyword.asString(), "true")
        }
    }

    private fun getExpressionStat(expr: Expression): Element {
        val e = xmlDocument.createElement("expr")
        val costs: Int = expr.accept(ExpressionComplexity(), expressionCosts)
        val numOfVariables = numberOfVariables(expr)
        val length = lengthOf(expr)
        e.setAttribute("complexity", "" + costs)
        e.setAttribute("numOfVariables", "" + numOfVariables)
        e.setAttribute("length", "" + length)

        val map = count(expr)
        map.forEach { k, v -> e.setAttribute(k.simpleName, "" + v) }
        return e
    }

    private fun lengthOf(expr: Expression): Int = expr.toString().length

    private fun numberOfVariables(expr: Expression): Int {
        var sum = 0
        for (childNode in expr.childNodes) {
            if (childNode is NameExpr) {
                sum++
            } else if (childNode is Expression && !childNode.getChildNodes().isEmpty()) {
                sum += numberOfVariables(childNode)
            }
        }
        return sum
    }

    private fun newElement(parent: Element, tag: String): Element {
        val e = xmlDocument.createElement(tag)
        parent.appendChild(e)
        return e
    }

    private fun active(n: NodeWithJmlTags<*>): Boolean = equal(keys, n.jmlTags)

    override fun visit(n: JmlRepresentsDeclaration, arg: Element) {
        if (active(n)) {
            val a = newElement(arg, "represents")
            a.setAttribute("name", n.nameAsString)
            setModifierAsAttributes(n, a)
        }
    }

    override fun visit(n: JmlMethodDeclaration, arg: Element) {
        var e = arg
        if (active(n)) {
            e = newJavaContext(e, n.javaClass.getSimpleName(), n.methodDeclaration.nameAsString)
            setModifierAsAttributes(n.methodDeclaration, e)
            super.visit(n.methodDeclaration, e)
        }
    }

    override fun visit(n: JmlContract, arg: Element) {
        if (active(n)) {
            var name = n.range.map { "contract_" + it.begin.line }.orElse("contract")
            if (n.name.isPresent) {
                name = n.name.get().identifier
            }
            val e = newJavaContext(arg, n.javaClass.getSimpleName(), name)
            e.setAttribute("type", n.type.toString())
            setModifierAsAttributes(n, e)
            e.setAttribute("behavior", n.behavior.map { it.value.jmlSymbol() }.orElse(""))
            super.visit(n, e)
        }
    }

    override fun visit(n: JmlExpressionStmt, arg: Element) {
        if (active(n)) {
            val e = newElement(arg, n.kind.jmlSymbol())
            e.appendChild(getExpressionStat(n.expression))
        }
    }

    override fun visit(n: JmlUnreachableStmt, arg: Element) {
        if (active(n)) {
            val e = newElement(arg, "jml-unreachable")
        }
    }

    override fun visit(n: JmlBeginStmt, arg: Element) {
        if (active(n)) {
            newElement(arg, "jml-begin")
        }
    }

    override fun visit(n: JmlEndStmt, arg: Element) {
        if (active(n)) {
            newElement(arg, "jml-end")
        }
    }

    override fun visit(n: JmlGhostStmt, arg: Element) {
        if (active(n)) {
            val e = newElement(arg, "jml-ghost")
            e.setAttribute("statements", "")
            super.visit(n, e)
        }
    }

    override fun visit(n: JmlLabelStmt, arg: Element) {
        if (active(n)) {
            newElement(arg, "jml-label")
        }
    }

    override fun visit(n: JmlSimpleExprClause, arg: Element) {
        val e = newElement(arg, n.kind.value.jmlSymbol)
        e.appendChild(getExpressionStat(n.expression))
    }

    override fun visit(n: JmlSignalsClause, arg: Element) {
        newElement(arg, n.kind.value.jmlSymbol)
    }

    override fun visit(n: JmlSignalsOnlyClause, arg: Element) {
        val e = newElement(arg, n.kind.value.jmlSymbol)
        e.setAttribute("numOfTypes", "" + n.types.size)
    }

    override fun visit(n: JmlOldClause, arg: Element) {
        val e = newElement(arg, n.kind.value.jmlSymbol)
        e.setAttribute("numOfDecls", "" + n.declarations.variables.size)
    }

    override fun visit(n: JmlMultiExprClause, arg: Element) {
        val e = newElement(arg, n.kind.value.jmlSymbol)
        for (expression in n.expressions) {
            e.appendChild(getExpressionStat(expression))
        }
    }

    override fun visit(n: JmlCallableClause, arg: Element) {
        val e = newElement(arg, n.kind.value.jmlSymbol)
    }

    override fun visit(n: JmlForallClause, arg: Element) {
        val e = newElement(arg, n.kind.value.jmlSymbol)
        e.setAttribute("numVars", "" + n.boundedVariables.size)
    }

    override fun visit(n: JmlRefiningStmt, arg: Element) {
        if (active(n)) {
            val e = newElement(arg, "jml-refining")
            super.visit(n, e)
        }
    }

    override fun visit(n: JmlConditionalClause, arg: Element) {
        super.visit(n, arg)
    }

    private fun count(e: Expression): Map<Class<*>, Int> {
        val occCounter: MutableMap<Class<*>, Int> = HashMap()
        val q: ArrayDeque<Node> = ArrayDeque<Node>()
        q.add(e)

        while (!q.isEmpty()) {
            val n: Node = q.pop()
            occCounter.compute(n.javaClass) { k: Class<*>, i: Int? -> i?.let { it + 1 } ?: 1 }
            for (childNode in n.childNodes) {
                if (childNode is Expression) {
                    q.add(childNode)
                }
            }
        }
        return occCounter
    }

    companion object {
        private fun newlines(text: String): Int {
            val chars = text.toCharArray()
            var n = 0
            for (aChar in chars) {
                if (aChar == '\n') {
                    n++
                }
            }
            return n
        }

        private fun equal(keySet: List<String>, jmlTags: NodeList<SimpleName>): Boolean {
            if (keySet.size != jmlTags.size) {
                return false
            }

            for (i in keySet.indices) {
                if (keySet[i] != jmlTags.get(i).identifier) {
                    return false
                }
            }
            return true
        }
    }
}

/**
 * Computes a deterministic complexity score for a specification expression.
 *
 * Unlike a reflective child-visiting adapter, every expression kind explicitly sums all of its
 * children and maps each operator to its weight in [ExpressionCosts]; the syntax
 * `this.x > 0` therefore contributes `fieldAccess + name + comparison` without crashing.
 */
internal class ExpressionComplexity : GenericVisitorAdapter<Int, ExpressionCosts>() {
    override fun visit(n: ArrayAccessExpr, arg: ExpressionCosts): Int =
        arg.index + n.name.accept(this, arg) + n.index.accept(this, arg)

    override fun visit(n: ArrayCreationExpr, arg: ExpressionCosts): Int {
        val dimensions =
            n.levels.sumOf { level -> level.dimension.map { it.accept(this, arg) }.orElse(0) }
        val initializer = n.initializer.map { it.accept(this, arg) }.orElse(0)
        return arg.objectCreation + dimensions + initializer
    }

    override fun visit(n: ArrayInitializerExpr, arg: ExpressionCosts): Int =
        n.values.sumOf { it.accept(this, arg) }

    override fun visit(n: AssignExpr, arg: ExpressionCosts): Int =
        arg.assign + n.target.accept(this, arg) + n.value.accept(this, arg)

    override fun visit(n: BinaryExpr, arg: ExpressionCosts): Int =
        binaryCost(n.operator, arg) + n.left.accept(this, arg) + n.right.accept(this, arg)

    override fun visit(n: UnaryExpr, arg: ExpressionCosts): Int =
        unaryCost(n.operator, arg) + n.expression.accept(this, arg)

    override fun visit(n: CastExpr, arg: ExpressionCosts): Int = arg.cast + n.expression.accept(this, arg)

    override fun visit(n: CharLiteralExpr, arg: ExpressionCosts): Int = arg.charLiteral

    override fun visit(n: ConditionalExpr, arg: ExpressionCosts): Int =
        arg.conditional + n.condition.accept(this, arg) + n.thenExpr.accept(this, arg) +
            n.elseExpr.accept(this, arg)

    override fun visit(n: EnclosedExpr, arg: ExpressionCosts): Int = n.inner.accept(this, arg)

    override fun visit(n: IntegerLiteralExpr, arg: ExpressionCosts): Int = arg.integerLiteral

    override fun visit(n: LongLiteralExpr, arg: ExpressionCosts): Int = arg.longLiteral

    override fun visit(n: DoubleLiteralExpr, arg: ExpressionCosts): Int = arg.doubleLiteral

    override fun visit(n: BooleanLiteralExpr, arg: ExpressionCosts): Int = arg.booleanLiteral

    override fun visit(n: StringLiteralExpr, arg: ExpressionCosts): Int = arg.stringLiteral

    override fun visit(n: TextBlockLiteralExpr, arg: ExpressionCosts): Int = arg.stringLiteral

    override fun visit(n: MethodCallExpr, arg: ExpressionCosts): Int =
        arg.call +
            n.scope.map { it.accept(this, arg) }.orElse(0) +
            n.arguments.sumOf { it.accept(this, arg) }

    override fun visit(n: NameExpr, arg: ExpressionCosts): Int = arg.name

    override fun visit(n: NullLiteralExpr, arg: ExpressionCosts): Int = arg.nullLiteral

    override fun visit(n: ThisExpr, arg: ExpressionCosts): Int = arg.name

    override fun visit(n: SuperExpr, arg: ExpressionCosts): Int = arg.name

    override fun visit(n: FieldAccessExpr, arg: ExpressionCosts): Int =
        arg.fieldAccess + n.scope.accept(this, arg)

    override fun visit(n: ObjectCreationExpr, arg: ExpressionCosts): Int {
        val scope = n.scope.map { it.accept(this, arg) }.orElse(0)
        val arguments = n.arguments.sumOf { it.accept(this, arg) }
        val body =
            n.anonymousClassBody.map { members ->
                members.sumOf { nestedExpressions(it, arg) }
            }.orElse(0)
        return arg.objectCreation + scope + arguments + body
    }

    override fun visit(n: JmlQuantifiedExpr, arg: ExpressionCosts): Int =
        arg.quantor +
            n.variables.size * arg.binderCostsPerVariable +
            n.variables.sumOf { nestedExpressions(it, arg) } +
            n.expressions.sumOf { it.accept(this, arg) }

    override fun visit(n: JmlLetExpr, arg: ExpressionCosts): Int =
        arg.let +
            arg.binderCostsPerVariable * n.variables.variables.size +
            nestedExpressions(n.variables, arg) +
            n.body.accept(this, arg)

    override fun visit(n: JmlMultiCompareExpr, arg: ExpressionCosts): Int =
        arg.comparison * n.operators.size + n.expressions.sumOf { it.accept(this, arg) }

    override fun visit(n: JmlTypeExpr, arg: ExpressionCosts): Int = arg.typeExpr

    override fun visit(n: JmlLabelExpr, arg: ExpressionCosts): Int = n.expression.accept(this, arg)

    override fun visit(n: JmlBinaryInfixExpr, arg: ExpressionCosts): Int =
        arg.binaryInfix + n.left.accept(this, arg) + n.right.accept(this, arg)

    override fun visit(n: JmlSetComprehensionExpr, arg: ExpressionCosts): Int =
        arg.binderCostsPerVariable +
            nestedExpressions(n.binding, arg) +
            n.predicate.accept(this, arg)

    override fun visit(n: JmlMatchExpr, arg: ExpressionCosts): Int =
        arg.match +
            n.selector.accept(this, arg) +
            n.arms.sumOf { nestedExpressions(it.pattern, arg) + it.body.accept(this, arg) }

    override fun visit(n: SwitchExpr, arg: ExpressionCosts): Int =
        n.selector.accept(this, arg) +
            n.entries.sumOf { entry -> nestedExpressions(entry, arg) + arg.switchEntry }

    override fun visit(n: LambdaExpr, arg: ExpressionCosts): Int =
        arg.lambda + nestedExpressions(n, arg)

    override fun visit(n: MethodReferenceExpr, arg: ExpressionCosts): Int =
        arg.call + n.scope.accept(this, arg)

    override fun visit(n: TypeExpr, arg: ExpressionCosts): Int = arg.typeExpr

    override fun visit(n: ClassExpr, arg: ExpressionCosts): Int = arg.typeExpr

    override fun visit(n: VariableDeclarationExpr, arg: ExpressionCosts): Int =
        nestedExpressions(n, arg)

    override fun visit(n: InstanceOfExpr, arg: ExpressionCosts): Int =
        arg.instanceof +
            n.expression.accept(this, arg) +
            n.pattern.map { it.accept(this, arg) }.orElse(0)

    override fun visit(n: TypePatternExpr, arg: ExpressionCosts): Int = nestedExpressions(n, arg)

    override fun visit(n: RecordPatternExpr, arg: ExpressionCosts): Int = nestedExpressions(n, arg)

    override fun visit(n: MatchAllPatternExpr, arg: ExpressionCosts): Int = nestedExpressions(n, arg)

    override fun visit(n: MarkerAnnotationExpr, arg: ExpressionCosts): Int = 0

    override fun visit(n: SingleMemberAnnotationExpr, arg: ExpressionCosts): Int =
        n.memberValue.accept(this, arg)

    override fun visit(n: NormalAnnotationExpr, arg: ExpressionCosts): Int =
        n.pairs.sumOf { it.value.accept(this, arg) }

    override fun visit(n: MemberValuePair, arg: ExpressionCosts): Int = n.value.accept(this, arg)

    private fun binaryCost(
        operator: BinaryExpr.Operator,
        arg: ExpressionCosts,
    ): Int =
        when (operator) {
            BinaryExpr.Operator.PLUS -> arg.plus

            BinaryExpr.Operator.MINUS -> arg.minus

            BinaryExpr.Operator.MULTIPLY -> arg.times

            BinaryExpr.Operator.DIVIDE -> arg.div

            BinaryExpr.Operator.REMAINDER -> arg.rem

            BinaryExpr.Operator.AND, BinaryExpr.Operator.BINARY_AND -> arg.and

            BinaryExpr.Operator.OR, BinaryExpr.Operator.BINARY_OR -> arg.or

            BinaryExpr.Operator.XOR -> arg.xor

            BinaryExpr.Operator.LEFT_SHIFT,
            BinaryExpr.Operator.SIGNED_RIGHT_SHIFT,
            BinaryExpr.Operator.UNSIGNED_RIGHT_SHIFT,
            -> arg.shift

            BinaryExpr.Operator.EQUALS,
            BinaryExpr.Operator.NOT_EQUALS,
            BinaryExpr.Operator.LESS,
            BinaryExpr.Operator.GREATER,
            BinaryExpr.Operator.LESS_EQUALS,
            BinaryExpr.Operator.GREATER_EQUALS,
            -> arg.comparison

            BinaryExpr.Operator.IMPLICATION,
            BinaryExpr.Operator.SUBTYPE,
            BinaryExpr.Operator.RANGE,
            BinaryExpr.Operator.SUB_LOCK,
            BinaryExpr.Operator.SUB_LOCKE,
            BinaryExpr.Operator.RIMPLICATION,
            BinaryExpr.Operator.EQUIVALENCE,
            BinaryExpr.Operator.ANTIVALENCE,
            -> arg.implication

            else -> arg.implication
        }

    private fun unaryCost(
        operator: UnaryExpr.Operator,
        arg: ExpressionCosts,
    ): Int =
        when (operator) {
            UnaryExpr.Operator.PLUS -> arg.plus

            UnaryExpr.Operator.MINUS -> arg.minus

            UnaryExpr.Operator.LOGICAL_COMPLEMENT -> arg.lnot

            UnaryExpr.Operator.BITWISE_COMPLEMENT -> arg.bnot

            UnaryExpr.Operator.PREFIX_INCREMENT,
            UnaryExpr.Operator.PREFIX_DECREMENT,
            UnaryExpr.Operator.POSTFIX_INCREMENT,
            UnaryExpr.Operator.POSTFIX_DECREMENT,
            -> arg.unary

            else -> arg.unary
        }

    /**
     * Sums every expression found anywhere below [node], traversing non-expression containers
     * such as statements and variable declarators.
     */
    private fun nestedExpressions(
        node: Node,
        arg: ExpressionCosts,
    ): Int =
        node.childNodes.sumOf { child ->
            if (child is Expression) {
                child.accept(this, arg)
            } else {
                nestedExpressions(child, arg)
            }
        }
}
