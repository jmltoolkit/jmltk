/* This file is part of jmltoolkit project - https://github.com/jmltoolkit
 * jmltk is licensed under the Lesser GNU General Public License Version 2 and Apache License
 * SPDX-License-Identifier: LGPL-3.0-or-later Apache-2.0
 */
package com.github.jml.resolution;

import com.github.javaparser.JavaParser;
import com.github.javaparser.ParseResult;
import com.github.javaparser.ParserConfiguration;
import com.github.javaparser.ast.CompilationUnit;
import com.github.javaparser.ast.body.MethodDeclaration;
import com.github.javaparser.ast.expr.NameExpr;
import com.github.javaparser.resolution.UnsolvedSymbolException;
import com.github.javaparser.symbolsolver.JavaSymbolSolver;
import com.github.javaparser.symbolsolver.resolution.typesolvers.ClassLoaderTypeSolver;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.io.File;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Name resolution for {@code instanceof} pattern variables in JML expressions (issue #7).
 *
 * <p>Java's flow scoping (JLS 6.3.1.1) exposes a pattern variable to the right operand of {@code &&} and to the
 * consequent of a JML implication ({@code a ==> b}); JML clauses must follow the same rules even though their
 * expressions are parsed from comments.
 */
class PatternVariableResolutionTest {

    private CompilationUnit cu;

    @BeforeEach
    void parseFixture() throws Exception {
        ParserConfiguration configuration = new ParserConfiguration()
                .setProcessJml(true)
                .setLanguageLevel(ParserConfiguration.LanguageLevel.JAVA_21);
        configuration.setSymbolResolver(
                new JavaSymbolSolver(new ClassLoaderTypeSolver(ClassLoader.getSystemClassLoader())));
        JavaParser parser = new JavaParser(configuration);
        File file = new File("src/test/resources/com/github/jml/resolution/PatternVariables.java").getAbsoluteFile();
        ParseResult<CompilationUnit> result = parser.parse(file);
        assertThat(result.getProblems()).isEmpty();
        cu = result.getResult().orElseThrow();
    }

    @Test
    void conjunctionExposesPatternToTheRightOperand() {
        assertAllPatternUsesResolve(method("simple"), 1);
    }

    @Test
    void implicationExposesPatternToTheConsequent() {
        // requires x instanceof B y ==> y.test() > 0;
        assertAllPatternUsesResolve(method("implication"), 1);
    }

    @Test
    void backwardImplicationExposesPatternToTheAntecedent() {
        // requires y.test() > 0 <== x instanceof B y;  (a <== b means b ==> a)
        assertAllPatternUsesResolve(method("backwardImplication"), 1);
    }

    @Test
    void parenthesisedConjunctionExposesPattern() {
        assertAllPatternUsesResolve(method("parenthesised"), 1);
    }

    @Test
    void ensuresClauseExposesPattern() {
        assertAllPatternUsesResolve(method("ensuresCase"), 1);
    }

    @Test
    void jmlAssertStatementExposesPattern() {
        assertAllPatternUsesResolve(method("assertCase"), 1);
    }

    @Test
    void loopInvariantExposesPattern() {
        assertAllPatternUsesResolve(method("loopCase"), 1);
    }

    @Test
    void quantifiedExpressionBodyExposesPattern() {
        assertAllPatternUsesResolve(method("quantified"), 1);
    }

    @Test
    void chainedUsesOfTheSamePatternResolve() {
        assertAllPatternUsesResolve(method("chained"), 2);
    }

    @Test
    void duplicatePatternVariableResolvesToTheFirstDeclaration() {
        // requires x instanceof B y && z instanceof B y && y.test() > 0;
        MethodDeclaration method = method("duplicate");
        List<NameExpr> uses =
                method.findAll(NameExpr.class, it -> it.getNameAsString().equals("y"));
        assertThat(uses).hasSize(1);
        var declaration = uses.get(0).resolve();
        assertThat(declaration.getName()).isEqualTo("y");
        // the first `instanceof B y` in the conjunction, not the second
        assertThat(declaration.toAst().flatMap(com.github.javaparser.ast.Node::getRange))
                .hasValueSatisfying(
                        range -> assertThat(range.begin).isEqualTo(new com.github.javaparser.Position(17, 31)));
    }

    @Test
    void chainedImplicationIsLeftAssociativeSoTheSecondUseIsNotInScope() {
        // The grammar accumulates `a ==> b ==> c` as `(a ==> b) ==> c`; in the consequent of the outer
        // implication `y` is therefore not definitely matched, and resolution fails. Documented limitation.
        MethodDeclaration method = method("chainedImplication");
        List<NameExpr> uses =
                method.findAll(NameExpr.class, it -> it.getNameAsString().equals("y"));
        assertThat(uses).hasSize(2);
        assertThat(uses.get(0).resolve()).isNotNull();
        assertThatThrownBy(() -> uses.get(1).resolve()).isInstanceOf(UnsolvedSymbolException.class);
    }

    @Test
    void plainJavaPatternVariablesStillResolve() {
        assertAllPatternUsesResolve(method("plainJava"), 4);
        assertAllPatternUsesResolve(method("plainDuplicate"), 1);
        assertAllPatternUsesResolve(method("assertCase"), 1);
    }

    private MethodDeclaration method(String name) {
        return cu.getClassByName("PatternVariables")
                .orElseThrow()
                .getMethodsByName(name)
                .get(0);
    }

    private void assertAllPatternUsesResolve(MethodDeclaration method, int expectedUses) {
        List<NameExpr> uses =
                method.findAll(NameExpr.class, it -> it.getNameAsString().equals("y"));
        assertThat(uses)
                .as("uses of the pattern variable in " + method.getNameAsString())
                .hasSize(expectedUses);
        for (NameExpr use : uses) {
            assertThat(use.resolve()).as("resolve " + use).isNotNull();
            assertThat(use.calculateResolvedType().describe()).isEqualTo("com.github.jml.resolution.B");
        }
    }
}
