/* This file is part of jmltoolkit project - https://github.com/jmltoolkit
 * jmltk is licensed under the Lesser GNU General Public License Version 2 and Apache License
 * SPDX-License-Identifier: LGPL-3.0-or-later Apache-2.0
 */
package com.github.javaparser.issues;

import com.github.javaparser.JavaParserAdapter;
import com.github.javaparser.ParserConfiguration;
import com.github.javaparser.StaticJavaParser;
import com.github.javaparser.ast.CompilationUnit;
import com.github.javaparser.ast.stmt.SwitchStmt;
import com.github.javaparser.printer.lexicalpreservation.AbstractLexicalPreservingTest;
import com.github.javaparser.printer.lexicalpreservation.LexicalPreservingPrinter;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

public class Issue3113Test extends AbstractLexicalPreservingTest {
    @Test
    public void issue3113() {
        JavaParserAdapter parser = StaticJavaParser.newParserAdapter(
                new ParserConfiguration().setLanguageLevel(ParserConfiguration.LanguageLevel.JAVA_12));

        String originalSourceCode = "public class HelloWorld {\n" + "  public static void main(String[] args) {\n"
                + "      final int value = 2;\n"
                + "      String numericString;\n"
                + "      switch (value)\n"
                + "      {\n"
                + "       case 1 -> numericString = \"one\";\n"
                + "       default -> numericString = \"N/A\";\n"
                + "      }\n"
                + "      System.out.println(\"value:\" + value + \" as string: \" + numericString);\n"
                + "  }\n"
                + "}\n";

        CompilationUnit cu = parser.parse(originalSourceCode);
        LexicalPreservingPrinter.setup(cu);
        SwitchStmt expr = cu.findFirst(SwitchStmt.class).get();
        String modifiedSourceCode = LexicalPreservingPrinter.print(expr);
        assertEquals(
                "switch (value)\n" + "      {\n"
                        + "       case 1 -> numericString = \"one\";\n"
                        + "       default -> numericString = \"N/A\";\n"
                        + "      }",
                modifiedSourceCode);
    }
}
