/* This file is part of jmltoolkit project - https://github.com/jmltoolkit
 * jmltk is licensed under the Lesser GNU General Public License Version 2 and Apache License
 * SPDX-License-Identifier: LGPL-3.0-or-later Apache-2.0
 */
package com.github.javaparser.jml.datatype;

import com.github.javaparser.ast.CompilationUnit;
import com.github.javaparser.ast.jml.body.JmlDatatypeConstructor;
import com.github.javaparser.ast.jml.body.JmlDatatypeDeclaration;
import com.github.javaparser.ast.jml.body.JmlDatatypeFunction;
import com.github.javaparser.ast.jml.body.JmlDatatypeFunctionClause;
import com.github.javaparser.ast.jml.expr.JmlConstructorPattern;
import com.github.javaparser.ast.jml.expr.JmlMatchExpr;
import com.github.javaparser.ast.jml.expr.JmlPattern;
import com.github.javaparser.ast.jml.expr.JmlVariablePattern;
import com.github.javaparser.ast.jml.expr.JmlWildcardPattern;
import com.github.javaparser.ast.validator.ProblemReporter;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;

/**
 * Structural validation for JML {@code \datatype} declarations and {@code \match}
 * expressions.
 *
 * <p>This is deliberately a JML-level check: it does not resolve types through the Java
 * symbol solver. It reports duplicate declarations, equation/function mismatches,
 * constructor arity mismatches, unknown constructors, and non-exhaustive matches.
 */
public final class JmlDatatypeValidator {

    private JmlDatatypeValidator() {}

    public static void validate(CompilationUnit cu, ProblemReporter reporter) {
        List<JmlDatatypeDeclaration> declarations = cu.findAll(JmlDatatypeDeclaration.class);
        if (declarations.isEmpty() && cu.findAll(JmlMatchExpr.class).isEmpty()) {
            return;
        }
        JmlDatatypeIndex index = JmlDatatypeIndex.of(cu);
        checkDuplicates(declarations, reporter);
        for (JmlDatatypeDeclaration datatype : declarations) {
            checkFunctions(datatype, index, reporter);
        }
        for (JmlMatchExpr match : cu.findAll(JmlMatchExpr.class)) {
            checkExhaustive(match, index, reporter);
        }
    }

    private static void checkDuplicates(List<JmlDatatypeDeclaration> declarations, ProblemReporter reporter) {
        Set<String> datatypeNames = new HashSet<>();
        for (JmlDatatypeDeclaration datatype : declarations) {
            if (!datatypeNames.add(datatype.getNameAsString())) {
                reporter.report(datatype, "duplicate datatype '" + datatype.getNameAsString() + "'");
            }
            Set<String> constructorNames = new HashSet<>();
            for (JmlDatatypeConstructor constructor : datatype.getConstructors()) {
                if (!constructorNames.add(constructor.getNameAsString())) {
                    reporter.report(
                            constructor,
                            "duplicate constructor '" + constructor.getNameAsString() + "' in datatype '"
                                    + datatype.getNameAsString() + "'");
                }
            }
            Set<String> functionNames = new HashSet<>();
            for (JmlDatatypeFunction function : datatype.getFunctions()) {
                if (!functionNames.add(function.getNameAsString())) {
                    reporter.report(
                            function,
                            "duplicate function '" + function.getNameAsString() + "' in datatype '"
                                    + datatype.getNameAsString() + "'");
                }
            }
        }
    }

