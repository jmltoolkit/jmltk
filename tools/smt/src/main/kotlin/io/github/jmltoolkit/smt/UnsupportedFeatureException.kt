/* This file is part of jmltoolkit project - https://github.com/jmltoolkit
 * jmltk is licensed under the Lesser GNU General Public License Version 2 and Apache License
 * SPDX-License-Identifier: LGPL-3.0-or-later Apache-2.0
 */
package io.github.jmltoolkit.smt

import com.github.javaparser.Range

/**
 * Raised when the SMT expression translator encounters a JML/Java construct it
 * cannot encode soundly (for example aggregate quantifiers or non-primitive casts).
 *
 * Extends [UnsupportedOperationException] so callers that guard unsupported
 * constructs with that type keep working.
 */
class UnsupportedFeatureException(
    message: String,
    val range: Range? = null,
    cause: Throwable? = null,
) : UnsupportedOperationException(message, cause)
