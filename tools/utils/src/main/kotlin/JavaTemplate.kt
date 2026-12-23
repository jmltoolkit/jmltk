/* This file is part of jmltoolkit project - https://github.com/jmltoolkit
 * jmltk is licensed under the Lesser GNU General Public License Version 2 and Apache License
 * SPDX-License-Identifier: LGPL-3.0-or-later Apache-2.0
 */
package io.github.jmltoolkit.utils

import com.github.javaparser.StaticJavaParser
import com.github.javaparser.ast.Node
import com.github.javaparser.ast.body.BodyDeclaration
import com.github.javaparser.ast.body.TypeDeclaration
import com.github.javaparser.ast.expr.SimpleName
import com.github.javaparser.ast.stmt.BlockStmt
import com.github.javaparser.ast.stmt.Statement

/**
 * A Java AST template that can be instantiated with substitutions.
 *
 * Example:
 * ```kotlin
 * val template = JavaTemplate.fromBlock("{ x(); }")
 * val instantiated = template.instantiate(JavaTemplate.IdentifierSubstitution(mapOf("x" to "y")))
 * // instantiated.toString() == "{ y(); }"
 * ```
 *
 * @author Alexander Weigl
 * @version 1 (10.10.22)
 */
class JavaTemplate<T : Node>(private val template: T) {
    /**
     * Clones the template and applies [substitutionFactory] to every replacable node in the clone, including nodes
     * inside freshly produced replacements. The template itself is never modified.
     *
     * Example:
     * ```kotlin
     * val result = JavaTemplate.fromStatement("a();")
     *     .instantiate(JavaTemplate.IdentifierSubstitution(mapOf("a" to "b")))
     * // result.toString() == "b();"
     * ```
     */
    fun instantiate(substitutionFactory: SubstitutionFactory): T {
        val copy = template.clone()
        replace(copy, substitutionFactory)
        return copy as T
    }

    /**
     * Recursively applies [factory] to the children of [node].
     *
     * The children are iterated over a snapshot (`childNodes.toList()`), so replacing a direct child does not cause a
     * concurrent modification. If a replacement is installed, the walk recurses into the replacement so its children
     * are substituted as well. A `null` substitution leaves the original node and its subtree in place.
     */
    private fun replace(node: Node, factory: SubstitutionFactory) {
        for (childNode in node.childNodes.toList()) {
            if (!factory.replacable(childNode)) {
                replace(childNode, factory)
                continue
            }
            val substitution = factory.substitutionOf(childNode)
            if (substitution == null) {
                replace(childNode, factory)
                continue
            }
            val installed = substitution === childNode || node.replace(childNode, substitution)
            replace(if (installed) substitution else childNode, factory)
        }
    }

    /**
     * Decides which nodes of a cloned template are substituted.
     *
     * Example:
     * ```kotlin
     * val factory = object : JavaTemplate.SubstitutionFactory {
     *     override fun replacable(node: Node) = node is SimpleName && node.asString() == "x"
     *     override fun substitutionOf(node: Node): Node? = SimpleName("y")
     * }
     * ```
     */
    interface SubstitutionFactory {
        /** Returns whether [node] should be replaced. */
        fun replacable(node: Node): Boolean

        /**
         * Returns the replacement for [node], or `null` to leave [node] unchanged.
         *
         * The replacement may either be the same node after an in-place update or a detached node that the caller
         * installs in [node]'s position.
         */
        fun substitutionOf(node: Node): Node?
    }

    /**
     * Replaces simple names according to a string map. The map is copied, so later mutations of the constructor
     * argument do not affect this substitution.
     *
     * Example:
     * ```kotlin
     * val substitution = JavaTemplate.IdentifierSubstitution(mapOf("oldName" to "newName"))
     * substitution.add("another", "replacement")
     * ```
     */
    class IdentifierSubstitution @JvmOverloads constructor(map: Map<String, String> = emptyMap()) : SubstitutionFactory {
        private val map: MutableMap<String, String> = map.toMutableMap()

        /** Adds or replaces a simple-name mapping. */
        fun add(name: String, newName: String) {
            map[name] = newName
        }

        override fun replacable(node: Node): Boolean = node is SimpleName && map.containsKey(node.asString())

        override fun substitutionOf(node: Node): Node? {
            if (node !is SimpleName) return null
            val replacement = map[node.asString()] ?: return null
            node.setIdentifier(replacement)
            return node
        }
    }

    /**
     * Parsing entry points for templates.
     *
     * Example:
     * ```kotlin
     * val block = JavaTemplate.fromBlock("{ return 1; }")
     * val statement = JavaTemplate.fromStatement("int x = 1;")
     * ```
     */
    companion object {
        /** Creates a template from a Java block, e.g. `{ int x = 1; }`. */
        fun fromBlock(javaCode: String): JavaTemplate<BlockStmt> = JavaTemplate(StaticJavaParser.parseBlock(javaCode))

        /** Creates a template from a Java statement, e.g. `return 1;`. */
        fun fromStatement(javaCode: String): JavaTemplate<Statement> = JavaTemplate(StaticJavaParser.parseStatement(javaCode))

        /** Creates a template from a type declaration, e.g. `class A {}`. */
        fun fromType(javaCode: String): JavaTemplate<TypeDeclaration<*>> = JavaTemplate(StaticJavaParser.parseTypeDeclaration(javaCode))

        /** Creates a template from a body declaration, e.g. `int field;`. */
        fun fromBodyDecl(javaCode: String): JavaTemplate<BodyDeclaration<*>> = JavaTemplate(StaticJavaParser.parseBodyDeclaration(javaCode))
    }
}
