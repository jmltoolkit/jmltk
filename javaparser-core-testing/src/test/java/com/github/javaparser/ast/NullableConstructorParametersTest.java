/* This file is part of jmltoolkit project - https://github.com/jmltoolkit
 * jmltk is licensed under the Lesser GNU General Public License Version 2 and Apache License
 * SPDX-License-Identifier: LGPL-3.0-or-later Apache-2.0
 */
package com.github.javaparser.ast;

import com.github.javaparser.TokenRange;
import com.github.javaparser.ast.body.RecordDeclaration;
import com.github.javaparser.ast.expr.Expression;
import com.github.javaparser.ast.expr.MethodCallExpr;
import com.github.javaparser.ast.expr.Name;
import com.github.javaparser.ast.expr.ObjectCreationExpr;
import com.github.javaparser.ast.expr.SimpleName;
import com.github.javaparser.ast.stmt.BlockStmt;
import com.github.javaparser.ast.stmt.IfStmt;
import com.github.javaparser.ast.stmt.Statement;
import com.github.javaparser.ast.stmt.TryStmt;
import com.github.javaparser.ast.type.ClassOrInterfaceType;
import org.jspecify.annotations.NullMarked;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Constructor;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class NullableConstructorParametersTest {

    @Test
    void astConstructorPackagesAreNullMarked() {
        var types = List.of(
                MethodCallExpr.class,
                Name.class,
                ObjectCreationExpr.class,
                IfStmt.class,
                TryStmt.class,
                ClassOrInterfaceType.class,
                RecordDeclaration.class);
        for (var type : types) {
            assertTrue(
                    type.getPackage().isAnnotationPresent(NullMarked.class),
                    () -> type.getPackageName() + " should be @NullMarked");
        }
    }

    @Test
    void methodCallExprConstructorsAnnotateOptionalScopeAndTypeArguments() throws NoSuchMethodException {
        assertNullableParameters(MethodCallExpr.class.getConstructor(Expression.class, String.class), 0);
        assertNullableParameters(MethodCallExpr.class.getConstructor(Expression.class, SimpleName.class), 0);
        assertNullableParameters(
                MethodCallExpr.class.getConstructor(Expression.class, String.class, NodeList.class), 0);
        assertNullableParameters(
                MethodCallExpr.class.getConstructor(Expression.class, NodeList.class, String.class, NodeList.class),
                0,
                1);
        assertNullableParameters(
                MethodCallExpr.class.getConstructor(Expression.class, SimpleName.class, NodeList.class), 0);
        assertNullableParameters(
                MethodCallExpr.class.getConstructor(Expression.class, NodeList.class, SimpleName.class, NodeList.class),
                0,
                1);
        assertNullableParameters(
                MethodCallExpr.class.getConstructor(
                        TokenRange.class, Expression.class, NodeList.class, SimpleName.class, NodeList.class),
                0,
                1,
                2);
    }

    @Test
    void nameConstructorsAnnotateOptionalQualifier() throws NoSuchMethodException {
        assertNullableParameters(Name.class.getConstructor(Name.class, String.class), 0);
        assertNullableParameters(Name.class.getConstructor(TokenRange.class, Name.class, String.class), 0, 1);
    }

    @Test
    void objectCreationExprConstructorsAnnotateOptionalProperties() throws NoSuchMethodException {
        assertNullableParameters(
                ObjectCreationExpr.class.getConstructor(Expression.class, ClassOrInterfaceType.class, NodeList.class),
                0);
        assertNullableParameters(
                ObjectCreationExpr.class.getConstructor(
                        Expression.class, ClassOrInterfaceType.class, NodeList.class, NodeList.class, NodeList.class),
                0,
                2,
                4);
        assertNullableParameters(
                ObjectCreationExpr.class.getConstructor(
                        TokenRange.class,
                        Expression.class,
                        ClassOrInterfaceType.class,
                        NodeList.class,
                        NodeList.class,
                        NodeList.class),
                0,
                1,
                3,
                5);
    }

    @Test
    void ifStmtConstructorsAnnotateOptionalElseStmt() throws NoSuchMethodException {
        assertNullableParameters(IfStmt.class.getConstructor(Expression.class, Statement.class, Statement.class), 2);
        assertNullableParameters(
                IfStmt.class.getConstructor(TokenRange.class, Expression.class, Statement.class, Statement.class),
                0,
                3);
    }

    @Test
    void tryStmtConstructorsAnnotateOptionalFinallyBlock() throws NoSuchMethodException {
        assertNullableParameters(TryStmt.class.getConstructor(BlockStmt.class, NodeList.class, BlockStmt.class), 2);
        assertNullableParameters(
                TryStmt.class.getConstructor(NodeList.class, BlockStmt.class, NodeList.class, BlockStmt.class), 3);
        assertNullableParameters(
                TryStmt.class.getConstructor(
                        TokenRange.class, NodeList.class, BlockStmt.class, NodeList.class, BlockStmt.class),
                0,
                4);
    }

    @Test
    void classOrInterfaceTypeConstructorsAnnotateOptionalScopeAndTypeArguments() throws NoSuchMethodException {
        assertNullableParameters(
                ClassOrInterfaceType.class.getConstructor(ClassOrInterfaceType.class, String.class), 0);
        assertNullableParameters(
                ClassOrInterfaceType.class.getConstructor(ClassOrInterfaceType.class, SimpleName.class, NodeList.class),
                0,
                2);
        assertNullableParameters(
                ClassOrInterfaceType.class.getConstructor(
                        ClassOrInterfaceType.class, SimpleName.class, NodeList.class, NodeList.class),
                0,
                2);
        assertNullableParameters(
                ClassOrInterfaceType.class.getConstructor(
                        TokenRange.class, ClassOrInterfaceType.class, SimpleName.class, NodeList.class, NodeList.class),
                0,
                1,
                3);
    }

    private static void assertNullableParameters(Constructor<?> constructor, Integer... nullableParameterIndexes) {
        Set<Integer> nullableIndexes = new HashSet<>(Arrays.asList(nullableParameterIndexes));
        var parameterTypes = constructor.getAnnotatedParameterTypes();
        for (int i = 0; i < parameterTypes.length; i++) {
            boolean nullable = parameterTypes[i].isAnnotationPresent(Nullable.class);
            String message = constructor + " parameter " + i;
            if (nullableIndexes.contains(i)) {
                assertTrue(nullable, message + " should be @Nullable");
            } else {
                assertFalse(nullable, message + " should not be @Nullable");
            }
        }
    }
}
