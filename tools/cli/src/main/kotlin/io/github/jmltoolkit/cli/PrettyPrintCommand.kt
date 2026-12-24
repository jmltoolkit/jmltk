/* This file is part of jmltoolkit project - https://github.com/jmltoolkit
 * jmltk is licensed under the Lesser GNU General Public License Version 2 and Apache License
 * SPDX-License-Identifier: LGPL-3.0-or-later Apache-2.0
 */
package io.github.jmltoolkit.cli

import io.github.jmltoolkit.prettyprinting.PpCommand

/**
 * Pretty-prints or syntax-highlights Java/JML source as the `jmltk format` subcommand.
 *
 * Example:
 * ```bash
 * jmltk format -p Example.java
 * ```
 */
class PrettyPrintCommand : PpCommand(name = "format")
