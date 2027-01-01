/* This file is part of jmltoolkit project - https://github.com/jmltoolkit
 * jmltk is licensed under the Lesser GNU General Public License Version 2 and Apache License
 * SPDX-License-Identifier: LGPL-3.0-or-later Apache-2.0
 */
package com.github.javaparser.ast.expr;

import org.junit.jupiter.api.Test;

import static com.github.javaparser.utils.TestParser.parseExpression;
import static com.github.javaparser.utils.TestParser.parseStatement;
import static java.util.Arrays.asList;
import static java.util.stream.Collectors.toList;
import static org.junit.jupiter.api.Assertions.assertEquals;

class TextBlockLiteralExprTest {
    @Test
    void htmlExample() {
        TextBlockLiteralExpr textBlock = parseStatement("String html = \"\"\"\n" + "              <html>\n"
                        + "                  <body>\n"
                        + "                      <p>Hello, world</p>\n"
                        + "                  </body>\n"
                        + "              </html>\n"
                        + "              \"\"\";")
                .findFirst(TextBlockLiteralExpr.class)
                .get();

        assertEquals(
                "              <html>\n" + "                  <body>\n"
                        + "                      <p>Hello, world</p>\n"
                        + "                  </body>\n"
                        + "              </html>\n"
                        + "              ",
                textBlock.getValue());

        assertEquals(
                asList("<html>", "    <body>", "        <p>Hello, world</p>", "    </body>", "</html>", ""),
                textBlock.stripIndentOfLines().collect(toList()));

        assertEquals(
                "<html>\n" + "    <body>\n" + "        <p>Hello, world</p>\n" + "    </body>\n" + "</html>\n",
                textBlock.stripIndent());

        assertEquals(
                "<html>\n" + "    <body>\n" + "        <p>Hello, world</p>\n" + "    </body>\n" + "</html>\n",
                textBlock.translateEscapes());
    }

    @Test
    void htmlExampleWithEndAllToTheLeft() {
        TextBlockLiteralExpr textBlock = parseStatement("String html = \"\"\"\n" + "              <html>\n"
                        + "                  <body>\n"
                        + "                      <p>Hello, world</p>\n"
                        + "                  </body>\n"
                        + "              </html>\n"
                        + "\"\"\";")
                .findFirst(TextBlockLiteralExpr.class)
                .get();

        assertEquals(
                "              <html>\n" + "                  <body>\n"
                        + "                      <p>Hello, world</p>\n"
                        + "                  </body>\n"
                        + "              </html>\n",
                textBlock.translateEscapes());
    }

    @Test
    void htmlExampleWithEndALittleToTheLeft() {
        TextBlockLiteralExpr textBlock = parseStatement("String html = \"\"\"\n" + "              <html>\n"
                        + "                  <body>\n"
                        + "                      <p>Hello, world</p>\n"
                        + "                  </body>\n"
                        + "              </html>\n"
                        + "        \"\"\";")
                .findFirst(TextBlockLiteralExpr.class)
                .get();

        assertEquals(
                "      <html>\n" + "          <body>\n"
                        + "              <p>Hello, world</p>\n"
                        + "          </body>\n"
                        + "      </html>\n",
                textBlock.translateEscapes());
    }

    @Test
    void htmlExampleWithEndALittleToTheRight() {
        TextBlockLiteralExpr textBlock = parseStatement("String html = \"\"\"\n" + "              <html>\n"
                        + "                  <body>\n"
                        + "                      <p>Hello, world</p>\n"
                        + "                  </body>\n"
                        + "              </html>\n"
                        + "                  \"\"\";")
                .findFirst(TextBlockLiteralExpr.class)
                .get();

        assertEquals(
                "<html>\n" + "    <body>\n" + "        <p>Hello, world</p>\n" + "    </body>\n" + "</html>\n",
                textBlock.translateEscapes());
    }

    @Test
    void itIsLegalToUseDoubleQuoteFreelyInsideATextBlock() {
        parseStatement("String story = \"\"\"\n" + "    \"When I use a word,\" Humpty Dumpty said,\n"
                + "    in rather a scornful tone, \"it means just what I\n"
                + "    choose it to mean - neither more nor less.\"\n"
                + "    \"The question is,\" said Alice, \"whether you\n"
                + "    can make words mean so many different things.\"\n"
                + "    \"The question is,\" said Humpty Dumpty,\n"
                + "    \"which is to be master - that's all.\"\n"
                + "    \"\"\";");
    }

    @Test
    void sequencesOfThreeDoubleQuotesNeedAtLeastOneEscaped() {
        TextBlockLiteralExpr textBlock = parseStatement("String code = \n" + "    \"\"\"\n"
                        + "    String text = \\\"\"\"\n"
                        + "        A text block inside a text block\n"
                        + "    \\\"\"\";\n"
                        + "    \"\"\";")
                .findFirst(TextBlockLiteralExpr.class)
                .get();

        assertEquals(
                "String text = \"\"\"\n" + "    A text block inside a text block\n" + "\"\"\";\n",
                textBlock.translateEscapes());
    }

