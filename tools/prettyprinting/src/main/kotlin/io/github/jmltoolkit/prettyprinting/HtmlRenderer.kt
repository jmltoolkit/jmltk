/* This file is part of jmltoolkit project - https://github.com/jmltoolkit
 * jmltk is licensed under the Lesser GNU General Public License Version 2 and Apache License
 * SPDX-License-Identifier: LGPL-3.0-or-later Apache-2.0
 */
package io.github.jmltoolkit.prettyprinting

/** HTML renderer using Pygments class names. No CSS is bundled. */
class HtmlRenderer {
    fun renderFragment(
        spans: List<Span>,
        lineSeparator: String = "\n",
    ): String {
        val body =
            buildString {
                for (span in spans) {
                    val escaped = escape(span.text)
                    if (span.style == StyleClass.TEXT) {
                        append(escaped)
                    } else {
                        append("<span class=\"")
                        append(span.style.cssClass)
                        append("\">")
                        append(escaped)
                        append("</span>")
                    }
                }
            }
        return "<pre class=\"highlight\"><code>$body</code></pre>$lineSeparator"
    }

    fun renderDocument(
        fragment: String,
        css: String?,
        lineSeparator: String = "\n",
    ): String =
        buildString {
            append("<!DOCTYPE html>").append(lineSeparator)
            append("<html>").append(lineSeparator)
            append("<head>").append(lineSeparator)
            append("<meta charset=\"utf-8\">").append(lineSeparator)
            if (css != null) {
                append("<style>").append(lineSeparator)
                append(css)
                append(lineSeparator).append("</style>").append(lineSeparator)
            }
            append("</head>").append(lineSeparator)
            append("<body>").append(lineSeparator)
            append(fragment)
            append("</body>").append(lineSeparator)
            append("</html>").append(lineSeparator)
        }

    private fun escape(text: String): String =
        text.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;")
}
