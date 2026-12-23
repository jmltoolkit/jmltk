/* This file is part of jmltoolkit project - https://github.com/jmltoolkit
 * jmltk is licensed under the Lesser GNU General Public License Version 2 and Apache License
 * SPDX-License-Identifier: LGPL-3.0-or-later Apache-2.0
 */
package io.github.jmltoolkit.redux

import com.github.javaparser.StaticJavaParser
import com.github.javaparser.ast.expr.StringLiteralExpr
import com.github.javaparser.ast.jml.NodeWithContracts
import com.github.javaparser.ast.nodeTypes.NodeWithAnnotations
import javax.annotation.processing.Generated

/**
 * Adds a single-member `@javax.annotation.processing.Generated(text)` annotation to [node].
 *
 * ```kotlin
 * val clazz = ClassOrInterfaceDeclaration()
 * addGenerated(clazz, "MyTransformer")
 * ```
 *
 * @author Alexander Weigl
 * @version 1 (02.05.26)
 */
fun addGenerated(node: NodeWithAnnotations<*>, text: String) {
    node.addSingleMemberAnnotation(
        Generated::class.java.getName(),
        StringLiteralExpr(text)
    )
}

/**
 * Parses the JML method contract [spec] and attaches it to [node]; when [spec] is null nothing
 * is changed.
 *
 * ```kotlin
 * val method = MethodDeclaration()
 * attachContract(method, "requires true; ensures true;")
 * ```
 */
fun attachContract(node: NodeWithContracts<*>, spec: String?) {
    if (spec == null) return
    val specification = StaticJavaParser.parseJmlContract(spec)
    node.addContract(specification)
}
