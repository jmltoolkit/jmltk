/* This file is part of jmltoolkit project - https://github.com/jmltoolkit
 * jmltk is licensed under the Lesser GNU General Public License Version 2 and Apache License
 * SPDX-License-Identifier: LGPL-3.0-or-later Apache-2.0
 */
package com.github.jml.parser;

import com.github.javaparser.ast.NodeList;
import com.github.javaparser.ast.expr.SimpleName;
import com.github.javaparser.ast.jml.body.*;
import com.github.javaparser.ast.type.PrimitiveType;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class JmlDatatypeAstTest {
    @Test
    void declarationExposesItsParts() {
        var nil = new JmlDatatypeConstructor(new SimpleName("nil"), new NodeList<>());
        var length = new JmlDatatypeFunction(
                new PrimitiveType(PrimitiveType.Primitive.INT),
                new SimpleName("length"),
                new NodeList<>(),
                null,
                new NodeList<>());
        var dt = new JmlDatatypeDeclaration(
                new SimpleName("List"), new NodeList<>(),
                new NodeList<>(nil), new NodeList<>(length));
        assertEquals("List", dt.getNameAsString());
        assertEquals(1, dt.getConstructors().size());
        assertEquals(1, dt.getFunctions().size());
        assertFalse(length.getBody().isPresent());
    }
}
