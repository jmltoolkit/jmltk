/* This file is part of jmltoolkit project - https://github.com/jmltoolkit
 * jmltk is licensed under the Lesser GNU General Public License Version 2 and Apache License
 * SPDX-License-Identifier: LGPL-3.0-or-later Apache-2.0
 */
package com.github.javaparser.ast.validator;

import com.github.javaparser.ast.CompilationUnit;
import com.github.javaparser.ast.body.ClassOrInterfaceDeclaration;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static com.github.javaparser.StaticJavaParser.parse;
import static org.junit.jupiter.api.Assertions.assertEquals;

class ValidatorsTest {

    @Test
    void reportsProblemsInValidatorOrderAcrossMixedValidatorKinds() {
        CompilationUnit cu = parse("class A {} class B {}");
        List<String> reported = new ArrayList<>();

        Validator custom = (node, reporter) -> {
            if (node instanceof CompilationUnit) {
                reporter.report(node, "custom");
            }
        };
        Validator first = new SingleNodeTypeValidator<>(
                ClassOrInterfaceDeclaration.class,
                (node, reporter) -> reporter.report(node, "first:" + node.getNameAsString()));
        Validator tree = new TreeVisitorValidator((node, reporter) -> {
            if (node instanceof ClassOrInterfaceDeclaration decl) {
                reporter.report(decl, "tree:" + decl.getNameAsString());
            }
        });
        Validator last = new SingleNodeTypeValidator<>(
                ClassOrInterfaceDeclaration.class,
                (node, reporter) -> reporter.report(node, "last:" + node.getNameAsString()));

        new Validators(first, custom, tree, last)
                .accept(cu, new ProblemReporter(problem -> reported.add(problem.getMessage())));

        assertEquals(List.of("first:A", "first:B", "custom", "tree:A", "tree:B", "last:A", "last:B"), reported);
    }

    @Test
    void batchesMultipleSingleNodeTypesAndPreservesRootValidation() {
        CompilationUnit cu = parse("class A {} class B {}");
        List<String> reported = new ArrayList<>();
        Validator classes = new SingleNodeTypeValidator<>(
                ClassOrInterfaceDeclaration.class,
                (node, reporter) -> reporter.report(node, "class:" + node.getNameAsString()));
        Validator compilationUnit =
                new SingleNodeTypeValidator<>(CompilationUnit.class, (node, reporter) -> reporter.report(node, "cu"));

        new Validators(classes, compilationUnit)
                .accept(cu, new ProblemReporter(problem -> reported.add(problem.getMessage())));

        assertEquals(List.of("class:A", "class:B", "cu", "cu"), reported);
    }

    @Test
    void nestedValidatorsKeepTheirPlaceInReportingOrder() {
        CompilationUnit cu = parse("class A {}");
        List<String> reported = new ArrayList<>();
        Validator nested = new Validators(new TreeVisitorValidator((node, reporter) -> {
            if (node instanceof ClassOrInterfaceDeclaration decl) {
                reporter.report(decl, "nested");
            }
        }));
        Validator outer = new TreeVisitorValidator((node, reporter) -> {
            if (node instanceof ClassOrInterfaceDeclaration decl) {
                reporter.report(decl, "outer");
            }
        });

        new Validators(outer, nested).accept(cu, new ProblemReporter(problem -> reported.add(problem.getMessage())));

        assertEquals(List.of("outer", "nested"), reported);
    }
}
