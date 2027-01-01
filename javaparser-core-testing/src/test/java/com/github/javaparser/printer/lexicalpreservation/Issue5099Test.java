/* This file is part of jmltoolkit project - https://github.com/jmltoolkit
 * jmltk is licensed under the Lesser GNU General Public License Version 2 and Apache License
 * SPDX-License-Identifier: LGPL-3.0-or-later Apache-2.0
 */
package com.github.javaparser.printer.lexicalpreservation;

import com.github.javaparser.ast.body.MethodDeclaration;
import org.junit.jupiter.api.Test;

import static com.github.javaparser.utils.TestUtils.assertEqualsStringIgnoringEol;
import static org.junit.jupiter.api.Assertions.assertTrue;

class Issue5099Test extends AbstractLexicalPreservingTest {

    @Test
    void setJavadocCommentReplacesSingleLineMarkdownComment() {
        considerCode("package test;\n" + "public class Error\n"
                + "{\n"
                + "  /// dummy.\n"
                + "  public void x()\n"
                + "  { }\n"
                + "}\n");

        MethodDeclaration method = cu.findFirst(MethodDeclaration.class).get();
        method.setJavadocComment(" replacement");

        assertEqualsStringIgnoringEol(
                "package test;\n" + "public class Error\n"
                        + "{\n"
                        + "  /** replacement*/\n"
                        + "  public void x()\n"
                        + "  { }\n"
                        + "}\n",
                LexicalPreservingPrinter.print(cu));
    }

    @Test
    void removeJavaDocCommentKeepsMethodWithSingleLineMarkdownComment() {
        considerCode("package test;\n" + "public class Error\n"
                + "{\n"
                + "  /// dummy.\n"
                + "  public void x()\n"
                + "  { }\n"
                + "}\n");

        MethodDeclaration method = cu.findFirst(MethodDeclaration.class).get();
        assertTrue(method.removeJavaDocComment());

        assertEqualsStringIgnoringEol(
                "package test;\n" + "public class Error\n" + "{\n" + "  public void x()\n" + "  { }\n" + "}\n",
                LexicalPreservingPrinter.print(cu));
    }
}
