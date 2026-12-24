/* This file is part of jmltoolkit project - https://github.com/jmltoolkit
 * jmltk is licensed under the Lesser GNU General Public License Version 2 and Apache License
 * SPDX-License-Identifier: LGPL-3.0-or-later Apache-2.0
 */
package io.github.jmltoolkit.redux

import java.util.Collections
import java.util.LinkedHashSet

/**
 * Configuration for the Redux transformation pipeline, tracking disabled transformer class names.
 *
 * ```kotlin
 * val config = ReduxConfig()
 * config.disable(LambdaReplacer::class.java)
 * check(!config.isEnabled(LambdaReplacer::class.java.name))
 * ```
 */
class ReduxConfig {
    private val disabled: MutableSet<String> = LinkedHashSet()

    /**
     * Re-enables the transformer [clazz] (using its binary class name as the key).
     */
    fun enable(clazz: Class<*>) {
        disabled.remove(clazz.name)
    }

    /**
     * Disables the transformer [clazz] (using its binary class name as the key).
     */
    fun disable(clazz: Class<*>) {
        disabled.add(clazz.name)
    }

    /**
     * Returns an immutable snapshot of the disabled transformer class names.
     */
    fun getDisabled(): Set<String> = Collections.unmodifiableSet(LinkedHashSet(disabled))

    /**
     * Returns whether the transformer with the given class name is enabled.
     *
     * Example: `isEnabled("io.github.jmltoolkit.redux.LambdaReplacer")`.
     */
    fun isEnabled(clazz: String): Boolean = !disabled.contains(clazz)
}
