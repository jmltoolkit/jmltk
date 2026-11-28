/* This file is part of jmltoolkit project - https://github.com/jmltoolkit
 * jmltk is licensed under the Lesser GNU General Public License Version 2 and Apache License
 * SPDX-License-Identifier: LGPL-3.0-or-later Apache-2.0
 */
package io.github.jmltoolkit.stat

import com.github.javaparser.ast.Modifier
import com.github.javaparser.ast.Node
import com.github.javaparser.ast.body.MethodDeclaration
import com.github.javaparser.ast.body.TypeDeclaration
import com.github.javaparser.ast.expr.MethodCallExpr
import com.github.javaparser.ast.stmt.BlockStmt

internal data class ModelMethodUsage(
    val definitions: Int,
    val usages: Int,
    val unused: Int,
)

/** Counts model-method definitions and their simple-name usages inside JML specifications. */
internal object ModelMethodUsageAnalyzer {
    fun analyze(type: TypeDeclaration<*>): ModelMethodUsage {
        val modelMethods =
            type.findAll(MethodDeclaration::class.java).filter {
                it.hasModifier(Modifier.DefaultKeyword.JML_MODEL) && nearestType(it) === type
            }
        val names = modelMethods.map { it.nameAsString }.toSet()
        val calls =
            type.findAll(MethodCallExpr::class.java).filter {
                it.nameAsString in names && nearestType(it) === type && inSpecification(it)
            }
        val unused = modelMethods.count { method -> calls.none { it.nameAsString == method.nameAsString } }
        return ModelMethodUsage(modelMethods.size, calls.size, unused)
    }

    private fun inSpecification(node: Node): Boolean {
        var current = node.parentNode.orElse(null)
        while (current != null) {
            if (isJmlNode(current)) return true
            if (current is BlockStmt) return false
            current = current.parentNode.orElse(null)
        }
        return false
    }

    private fun isJmlNode(node: Node): Boolean =
        node.javaClass.packageName.startsWith("com.github.javaparser.ast.jml")

    private fun nearestType(node: Node): TypeDeclaration<*>? {
        var current = node.parentNode.orElse(null)
        while (current != null) {
            if (current is TypeDeclaration<*>) return current
            current = current.parentNode.orElse(null)
        }
        return null
    }
}
