/* This file is part of jmltoolkit project - https://github.com/jmltoolkit
 * jmltk is licensed under the Lesser GNU General Public License Version 2 and Apache License
 * SPDX-License-Identifier: LGPL-3.0-or-later Apache-2.0
 */
package com.github.javaparser;

import com.github.javaparser.ast.CompilationUnit;
import com.github.javaparser.ast.comments.CommentsCollection;
import com.github.javaparser.utils.LineSeparator;
import com.github.javaparser.utils.TestParser;
import org.junit.jupiter.api.Test;

import java.io.IOException;

import static com.github.javaparser.utils.TestUtils.assertEqualToTextResourceNoEol;
import static com.github.javaparser.utils.TestUtils.assertEqualsStringIgnoringEol;
import static org.junit.jupiter.api.Assertions.assertEquals;

class CommentsInserterTest {
    private String makeFilename(String sampleName) {
        return "com/github/javaparser/issue_samples/" + sampleName + ".java.txt";
    }

    private String makeExpectedFilename(String sampleName) {
        return "/com/github/javaparser/issue_samples/" + sampleName + ".java.expected.txt";
    }

    private ParseResult<CompilationUnit> parseSample(String sampleName) throws IOException {
        Provider p = Providers.resourceProvider(makeFilename(sampleName));
        return new JavaParser().parse(ParseStart.COMPILATION_UNIT, p);
    }

    /**
     * Issue: "When there is a String constant "\\" compilationUnit ignores all further comments"
     */
    @Test
    void issue290() throws IOException {
        ParseResult<CompilationUnit> result = this.parseSample("Issue290");
        CommentsCollection cc = result.getCommentsCollection().get();
        assertEquals(1, cc.getLineComments().size());
        assertEquals(1, cc.getJavadocComments().size());
    }

    @Test
    void issue624() throws IOException {
        this.parseSample("Issue624");
        // Should not fail
    }

    @Test
    void attributesCommentsToSiblingDeclarationsAndTrailingLineComments() {
        CompilationUnit cu = TestParser.parseCompilationUnit("class A {\n"
                + "    // first field\n"
                + "    int a;\n"
                + "    // second field\n"
                + "    int b;\n"
                + "    // method\n"
                + "    void m() {}\n"
                + "    int c; // trailing\n"
                + "}\n");

        var fields = cu.findAll(com.github.javaparser.ast.body.FieldDeclaration.class);
        assertEquals(" first field", fields.get(0).getComment().orElseThrow().getContent());
        assertEquals(" second field", fields.get(1).getComment().orElseThrow().getContent());
        assertEquals(" trailing", fields.get(2).getComment().orElseThrow().getContent());
        var method = cu.findFirst(com.github.javaparser.ast.body.MethodDeclaration.class)
                .orElseThrow();
        assertEquals(" method", method.getComment().orElseThrow().getContent());
    }

    @Test
    void issue200EnumConstantsWithCommentsForceVerticalAlignment() {
        CompilationUnit cu =
                TestParser.parseCompilationUnit("public enum X {" + LineSeparator.SYSTEM + "    /** const1 javadoc */"
                        + LineSeparator.SYSTEM + "    BORDER_CONSTANT,"
                        + LineSeparator.SYSTEM + "    /** const2 javadoc */"
                        + LineSeparator.SYSTEM + "    ANOTHER_CONSTANT"
                        + LineSeparator.SYSTEM + "}");
        assertEqualsStringIgnoringEol(
                "public enum X {\n" + "\n"
                        + "    /**\n"
                        + "     * const1 javadoc\n"
                        + "     */\n"
                        + "    BORDER_CONSTANT,\n"
                        + "    /**\n"
                        + "     * const2 javadoc\n"
                        + "     */\n"
                        + "    ANOTHER_CONSTANT\n"
                        + "}\n",
                cu.toString());
    }

    @Test
    void issue234LosingCommentsInArrayInitializerExpr() {
        CompilationUnit cu = TestParser.parseCompilationUnit("@Anno(stuff={" + LineSeparator.SYSTEM + "    // Just,"
                + LineSeparator.SYSTEM + "    // an,"
                + LineSeparator.SYSTEM + "    // example"
                + LineSeparator.SYSTEM + "})"
                + LineSeparator.SYSTEM + "class ABC {"
                + LineSeparator.SYSTEM + ""
                + LineSeparator.SYSTEM + "}");

        assertEqualsStringIgnoringEol(
                "@Anno(stuff = {// Just,\n" + "// an,\n" + "// example\n" + "})\n" + "class ABC {\n" + "}\n",
                cu.toString());
    }

    @Test
    void issue412() throws IOException {
        CompilationUnit cu = parseSample("Issue412").getResult().get();
        assertEqualToTextResourceNoEol(makeExpectedFilename("Issue412"), cu.toString());
    }
}
