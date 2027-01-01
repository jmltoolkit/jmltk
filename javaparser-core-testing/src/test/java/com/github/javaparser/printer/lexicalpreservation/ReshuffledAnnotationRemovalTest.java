/* This file is part of jmltoolkit project - https://github.com/jmltoolkit
 * jmltk is licensed under the Lesser GNU General Public License Version 2 and Apache License
 * SPDX-License-Identifier: LGPL-3.0-or-later Apache-2.0
 */
package com.github.javaparser.printer.lexicalpreservation;

import com.github.javaparser.ast.body.MethodDeclaration;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import static org.junit.jupiter.api.Assertions.assertEquals;

/*
 * Annotations and modifiers are printed through a CsmMix, so removing an annotation produces a reshuffled
 * difference. The annotation following the removed one must be kept in place, whatever the line separator.
 */
class ReshuffledAnnotationRemovalTest extends AbstractLexicalPreservingTest {

    private MethodDeclaration method() {
        return cu.findFirst(MethodDeclaration.class).get();
    }

    @ParameterizedTest
    @ValueSource(strings = {"\n", "\r\n"})
    void removingFirstAnnotationKeepsNextAnnotationAfterModifierInPlace(String eol) {
        considerCode("class X {" + eol + "    @A" + eol + "    public @B void method() {}" + eol + "}");

        method().getAnnotations().remove(0);

        assertEquals(
                "class X {" + eol + "    public @B void method() {}" + eol + "}", LexicalPreservingPrinter.print(cu));
    }

    @ParameterizedTest
    @ValueSource(strings = {"\n", "\r\n"})
    void removingFirstAnnotationKeepsCommentOfNextAnnotation(String eol) {
        considerCode("class X {" + eol + "    @Deprecated" + eol + "    // keep me" + eol
                + "    @SuppressWarnings(\"all\")" + eol + "    void method() {}" + eol + "}");

        method().getAnnotations().remove(0);

        assertEquals(
                "class X {" + eol + "    // keep me" + eol + "    @SuppressWarnings(\"all\")" + eol
                        + "    void method() {}" + eol + "}",
                LexicalPreservingPrinter.print(cu));
    }

    @ParameterizedTest
    @ValueSource(strings = {"\n", "\r\n"})
    void removingFirstAnnotationKeepsNextAnnotationLine(String eol) {
        considerCode("class X {" + eol + "    @Deprecated" + eol + "    @SuppressWarnings(\"all\")" + eol
                + "    void method() {}" + eol + "}");

        method().getAnnotations().remove(0);

        assertEquals(
                "class X {" + eol + "    @SuppressWarnings(\"all\")" + eol + "    void method() {}" + eol + "}",
                LexicalPreservingPrinter.print(cu));
    }

    @ParameterizedTest
    @ValueSource(strings = {"\n", "\r\n"})
    void removingAllAnnotationsKeepsMethodIndentation(String eol) {
        considerCode("class X {" + eol + "    @Deprecated" + eol + "    @SuppressWarnings(\"all\")" + eol
                + "    void method() {}" + eol + "}");

        method().getAnnotations().clear();

        assertEquals("class X {" + eol + "    void method() {}" + eol + "}", LexicalPreservingPrinter.print(cu));
    }
}
