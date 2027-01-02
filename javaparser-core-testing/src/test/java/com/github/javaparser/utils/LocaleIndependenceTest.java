/* This file is part of jmltoolkit project - https://github.com/jmltoolkit
 * jmltk is licensed under the Lesser GNU General Public License Version 2 and Apache License
 * SPDX-License-Identifier: LGPL-3.0-or-later Apache-2.0
 */
package com.github.javaparser.utils;

import com.github.javaparser.ast.CompilationUnit;
import com.github.javaparser.ast.Modifier;
import com.github.javaparser.ast.body.FieldDeclaration;
import com.github.javaparser.ast.observer.ObservableProperty;
import com.github.javaparser.printer.lexicalpreservation.LexicalPreservingPrinter;
import com.github.javaparser.resolution.types.ResolvedPrimitiveType;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.Locale;

import static com.github.javaparser.StaticJavaParser.parse;
import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * JavaParser transforms Java identifiers and keywords with {@code toLowerCase()} /
 * {@code toUpperCase()} in a number of places. Those overloads use the default locale, and in a
 * Turkish locale {@code 'I'} lower-cases to {@code 'ı'} (dotless) and {@code 'i'} upper-cases to
 * {@code 'İ'} (dotted). Since these strings are Java source, not human-readable text, the
 * conversions must be locale-independent.
 *
 * <p>See issue 3018.
 */
class LocaleIndependenceTest {

    private static final Locale TURKISH = Locale.forLanguageTag("tr-TR");

    private Locale previousDefault;

    @BeforeEach
    void setTurkishLocale() {
        previousDefault = Locale.getDefault();
        Locale.setDefault(TURKISH);
    }

    @AfterEach
    void restoreLocale() {
        Locale.setDefault(previousDefault);
    }

    @Test
    void utilsCaseConversionsAreLocaleIndependent() {
        assertEquals("Int", Utils.capitalize("int"));
        assertEquals("int", Utils.decapitalize("Int"));
        assertEquals("isInterface", Utils.screamingToCamelCase("IS_INTERFACE"));
        assertEquals("IS_INTERFACE", Utils.camelCaseToScreaming("isInterface"));
    }

    @Test
    void observablePropertyNamesAreLocaleIndependent() {
        // camelCaseName() feeds the reflective getter lookup in ObservableProperty#getRawValue,
        // so a mangled name makes the property unreadable. 43 of the 104 constants contain an 'I'.
        assertEquals("annotations", ObservableProperty.ANNOTATIONS.camelCaseName());
        assertEquals("interface", ObservableProperty.INTERFACE.camelCaseName());
        assertEquals(ObservableProperty.ANNOTATIONS, ObservableProperty.fromCamelCaseName("annotations"));
    }

    @Test
    void observablePropertyValuesAreReadable() {
        CompilationUnit cu = parse("class A { }");
        assertEquals("[]", String.valueOf(ObservableProperty.ANNOTATIONS.getRawValue(cu.getType(0))));
    }

    @Test
    void lexicalPreservingPrinterWorksInAnyLocale() {
        CompilationUnit cu = parse("class A { void f(){} }");
        LexicalPreservingPrinter.setup(cu);
        cu.getType(0)
                .asClassOrInterfaceDeclaration()
                .getMethods()
                .get(0)
                .setModifiers(Modifier.DefaultKeyword.PUBLIC, Modifier.DefaultKeyword.STATIC);
        assertEquals("class A { public static void f(){} }", LexicalPreservingPrinter.print(cu));
    }

    @Test
    void generatedAccessorNamesAreLocaleIndependent() {
        CompilationUnit cu = parse("class A { int id; }");
        FieldDeclaration field =
                cu.getType(0).asClassOrInterfaceDeclaration().getFields().get(0);
        assertEquals("getId", field.createGetter().getNameAsString());
        assertEquals("setId", field.createSetter().getNameAsString());
    }

    @Test
    void resolvedPrimitiveTypeLookupIsLocaleIndependent() {
        assertEquals(ResolvedPrimitiveType.INT, ResolvedPrimitiveType.byName("INT"));
        assertEquals(ResolvedPrimitiveType.INT, ResolvedPrimitiveType.byName("int"));
    }
}