    private static void checkFunctions(
            JmlDatatypeDeclaration datatype, JmlDatatypeIndex index, ProblemReporter reporter) {
        for (JmlDatatypeFunction function : datatype.getFunctions()) {
            for (JmlDatatypeFunctionClause clause : function.getClauses()) {
                if (!clause.getNameAsString().equals(function.getNameAsString())) {
                    reporter.report(
                            clause,
                            "equation '" + clause.getNameAsString() + "' does not match function '"
                                    + function.getNameAsString() + "'");
                }
                if (clause.getPatterns().size() != function.getParameters().size()) {
                    reporter.report(
                            clause,
                            "equation '" + clause.getNameAsString() + "' has "
                                    + clause.getPatterns().size() + " pattern(s), expected "
                                    + function.getParameters().size());
                }
                for (JmlPattern pattern : clause.getPatterns()) {
                    checkPattern(pattern, index, reporter);
                }
            }
            if (function.getBody().isEmpty() && !function.getClauses().isEmpty()) {
                var firstParameter = function.getParameters().isEmpty()
                        ? null
                        : function.getParameters().get(0);
                var firstDatatype = firstParameter == null
                        ? null
                        : index.datatypeOf(firstParameter.getType()).orElse(null);
                if (firstDatatype != null) {
                    Set<String> covered = new HashSet<>();
                    for (var clause : function.getClauses()) {
                        if (!clause.getPatterns().isEmpty()
                                && clause.getPatterns().get(0) instanceof JmlConstructorPattern pattern) {
                            covered.add(pattern.getNameAsString());
                        }
                    }
                    List<String> missing = new ArrayList<>();
                    for (var constructor : firstDatatype.getConstructors()) {
                        if (!covered.contains(constructor.getNameAsString())) {
                            missing.add(constructor.getNameAsString());
                        }
                    }
                    if (!missing.isEmpty()) {
                        reporter.report(
                                function,
                                "incomplete equations for '" + function.getNameAsString() + "': missing constructor(s) "
                                        + String.join(", ", missing));
                    }
                }
            }
        }
    }

    private static void checkPattern(JmlPattern pattern, JmlDatatypeIndex index, ProblemReporter reporter) {
        if (pattern instanceof JmlConstructorPattern constructorPattern) {
            Optional<JmlDatatypeConstructor> constructor = index.constructor(constructorPattern.getNameAsString());
            if (constructor.isEmpty()) {
                reporter.report(
                        constructorPattern, "unknown constructor '" + constructorPattern.getNameAsString() + "'");
                return;
            }
            if (constructorPattern.getArguments().size()
                    != constructor.get().getParameters().size()) {
                reporter.report(
                        constructorPattern,
                        "constructor '" + constructorPattern.getNameAsString() + "' expects "
                                + constructor.get().getParameters().size() + " argument(s), got "
                                + constructorPattern.getArguments().size());
            }
            for (JmlPattern argument : constructorPattern.getArguments()) {
                checkPattern(argument, index, reporter);
            }
        } else if (pattern instanceof JmlVariablePattern) {
            // A binder needs no further check in this version.
        } else if (pattern instanceof JmlWildcardPattern) {
            // Always fine.
        }
    }

    private static void checkExhaustive(JmlMatchExpr match, JmlDatatypeIndex index, ProblemReporter reporter) {
        Set<String> covered = new LinkedHashSet<>();
        boolean catchAll = false;
        for (var arm : match.getArms()) {
            JmlPattern pattern = arm.getPattern();
            if (pattern instanceof JmlWildcardPattern || pattern instanceof JmlVariablePattern) {
                catchAll = true;
            } else if (pattern instanceof JmlConstructorPattern constructorPattern) {
                covered.add(constructorPattern.getNameAsString());
            }
        }
        if (catchAll || covered.isEmpty()) {
            return;
        }
        Optional<JmlDatatypeDeclaration> datatype =
                index.datatypeOfConstructor(covered.iterator().next());
        if (datatype.isEmpty()) {
            return;
        }
        List<String> missing = new ArrayList<>();
        for (JmlDatatypeConstructor constructor : datatype.get().getConstructors()) {
            if (!covered.contains(constructor.getNameAsString())) {
                missing.add(constructor.getNameAsString());
            }
        }
        if (!missing.isEmpty()) {
            reporter.report(match, "\\match is not exhaustive: missing constructor(s) " + String.join(", ", missing));
        }
    }
}
