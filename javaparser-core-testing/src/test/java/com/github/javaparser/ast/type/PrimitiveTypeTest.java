/* This file is part of jmltoolkit project - https://github.com/jmltoolkit
 * jmltk is licensed under the Lesser GNU General Public License Version 2 and Apache License
 * SPDX-License-Identifier: LGPL-3.0-or-later Apache-2.0
 */
package com.github.javaparser.ast.type;

import com.github.javaparser.StaticJavaParser;
import org.junit.jupiter.api.Test;

import java.util.Locale;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PrimitiveTypeTest {

    /**
     * https://github.com/javaparser/javaparser/issues/3018
     * <p>
     * Code generation must not depend on the JVM's default locale. The no-arg
     * {@code String.toLowerCase()} folds letters using the default locale's case-folding rules;
     * under a Turkish ("tr") default locale, capital "I" lower-cases to dotless "ı" (U+0131) instead
     * of ASCII "i", so {@code "INT".toLowerCase()} yields "ınt" instead of "int". That corrupted the
     * printed primitive-type keyword and also broke {@code byTypeName("int")} lookups. Both call
     * sites must pin {@code Locale.ROOT} so behavior is identical regardless of the JVM's default
     * locale.
     */
    @Test
    void issue3018() {
        Locale originalLocale = Locale.getDefault();
        try {
            Locale.setDefault(Locale.forLanguageTag("tr"));

            String printed =
                    StaticJavaParser.parse("class A { void f(int x) {} }").toString();
            assertTrue(
                    printed.contains("int"),
                    "expected printed output to contain the ASCII keyword \"int\": " + printed);
            // "ınt" (dotless-i) is the Turkish corruption of the "int" keyword.
            assertFalse(
                    printed.contains("ınt"),
                    "printed output must not contain the Turkish dotless-i corruption \"ınt\": " + printed);

            Optional<PrimitiveType.Primitive> resolved = PrimitiveType.Primitive.byTypeName("int");
            assertTrue(resolved.isPresent(), "byTypeName(\"int\") must still resolve under a Turkish default locale");
            assertEquals(PrimitiveType.Primitive.INT, resolved.get());
        } finally {
            Locale.setDefault(originalLocale);
        }
    }

    /**
     * The printed keyword and the lookup key are now the same literal, rather than two independent
     * derivations of the constant's name that could drift apart -- which is exactly how issue 3018
     * ended up with two faces.
     */
    @Test
    void everyPrimitiveResolvesByItsCodeRepresentation() {
        for (PrimitiveType.Primitive primitive : PrimitiveType.Primitive.values()) {
            assertEquals(Optional.of(primitive), PrimitiveType.Primitive.byTypeName(primitive.asString()));
        }
    }
}
