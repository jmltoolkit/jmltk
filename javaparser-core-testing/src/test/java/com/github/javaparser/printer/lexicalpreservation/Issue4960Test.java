/* This file is part of jmltoolkit project - https://github.com/jmltoolkit
 * jmltk is licensed under the Lesser GNU General Public License Version 2 and Apache License
 * SPDX-License-Identifier: LGPL-3.0-or-later Apache-2.0
 */
package com.github.javaparser.printer.lexicalpreservation;

import org.junit.jupiter.api.Test;

import static com.github.javaparser.utils.TestUtils.assertEqualsStringIgnoringEol;
import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * Verifies that a trailing line comment (the one whose attribution is fixed for
 * issue #4960) survives a {@link LexicalPreservingPrinter} round-trip unchanged
 * in the positions the issue cares about: after the last parameter, after the
 * closing parenthesis, after a statement and after an enum constant. These are
 * explicit assertions rather than coverage left to chance.
 */
public class Issue4960Test extends AbstractLexicalPreservingTest {

    private String roundTrip(String code) {
        considerCode(code);
        return LexicalPreservingPrinter.print(cu);
    }

    @Test
    void lppPreservesTrailingCommentAfterLastParameter() {
        String code = "class C {\n" + "    void a(int a //something\n" + "        ) {}\n" + "}\n";
        assertEquals(code, roundTrip(code));
    }

    @Test
    void lppPreservesTrailingCommentAfterClosingParen() {
        String code = "class C {\n" + "    void a(int a) //something\n" + "    {}\n" + "}\n";
        assertEquals(code, roundTrip(code));
    }

    @Test
    void lppPreservesTrailingCommentAfterStatement() {
        String code = "class C {\n" + "    void a() {\n" + "        int x = 1; //something\n" + "    }\n" + "}\n";
        assertEquals(code, roundTrip(code));
    }

    @Test
    void lppPreservesTrailingCommentAfterEnumConstant() {
        String code = "enum E {\n" + "    A, //something\n" + "    B;\n" + "}\n";
        assertEquals(code, roundTrip(code));
    }

    @Test
    void lppPreservesCommentAfterLastParameterWithTwoParameters() {
        // A line comment after the last of several parameters: it must not be
        // duplicated onto the earlier parameter during the round-trip.
        String code = "class C {\n" + "    void a(int a, int b //something\n" + "        ) {}\n" + "}\n";
        String printed = roundTrip(code);
        assertEqualsStringIgnoringEol(code, printed);
        assertEquals(1, countOccurrences(printed, "//something"));
    }

    private static int countOccurrences(String haystack, String needle) {
        int count = 0;
        int from = 0;
        while (true) {
            int idx = haystack.indexOf(needle, from);
            if (idx < 0) {
                break;
            }
            count++;
            from = idx + needle.length();
        }
        return count;
    }
}
