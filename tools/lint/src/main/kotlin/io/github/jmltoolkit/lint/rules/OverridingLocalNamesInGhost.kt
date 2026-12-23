/* This file is part of jmltoolkit project - https://github.com/jmltoolkit
 * jmltk is licensed under the Lesser GNU General Public License Version 2 and Apache License
 * SPDX-License-Identifier: LGPL-3.0-or-later Apache-2.0
 */
package io.github.jmltoolkit.lint.rules

import com.github.javaparser.ast.Node
import com.github.javaparser.ast.body.ConstructorDeclaration
import com.github.javaparser.ast.body.MethodDeclaration
import com.github.javaparser.ast.expr.LambdaExpr
import com.github.javaparser.ast.expr.VariableDeclarationExpr
import com.github.javaparser.ast.jml.stmt.JmlGhostStmt
import com.github.javaparser.ast.nodeTypes.NodeWithStatements
import com.github.javaparser.ast.stmt.CatchClause
import com.github.javaparser.ast.stmt.ExpressionStmt
import com.github.javaparser.ast.stmt.ForEachStmt
import com.github.javaparser.ast.stmt.ForStmt
import com.github.javaparser.ast.stmt.Statement
import com.github.javaparser.ast.stmt.TryStmt
import com.github.javaparser.ast.visitor.VoidVisitorAdapter
import io.github.jmltoolkit.lint.LintProblemReporter
import io.github.jmltoolkit.lint.LintRule
import io.github.jmltoolkit.lint.LintRuleVisitor
import org.slf4j.Logger
import org.slf4j.LoggerFactory
import kotlin.jvm.optionals.getOrNull

/**
 * ## Rule: ghost variables must not reuse names of Java locals
 *
 * JML ghost variables (JML Reference Manual, chapter on ghost and model
 * variables) are specification-only variables that live in the same scopes as
 * the Java program. They follow Java's scoping and "no duplicate names"
 * rules: declaring a ghost variable with the name of an existing Java local
 * variable or parameter that is visible in the same lexical scope makes the
 * specification ambiguous &mdash; every reference to that name in a JML
 * expression could mean either declaration, and tools disagree on which one
 * wins. Such a shadowing declaration is therefore an error.
 *
 * ### Checked cases
 *
 * For every variable declared inside a `//@ ghost ...` statement, the
 * enclosing lexical Java scopes are inspected: parameters of enclosing
 * methods, constructors and lambdas, catch/for/foreach variables, and local
 * variables declared earlier in the same (or an enclosing) block. If a
 * visible Java declaration has the same name, an error is reported. The ghost
 * declaration itself is excluded from the lookup, so a fresh ghost local is
 * not reported.
 *
 * The reverse direction &mdash; a Java local variable reusing the name of an
 * earlier ghost variable of the same method &mdash; is *not* checked here but
 * by the duplicate-names rule for JML declarations.
 *
 * ### Known limitations
 *
 *  - Resolution is lexical and only looks at declarations preceding the ghost
 *    statement: names of Java locals declared *after* the ghost statement are
 *    invisible to Java at that point and are not detected as duplicates.
 *  - Fields are not considered here; a ghost variable shadowing a field of
 *    the enclosing type is a different (weaker) concern and not reported.
 *  - Pattern variables introduced by `instanceof` or `switch` patterns are
 *    not considered.
 *
 * ### Examples
 *
 * Good &mdash; ghost variables with fresh names:
 * ```java
 * public int sum(int[] a) {
 *     //@ ghost int total = 0;
 *     //@ ghost int seen = 0;
 *     ...
 * }
 * ```
 *
 * Bad &mdash; ghost variable reusing a parameter name:
 * ```java
 * public int sum(int[] a) {
 *     //@ ghost int a = 0;  // error: 'a' already declared in Java
 *     ...
 * }
 * ```
 *
 * Bad &mdash; ghost variable reusing a local variable name:
 * ```java
 * public int sum(int[] a) {
 *     int result = 0;
 *     //@ ghost int result = 0;  // error: 'result' already declared in Java
 *     ...
 * }
 * ```
 *
 * @author Alexander Weigl
 * @version 1 (14.10.22)
 */
