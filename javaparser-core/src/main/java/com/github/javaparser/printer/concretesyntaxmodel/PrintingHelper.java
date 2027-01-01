/* This file is part of jmltoolkit project - https://github.com/jmltoolkit
 * jmltk is licensed under the Lesser GNU General Public License Version 2 and Apache License
 * SPDX-License-Identifier: LGPL-3.0-or-later Apache-2.0
 */
package com.github.javaparser.printer.concretesyntaxmodel;

import com.github.javaparser.printer.Stringable;

import java.util.Locale;

class PrintingHelper {

    static String printToString(Object value) {
        if (value instanceof Stringable) {
            return ((Stringable) value).asString();
        }
        if (value instanceof Enum) {
            return ((Enum) value).name().toLowerCase(Locale.ROOT);
        } else {
            if (value != null) {
                return value.toString();
            }
        }
        return "";
    }
}
