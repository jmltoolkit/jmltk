/* This file is part of jmltoolkit project - https://github.com/jmltoolkit
 * jmltk is licensed under the Lesser GNU General Public License Version 2 and Apache License
 * SPDX-License-Identifier: LGPL-3.0-or-later Apache-2.0
 */
package io.github.jmltoolkit.jml2java

enum class TranslationMode {
    ASSUME,
    ASSERT,
    JAVA,
    DEMONIC;

    fun switchPolarity(): TranslationMode = when (this) {
            ASSERT -> ASSUME
            ASSUME -> ASSERT
            else -> this
        }
}