    @Test
    void concatenatingTextBlocks() {
        parseStatement("String code = \"public void print(Object o) {\" +\n" + "              \"\"\"\n"
                + "                  System.out.println(Objects.toString(o));\n"
                + "              }\n"
                + "              \"\"\";");
    }

    @Test
    void forceTrailingWhitespace() {
        TextBlockLiteralExpr textBlock = parseStatement("String code = \"\"\"\n" + "The quick brown fox\\040\\040\n"
                        + "jumps over the lazy dog\n"
                        + "\"\"\";")
                .findFirst(TextBlockLiteralExpr.class)
                .get();

        assertEquals("The quick brown fox  \n" + "jumps over the lazy dog\n", textBlock.translateEscapes());
    }

    @Test
    void escapeLineTerminator() {
        TextBlockLiteralExpr textBlock = parseStatement("String text = \"\"\"\n"
                        + "                Lorem ipsum dolor sit amet, consectetur adipiscing \\\n"
                        + "                elit, sed do eiusmod tempor incididunt ut labore \\\n"
                        + "                et dolore magna aliqua.\\\n"
                        + "                \"\"\";")
                .findFirst(TextBlockLiteralExpr.class)
                .get();

        assertEquals(
                "Lorem ipsum dolor sit amet, consectetur adipiscing "
                        + "elit, sed do eiusmod tempor incididunt ut labore "
                        + "et dolore magna aliqua.",
                textBlock.translateEscapes());
    }

    @Test
    void escapeSpace() {
        TextBlockLiteralExpr textBlock = parseStatement("String colors = \"\"\"\n" + "    red  \\s\n"
                        + "    green\\s\n"
                        + "    blue \\s\n"
                        + "    \"\"\";")
                .findFirst(TextBlockLiteralExpr.class)
                .get();

        assertEquals("red   \n" + "green \n" + "blue  \n", textBlock.translateEscapes());
    }

    @Test
    void whiteSpaceLineShorterThanMiniumCommonPrefix() {
        TextBlockLiteralExpr textBlock = parseStatement(
                        "String text = \"\"\"\n" + " \n" + "  Hello\n" + "  World\"\"\";")
                .findFirst(TextBlockLiteralExpr.class)
                .get();
        assertEquals("\nHello\n" + "World", textBlock.translateEscapes());
    }

    @Test
    void unicodeEscapesAreTranslatedBeforeWhiteSpaceIsRemoved() {
        // JLS 3.3, 3.10.6: the incidental white space can contain a Unicode escape
        TextBlockLiteralExpr textBlock = parseExpression("\"\"\"\n\\u0020 a\\u0020\n  b\\u005cn\"\"\"");
        assertEquals("a\nb\n", textBlock.asString());
    }

    @Test
    void whiteSpaceBehindOpeningDelimiter() {
        TextBlockLiteralExpr textBlock = parseExpression("\"\"\" \t\f\n  a\"\"\"");
        assertEquals("a", textBlock.asString());
    }

    @Test
    void onlyCarriageReturnAndLineFeedAreLineTerminators() {
        // JLS 3.4
        TextBlockLiteralExpr textBlock = parseExpression("\"\"\"\n  a\f\u2028 b\r\n  c\"\"\"");
        assertEquals("a\f\u2028 b\nc", textBlock.asString());
    }

    /**
     * Regression test for <a href="https://github.com/javaparser/javaparser/issues/4894">issue #4894</a>.
     * <p>
     * A text block whose last content characters before the closing {@code """} are an
     * escaped backslash ({@code \\}) on a separate line must parse successfully.
     */
    @Test
    void textBlockEndingInDoubleBackslashOnSeparateLineParses() {
        TextBlockLiteralExpr textBlock = parseExpression("\"\"\"\n" + "        foo\\\\\n" + "        \"\"\"");
        assertEquals("foo\\\n", textBlock.translateEscapes());
    }

    /**
     * Regression test for <a href="https://github.com/javaparser/javaparser/issues/4894">issue #4894</a>.
     * <p>
     * Canonical failing form: an escaped backslash ({@code \\}) sits immediately adjacent
     * to the closing {@code """} (no intervening newline)
     */
    @Test
    void textBlockEndingInDoubleBackslashAdjacentToCloserParses() {
        TextBlockLiteralExpr textBlock =
                parseExpression("\"\"\"\n" + "        arbitrary text\n" + "        \\\\\"\"\"");
        assertEquals("arbitrary text\n\\", textBlock.translateEscapes());
    }
}
