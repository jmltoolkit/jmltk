/* This file is part of jmltoolkit project - https://github.com/jmltoolkit
 * jmltk is licensed under the Lesser GNU General Public License Version 2 and Apache License
 * SPDX-License-Identifier: LGPL-3.0-or-later Apache-2.0
 */
package com.github.jml.parser;

import com.github.javaparser.JavaParser;
import com.github.javaparser.ParserConfiguration;
import com.github.javaparser.ast.CompilationUnit;
import com.github.javaparser.ast.body.ClassOrInterfaceDeclaration;
import com.github.javaparser.ast.jml.body.JmlFieldDeclaration;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Regression test for the member order of class-level ghost fields (issue #116): several ghost fields declared in
 * consecutive JML line comments must keep their source order in {@link ClassOrInterfaceDeclaration#getMembers()}, just
 * like ordinary fields.
 */
class GhostFieldOrderTest {

    private final JavaParser javaParser = new JavaParser(new ParserConfiguration().setProcessJml(true));

    @Test
    void classLevelGhostFieldsKeepSourceOrder() {
        var result = javaParser.parse("""
                class LinkedList {
                    private final int head;
                    private final /*@nullable@*/ LinkedList tail;
                    private final int length;

                    //@ public final ghost \\seq seq;
                    //@ public final ghost \\locset repr;
                }
                """);

        assertThat(result.isSuccessful()).isTrue();
        CompilationUnit cu = result.getResult().orElseThrow();
        ClassOrInterfaceDeclaration type = cu.getClassByName("LinkedList").orElseThrow();

        assertThat(type.getMembers())
                .filteredOn(JmlFieldDeclaration.class::isInstance)
                .extracting(member ->
                        member.asJmlFieldDeclaration().getDecl().getVariable(0).getNameAsString())
                .containsExactly("seq", "repr");
    }
}
