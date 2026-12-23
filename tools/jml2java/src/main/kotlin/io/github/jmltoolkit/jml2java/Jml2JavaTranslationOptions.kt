/* This file is part of jmltoolkit project - https://github.com/jmltoolkit
 * jmltk is licensed under the Lesser GNU General Public License Version 2 and Apache License
 * SPDX-License-Identifier: LGPL-3.0-or-later Apache-2.0
 */
package io.github.jmltoolkit.jml2java

/** Options for the contract-embedding translation. */
data class Jml2JavaTranslationOptions(
    val maxArraySize: Int = 5,
    val forceInliningMethods: Boolean = false,
)