class OverridingLocalNamesInGhost : LintRuleVisitor() {
    override val visitor: VoidVisitorAdapter<LintProblemReporter>
        get() = object : VoidVisitorAdapter<LintProblemReporter>() {
            override fun visit(n: VariableDeclarationExpr, arg: LintProblemReporter) {
                val ghost = n.findAncestor(JmlGhostStmt::class.java).getOrNull()
                if (ghost != null) {
                    for (variable in n.variables) {
                        try {
                            if (findJavaDeclaration(ghost, variable.nameAsString)) {
                                arg.error(
                                    variable, CATEGORY, DUPLICATE_NAME.id,
                                    "Variable %s already declared in Java.", variable.nameAsString,
                                )
                            }
                        } catch (e: Exception) {
                            // A broken scope must not abort the whole rule; skip this reference.
                            LOGGER.debug("Could not inspect scope for ghost variable {}", variable.nameAsString, e)
                        }
                    }
                }
                super.visit(n, arg)
            }
        }

    /**
     * Returns whether a Java parameter or local variable named [name] is visible
     * at the position of [ghost] in the enclosing lexical scopes.
     */
    private fun findJavaDeclaration(ghost: JmlGhostStmt, name: String): Boolean {
        var child: Node = ghost
        var parent: Node? = ghost.parentNode.orElse(null)
        while (parent != null) {
            when (parent) {
                is MethodDeclaration -> if (parent.parameters.any { it.nameAsString == name }) return true

                is ConstructorDeclaration ->
                    if (parent.parameters.any { it.nameAsString == name }) return true

                is LambdaExpr -> if (parent.parameters.any { it.nameAsString == name }) return true

                is CatchClause -> if (parent.parameter.nameAsString == name) return true

                is ForStmt -> {
                    for (expr in parent.initialization) {
                        if (expr is VariableDeclarationExpr &&
                            expr.variables.any { it.nameAsString == name }
                        ) {
                            return true
                        }
                    }
                }

                is ForEachStmt ->
                    if (parent.variable.variables.any { it.nameAsString == name }) return true

                is TryStmt -> if (child == parent.tryBlock) {
                    for (resource in parent.resources) {
                        if (resource is VariableDeclarationExpr &&
                            resource.variables.any { it.nameAsString == name }
                        ) {
                            return true
                        }
                    }
                }

                is NodeWithStatements<*> -> {
                    val statements = parent.statements
                    val index = statements.indexOfFirst { it === child }
                    if (index > 0) {
                        for (i in index - 1 downTo 0) {
                            if (declaresJavaLocal(statements[i], name)) return true
                        }
                    }
                }
            }
            child = parent
            parent = parent.parentNode.orElse(null)
        }
        return false
    }

    /** Whether [statement] directly declares a non-ghost Java local named [name]. */
    private fun declaresJavaLocal(statement: Statement, name: String): Boolean {
        if (statement is JmlGhostStmt) return false
        if (statement is ExpressionStmt && statement.expression is VariableDeclarationExpr) {
            return statement.expression.asVariableDeclarationExpr().variables.any { it.nameAsString == name }
        }
        return false
    }

    companion object {
        private val LOGGER: Logger = LoggerFactory.getLogger(OverridingLocalNamesInGhost::class.java)

        const val CATEGORY = "names"

        /** A ghost variable reuses the name of a Java local variable or parameter. */
        val DUPLICATE_NAME: LintProblemMeta = LintProblemMeta(
            "JML-GHOST-1",
            "A ghost variable reuses the name of a Java local variable",
            LintRule.ERROR,
        )
    }
}
