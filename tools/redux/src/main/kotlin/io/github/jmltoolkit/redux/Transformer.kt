/* This file is part of jmltoolkit project - https://github.com/jmltoolkit
 * jmltk is licensed under the Lesser GNU General Public License Version 2 and Apache License
 * SPDX-License-Identifier: LGPL-3.0-or-later Apache-2.0
 */
package io.github.jmltoolkit.redux

import com.github.javaparser.ast.Node

/**
 * An AST transformation applied by [ReduxFacade].
 *
 * ```kotlin
 * val transformer = object : Transformer {
 *     override fun apply(a: Node): Node = a
 * }
 * ```
 *
 * @author Alexander Weigl
 * @version 1 (11.02.23)
 */
interface Transformer {
    /**
     * Returns the transformed root, which may be [a] itself or a replacement node.
     */
    fun apply(a: Node): Node
}
