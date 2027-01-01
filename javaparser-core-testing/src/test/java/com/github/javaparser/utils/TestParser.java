/* This file is part of jmltoolkit project - https://github.com/jmltoolkit
 * jmltk is licensed under the Lesser GNU General Public License Version 2 and Apache License
 * SPDX-License-Identifier: LGPL-3.0-or-later Apache-2.0
 */
package com.github.javaparser.utils;

import com.github.javaparser.JavaParserAdapter;
import com.github.javaparser.ParseProblemException;
import com.github.javaparser.ParserConfiguration;
import com.github.javaparser.StaticJavaParser;
import com.github.javaparser.ast.CompilationUnit;
import com.github.javaparser.ast.body.BodyDeclaration;
import com.github.javaparser.ast.expr.Expression;
import com.github.javaparser.ast.expr.VariableDeclarationExpr;
import com.github.javaparser.ast.stmt.Statement;

import java.util.HashMap;
import java.util.Map;
import java.util.function.Supplier;

import static com.github.javaparser.ParserConfiguration.LanguageLevel;
import static com.github.javaparser.ParserConfiguration.LanguageLevel.BLEEDING_EDGE;
import static org.junit.jupiter.api.Assertions.fail;

public class TestParser {

    /*
     * Parsers are cached per language level and shared statically across all tests. This is safe only because tests
     * run sequentially (JUnit's default lifecycle) and the cached parsers' configuration is never mutated after
     * creation.
     *
     * WARNING: JavaParser is not thread-safe. If parallel test execution is ever enabled, these shared instances
     * become a data race. The cache would then have to be made thread-local (one parser per level per thread) or
     * dropped (create a fresh parser per call).
     */
    private static final Map<LanguageLevel, JavaParserAdapter> parserCache = new HashMap<>();

    private static JavaParserAdapter parser(LanguageLevel languageLevel) {
        return parserCache.computeIfAbsent(
                languageLevel, ll -> StaticJavaParser.newParserAdapter(new ParserConfiguration().setLanguageLevel(ll)));
    }

    private static <T> T failOnParseProblem(Supplier<T> operation) {
        try {
            return operation.get();
        } catch (ParseProblemException e) {
            return fail(e.getProblems().toString(), e);
        }
    }

    public static CompilationUnit parseCompilationUnit(String stmt) {
        return failOnParseProblem(() -> parser(BLEEDING_EDGE).parse(stmt));
    }

    public static Statement parseStatement(String stmt) {
        return failOnParseProblem(() -> parser(BLEEDING_EDGE).parseStatement(stmt));
    }

    public static <T extends Expression> T parseExpression(String expr) {
        return failOnParseProblem(() -> parser(BLEEDING_EDGE).parseExpression(expr));
    }

    public static <T extends BodyDeclaration<?>> T parseBodyDeclaration(String bd) {
        return (T) failOnParseProblem(() -> parser(BLEEDING_EDGE).parseBodyDeclaration(bd));
    }

    public static VariableDeclarationExpr parseVariableDeclarationExpr(String bd) {
        return failOnParseProblem(() -> parser(BLEEDING_EDGE).parseVariableDeclarationExpr(bd));
    }

    public static CompilationUnit parseCompilationUnit(LanguageLevel languageLevel, String stmt) {
        return failOnParseProblem(() -> parser(languageLevel).parse(stmt));
    }

    public static Statement parseStatement(LanguageLevel languageLevel, String stmt) {
        return failOnParseProblem(() -> parser(languageLevel).parseStatement(stmt));
    }

    public static <T extends Expression> T parseExpression(LanguageLevel languageLevel, String expr) {
        return failOnParseProblem(() -> parser(languageLevel).parseExpression(expr));
    }

    public static <T extends BodyDeclaration<?>> T parseBodyDeclaration(LanguageLevel languageLevel, String bd) {
        return (T) failOnParseProblem(() -> parser(languageLevel).parseBodyDeclaration(bd));
    }

    public static VariableDeclarationExpr parseVariableDeclarationExpr(LanguageLevel languageLevel, String bd) {
        return failOnParseProblem(() -> parser(languageLevel).parseVariableDeclarationExpr(bd));
    }
}
