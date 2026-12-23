/* This file is part of jmltoolkit project - https://github.com/jmltoolkit
 * jmltk is licensed under the Lesser GNU General Public License Version 2 and Apache License
 * SPDX-License-Identifier: LGPL-3.0-or-later Apache-2.0
 */
package io.github.jmltoolkit.redux

import com.github.javaparser.ast.Node
import java.util.ServiceLoader

/**
 * Applies a configured sequence of [Transformer]s to AST nodes.
 *
 * ```kotlin
 * val config = ReduxConfig().apply { disable(LambdaReplacer::class.java) }
 * val result = ReduxFacade.create(config).apply(listOf(cu))
 * ```
 *
 * @author Alexander Weigl
 * @version 1 (12/29/21)
 */
class ReduxFacade(private val config: ReduxConfig) {
    private val transformers: MutableList<Transformer> = ArrayList()

    /**
     * Creates a facade with an explicit list of transformers (not filtered by [config]).
     */
    constructor(config: ReduxConfig, transformers: List<Transformer>) : this(config) {
        this.transformers.addAll(transformers)
    }

    /**
     * Applies every transformer in order to every node and returns the transformed roots.
     */
    fun apply(nodes: List<Node>): List<Node> {
        val result: MutableList<Node> = ArrayList(nodes.size)
        for (node in nodes) {
            var current = node
            for (transformer in transformers) {
                current = transformer.apply(current)
            }
            result.add(current)
        }
        return result
    }

    companion object {
        /**
         * Creates a facade from the transformers discovered through [ServiceLoader], skipping
         * those whose class name is disabled in [config].
         */
        fun create(config: ReduxConfig): ReduxFacade {
            val sl = ServiceLoader.load(Transformer::class.java)
            return ReduxFacade(config, sl.filter { config.isEnabled(it.javaClass.name) })
        }
    }
}
