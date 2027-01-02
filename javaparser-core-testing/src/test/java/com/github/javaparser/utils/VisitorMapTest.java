/* This file is part of jmltoolkit project - https://github.com/jmltoolkit
 * jmltk is licensed under the Lesser GNU General Public License Version 2 and Apache License
 * SPDX-License-Identifier: LGPL-3.0-or-later Apache-2.0
 */
package com.github.javaparser.utils;

import com.github.javaparser.JavaParserAdapter;
import com.github.javaparser.StaticJavaParser;
import com.github.javaparser.ast.CompilationUnit;
import com.github.javaparser.ast.visitor.ObjectIdentityEqualsVisitor;
import com.github.javaparser.ast.visitor.ObjectIdentityHashCodeVisitor;
import org.junit.jupiter.api.Test;

import java.util.HashMap;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class VisitorMapTest {

    private final JavaParserAdapter parser = StaticJavaParser.newParserAdapter();

    @Test
    void normalEqualsDoesDeepCompare() {
        CompilationUnit x1 = parser.parse("class X{}");
        CompilationUnit x2 = parser.parse("class X{}");

        Map<CompilationUnit, Integer> map = new HashMap<>();
        map.put(x1, 1);
        map.put(x2, 2);
        assertEquals(1, map.size());
    }

    @Test
    void objectIdentityEqualsDoesShallowCompare() {
        CompilationUnit x1 = parser.parse("class X{}");
        CompilationUnit x2 = parser.parse("class X{}");

        Map<CompilationUnit, Integer> map =
                new VisitorMap<>(new ObjectIdentityHashCodeVisitor(), new ObjectIdentityEqualsVisitor());
        map.put(x1, 1);
        map.put(x2, 2);
        assertEquals(2, map.size());
    }

    @Test
    void visitorMapGet() {
        CompilationUnit x1 = parser.parse("class X{}");

        Map<CompilationUnit, Integer> map =
                new VisitorMap<>(new ObjectIdentityHashCodeVisitor(), new ObjectIdentityEqualsVisitor());
        map.put(x1, 1);
        assertEquals(1, (int) map.get(x1));
    }

    @Test
    void visitorMapContainsKey() {
        CompilationUnit x1 = parser.parse("class X{}");

        Map<CompilationUnit, Integer> map =
                new VisitorMap<>(new ObjectIdentityHashCodeVisitor(), new ObjectIdentityEqualsVisitor());
        map.put(x1, 1);
        assertTrue(map.containsKey(x1));
    }

    @Test
    void visitorMapPutAll() {
        CompilationUnit x1 = parser.parse("class X{}");
        CompilationUnit x2 = parser.parse("class Y{}");
        Map<CompilationUnit, Integer> map = new HashMap<>();
        map.put(x1, 1);
        map.put(x2, 2);
        Map<CompilationUnit, Integer> visitorMap =
                new VisitorMap<>(new ObjectIdentityHashCodeVisitor(), new ObjectIdentityEqualsVisitor());
        visitorMap.putAll(map);
        assertEquals(2, visitorMap.size());
    }

    @Test
    void remove() {
        CompilationUnit x1 = parser.parse("class X{}");
        VisitorMap<CompilationUnit, Integer> map =
                new VisitorMap<>(new ObjectIdentityHashCodeVisitor(), new ObjectIdentityEqualsVisitor());
        map.put(x1, 1);
        assertTrue(map.containsKey(x1));

        map.remove(x1);

        assertFalse(map.containsKey(x1));
    }
}
