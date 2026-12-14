/* This file is part of jmltoolkit project - https://github.com/jmltoolkit
 * jmltk is licensed under the Lesser GNU General Public License Version 2 and Apache License
 * SPDX-License-Identifier: LGPL-3.0-or-later Apache-2.0
 */
package io.github.jmltoolkit.lsp

import io.github.jmltoolkit.lsp.actions.LspAction
import java.util.ServiceLoader

/**
 * The action registry the server uses, for tests that exercise collectors or
 * commands directly instead of going through an initialized [JmlLanguageServer].
 */
internal val testActions: List<LspAction> by lazy {
    ServiceLoader.load(LspAction::class.java).toList()
}
