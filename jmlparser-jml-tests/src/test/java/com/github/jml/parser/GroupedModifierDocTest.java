/* This file is part of jmltoolkit project - https://github.com/jmltoolkit
 * jmltk is licensed under the Lesser GNU General Public License Version 2 and Apache License
 * SPDX-License-Identifier: LGPL-3.0-or-later Apache-2.0
 */
package com.github.jml.parser;

import com.github.javaparser.JavaParser;
import com.github.javaparser.ParserConfiguration;
import com.github.javaparser.ast.CompilationUnit;
import com.github.javaparser.ast.Modifier;
import com.github.javaparser.ast.body.FieldDeclaration;
import com.github.javaparser.ast.jml.body.JmlClassExprDeclaration;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Regression tests for issue #167: a modifier-only JML doc grouped with a preceding
 * class-level doc must stay with the following field instead of being attached to the
 * declaration produced by the earlier doc.
 */
class GroupedModifierDocTest {

    private final JavaParser parser = new JavaParser(new ParserConfiguration().setProcessJml(true));

    private CompilationUnit parse(String source) {
        var result = parser.parse(source);
        assertThat(result.getProblems()).isEmpty();
        return result.getResult().orElseThrow();
    }

    @Test
    void groupedSpecPublicDocStaysWithTheFollowingField() {
        CompilationUnit cu = parse("""
                class A {
                    //@ public invariant true;

                    /*@ spec_public */ private int value;
                }
                """);

        FieldDeclaration field = cu.findAll(FieldDeclaration.class).getFirst();
        assertThat(field.getModifiers())
                .extracting(Modifier::getKeyword)
                .containsExactlyInAnyOrder(Modifier.DefaultKeyword.PRIVATE, Modifier.DefaultKeyword.JML_SPEC_PUBLIC);

        JmlClassExprDeclaration invariant =
                cu.findAll(JmlClassExprDeclaration.class).getFirst();
        assertThat(invariant.getModifiers())
                .extracting(Modifier::getKeyword)
                .doesNotContain(Modifier.DefaultKeyword.JML_SPEC_PUBLIC);
    }

    @Test
    void groupedNullableDocStaysWithTheFollowingField() {
        CompilationUnit cu = parse("""
                class A {
                    //@ public invariant true;
                    /*@ nullable */ private Object value;
                }
                """);

        FieldDeclaration field = cu.findAll(FieldDeclaration.class).getFirst();
        assertThat(field.getModifiers())
                .extracting(Modifier::getKeyword)
                .contains(Modifier.DefaultKeyword.JML_NULLABLE);

        JmlClassExprDeclaration invariant =
                cu.findAll(JmlClassExprDeclaration.class).getFirst();
        assertThat(invariant.getModifiers())
                .extracting(Modifier::getKeyword)
                .doesNotContain(Modifier.DefaultKeyword.JML_NULLABLE);
    }

    @Test
    void standaloneModifierDocStillAttachesToTheField() {
        CompilationUnit cu = parse("""
                class A {
                    /*@ spec_public */ private int value;
                }
                """);

        FieldDeclaration field = cu.findAll(FieldDeclaration.class).getFirst();
        assertThat(field.getModifiers())
                .extracting(Modifier::getKeyword)
                .containsExactlyInAnyOrder(Modifier.DefaultKeyword.PRIVATE, Modifier.DefaultKeyword.JML_SPEC_PUBLIC);
    }
}
