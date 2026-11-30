/* This file is part of jmltoolkit project - https://github.com/jmltoolkit
 * jmltk is licensed under the Lesser GNU General Public License Version 2 and Apache License
 * SPDX-License-Identifier: LGPL-3.0-or-later Apache-2.0
 */
package com.github.javaparser.ast.validator.language_level_validations.chunks;

import com.github.javaparser.ast.Modifier;
import com.github.javaparser.ast.body.*;
import com.github.javaparser.ast.expr.LambdaExpr;
import com.github.javaparser.ast.expr.VariableDeclarationExpr;
import com.github.javaparser.ast.jml.body.JmlFieldDeclaration;
import com.github.javaparser.ast.jml.body.JmlLemmaDeclaration;
import com.github.javaparser.ast.jml.body.JmlPredicateDeclaration;
import com.github.javaparser.ast.modules.ModuleRequiresDirective;
import com.github.javaparser.ast.nodeTypes.NodeWithModifiers;
import com.github.javaparser.ast.nodeTypes.NodeWithTokenRange;
import com.github.javaparser.ast.stmt.CatchClause;
import com.github.javaparser.ast.validator.ProblemReporter;
import com.github.javaparser.ast.validator.VisitorValidator;
import com.github.javaparser.utils.SeparatedItemStringBuilder;

import java.util.ArrayList;
import java.util.List;

import static com.github.javaparser.ast.Modifier.DefaultKeyword.*;
import static java.util.Arrays.asList;

/**
 * Verifies that only allowed modifiers are used where modifiers are expected.
 */
public class ModifierValidator extends VisitorValidator {

    private final Modifier.DefaultKeyword[] interfaceWithNothingSpecial = new Modifier.DefaultKeyword[] {
        PUBLIC,
        PROTECTED,
        ABSTRACT,
        FINAL,
        SYNCHRONIZED,
        NATIVE,
        STRICTFP,
        JML_PURE,
        JML_STRICTLY_PURE,
        JML_NULLABLE,
        JML_NULLABLE_BY_DEFAULT,
        JML_NON_NULL,
        JML_NON_NULL_ELEMENTS,
        JML_HELPER,
        JML_TWO_STATE,
        JML_NO_STATE,
        JML_SPEC_PACKAGE,
        JML_SPEC_PRIVATE,
        JML_SPEC_PUBLIC,
        JML_SPEC_PRIVATE,
        JML_CODE_BIGINT_MATH,
        JML_CODE_JAVA_MATH,
        JML_CODE_SAFE_MATH,
        JML_SPEC_BIGINT_MATH,
        JML_SPEC_JAVA_MATH,
        JML_SPEC_SAFE_MATH
    };

    private final Modifier.DefaultKeyword[] interfaceWithStaticAndDefault = new Modifier.DefaultKeyword[] {
        PUBLIC,
        PROTECTED,
        ABSTRACT,
        STATIC,
        FINAL,
        SYNCHRONIZED,
        NATIVE,
        STRICTFP,
        DEFAULT,
        JML_PURE,
        JML_STRICTLY_PURE,
        JML_NULLABLE,
        JML_NULLABLE_BY_DEFAULT,
        JML_NON_NULL,
        JML_NON_NULL_ELEMENTS,
        JML_HELPER,
        JML_TWO_STATE,
        JML_NO_STATE,
        JML_SPEC_PACKAGE,
        JML_SPEC_PRIVATE,
        JML_SPEC_PUBLIC,
        JML_SPEC_PRIVATE,
        JML_CODE_BIGINT_MATH,
        JML_CODE_JAVA_MATH,
        JML_CODE_SAFE_MATH,
        JML_SPEC_BIGINT_MATH,
        JML_SPEC_JAVA_MATH,
        JML_SPEC_SAFE_MATH
    };

    private final Modifier.DefaultKeyword[] interfaceWithStaticAndDefaultAndPrivate = new Modifier.DefaultKeyword[] {
        PUBLIC,
        PROTECTED,
        PRIVATE,
        ABSTRACT,
        STATIC,
        FINAL,
        SYNCHRONIZED,
        NATIVE,
        STRICTFP,
        DEFAULT,
        JML_PURE,
        JML_STRICTLY_PURE,
        JML_NULLABLE,
        JML_NULLABLE_BY_DEFAULT,
        JML_NON_NULL,
        JML_NON_NULL_ELEMENTS,
        JML_HELPER,
        JML_TWO_STATE,
        JML_NO_STATE,
        JML_SPEC_PACKAGE,
        JML_SPEC_PRIVATE,
        JML_SPEC_PUBLIC,
        JML_SPEC_PRIVATE,
        JML_CODE_BIGINT_MATH,
        JML_CODE_JAVA_MATH,
        JML_CODE_SAFE_MATH,
        JML_SPEC_BIGINT_MATH,
        JML_SPEC_JAVA_MATH,
        JML_SPEC_SAFE_MATH
    };

    private final boolean hasStrictfp;

    private final boolean hasDefaultAndStaticInterfaceMethods;

    private final boolean hasPrivateInterfaceMethods;

    public ModifierValidator(
            boolean hasStrictfp, boolean hasDefaultAndStaticInterfaceMethods, boolean hasPrivateInterfaceMethods) {
        this.hasStrictfp = hasStrictfp;
        this.hasDefaultAndStaticInterfaceMethods = hasDefaultAndStaticInterfaceMethods;
        this.hasPrivateInterfaceMethods = hasPrivateInterfaceMethods;
    }

    @Override
    public void visit(ClassOrInterfaceDeclaration n, ProblemReporter reporter) {
        if (n.isInterface()) {
            validateInterfaceModifiers(n, reporter);
        } else {
            validateClassModifiers(n, reporter);
        }
        super.visit(n, reporter);
    }

    private void validateClassModifiers(ClassOrInterfaceDeclaration n, ProblemReporter reporter) {
        if (n.isTopLevelType()) {
            validateModifiers(
                    n,
                    reporter,
                    PUBLIC,
                    ABSTRACT,
                    FINAL,
                    STRICTFP,
                    SEALED,
                    NON_SEALED,
                    JML_MODEL,
                    JML_PURE,
                    JML_STRICTLY_PURE,
                    JML_NULLABLE,
                    JML_NULLABLE_BY_DEFAULT,
                    JML_NON_NULL,
                    JML_NON_NULL_ELEMENTS,
                    JML_HELPER,
                    JML_TWO_STATE,
                    JML_NO_STATE,
                    JML_SPEC_PACKAGE,
                    JML_SPEC_PRIVATE,
                    JML_SPEC_PUBLIC,
                    JML_SPEC_PRIVATE,
                    JML_CODE_BIGINT_MATH,
                    JML_CODE_JAVA_MATH,
                    JML_CODE_SAFE_MATH,
                    JML_SPEC_BIGINT_MATH,
                    JML_SPEC_JAVA_MATH,
                    JML_SPEC_SAFE_MATH);
        } else if (n.isNestedType()) {
            validateModifiers(
                    n,
                    reporter,
                    PUBLIC,
                    PROTECTED,
                    PRIVATE,
                    ABSTRACT,
                    STATIC,
                    FINAL,
                    STRICTFP,
                    SEALED,
                    NON_SEALED,
                    JML_MODEL,
                    JML_PURE,
                    JML_STRICTLY_PURE,
                    JML_NULLABLE,
                    JML_NULLABLE_BY_DEFAULT,
                    JML_NON_NULL,
                    JML_NON_NULL_ELEMENTS,
                    JML_HELPER,
                    JML_TWO_STATE,
                    JML_NO_STATE,
                    JML_SPEC_PACKAGE,
                    JML_SPEC_PRIVATE,
                    JML_SPEC_PUBLIC,
                    JML_SPEC_PRIVATE,
                    JML_CODE_BIGINT_MATH,
                    JML_CODE_JAVA_MATH,
                    JML_CODE_SAFE_MATH,
                    JML_SPEC_BIGINT_MATH,
                    JML_SPEC_JAVA_MATH,
                    JML_SPEC_SAFE_MATH);
        } else if (n.isLocalClassDeclaration()) {
            validateModifiers(
                    n,
                    reporter,
                    ABSTRACT,
                    FINAL,
                    STRICTFP,
                    SEALED,
                    NON_SEALED,
                    JML_MODEL,
                    JML_PURE,
                    JML_STRICTLY_PURE,
                    JML_NULLABLE,
                    JML_NULLABLE_BY_DEFAULT,
                    JML_NON_NULL,
                    JML_NON_NULL_ELEMENTS,
                    JML_HELPER,
                    JML_TWO_STATE,
                    JML_NO_STATE,
                    JML_SPEC_PACKAGE,
                    JML_SPEC_PRIVATE,
                    JML_SPEC_PUBLIC,
                    JML_SPEC_PRIVATE,
                    JML_CODE_BIGINT_MATH,
                    JML_CODE_JAVA_MATH,
                    JML_CODE_SAFE_MATH,
                    JML_SPEC_BIGINT_MATH,
                    JML_SPEC_JAVA_MATH,
                    JML_SPEC_SAFE_MATH);
        }
    }

    private void validateInterfaceModifiers(TypeDeclaration<?> n, ProblemReporter reporter) {
        if (n.isTopLevelType()) {
            validateModifiers(n, reporter, PUBLIC, ABSTRACT, STRICTFP, SEALED, NON_SEALED, JML_MODEL);
        } else if (n.isNestedType()) {
            validateModifiers(
                    n, reporter, PUBLIC, PROTECTED, PRIVATE, ABSTRACT, STATIC, STRICTFP, SEALED, NON_SEALED, JML_MODEL);
        }
    }

    @Override
    public void visit(EnumDeclaration n, ProblemReporter reporter) {
        if (n.isTopLevelType()) {
            validateModifiers(n, reporter, PUBLIC, STRICTFP);
        } else if (n.isNestedType()) {
            validateModifiers(n, reporter, PUBLIC, PROTECTED, PRIVATE, STATIC, STRICTFP);
        }
        super.visit(n, reporter);
    }

    @Override
    public void visit(AnnotationDeclaration n, ProblemReporter reporter) {
        validateInterfaceModifiers(n, reporter);
        super.visit(n, reporter);
    }

    @Override
    public void visit(AnnotationMemberDeclaration n, ProblemReporter reporter) {
        validateModifiers(n, reporter, PUBLIC, ABSTRACT);
        super.visit(n, reporter);
    }

    @Override
    public void visit(ConstructorDeclaration n, ProblemReporter reporter) {
        validateModifiers(
                n,
                reporter,
                PUBLIC,
                PROTECTED,
                PRIVATE,
                JML_PURE,
                JML_STRICTLY_PURE,
                JML_NULLABLE,
                JML_NULLABLE_BY_DEFAULT,
                JML_NON_NULL,
                JML_NON_NULL_ELEMENTS,
                JML_HELPER,
                JML_TWO_STATE,
                JML_NO_STATE,
                JML_SPEC_PACKAGE,
                JML_SPEC_PRIVATE,
                JML_SPEC_PUBLIC,
                JML_SPEC_PRIVATE,
                JML_CODE_BIGINT_MATH,
                JML_CODE_JAVA_MATH,
                JML_CODE_SAFE_MATH,
                JML_SPEC_BIGINT_MATH,
                JML_SPEC_JAVA_MATH,
                JML_SPEC_SAFE_MATH);
        n.getParameters()
                .forEach(p -> validateModifiers(
                        p,
                        reporter,
                        FINAL,
                        JML_NULLABLE,
                        JML_NULLABLE_BY_DEFAULT,
                        JML_NON_NULL,
                        JML_NON_NULL_ELEMENTS));
        super.visit(n, reporter);
    }

    @Override
    public void visit(JmlFieldDeclaration n, ProblemReporter reporter) {
        // Adds model, ghost, and instance to the allowed modifiers
        validateModifiers(
                n.getDecl(),
                reporter,
                PUBLIC,
                PROTECTED,
                PRIVATE,
                STATIC,
                FINAL,
                TRANSIENT,
                VOLATILE,
                JML_NULLABLE,
                JML_NULLABLE_BY_DEFAULT,
                JML_NON_NULL,
                JML_NON_NULL_ELEMENTS,
                JML_GHOST,
                JML_MODEL,
                JML_INSTANCE,
                JML_CODE_BIGINT_MATH,
                JML_CODE_JAVA_MATH,
                JML_CODE_SAFE_MATH,
                JML_SPEC_BIGINT_MATH,
                JML_SPEC_JAVA_MATH,
                JML_SPEC_SAFE_MATH);
        super.visit(n.getDecl(), reporter);
    }

    @Override
    public void visit(JmlLemmaDeclaration n, ProblemReporter reporter) {
        // Lemmas allow visibility and static/instance markers, and the KeY-style
        // no_state modifier (e.g. "public static no_state lemma nospace(...)");
        // the at-most-one-of checks inside validateModifiers also reject 'instance'
        // together with 'static'.
        validateModifiers(n, reporter, PUBLIC, PROTECTED, PRIVATE, STATIC, JML_INSTANCE, JML_NO_STATE);
        super.visit(n, reporter);
    }

    @Override
    public void visit(JmlPredicateDeclaration n, ProblemReporter reporter) {
        validateModifiers(
                n,
                reporter,
                PUBLIC,
                PROTECTED,
                PRIVATE,
                STATIC,
                FINAL,
                JML_NULLABLE,
                JML_NULLABLE_BY_DEFAULT,
                JML_NON_NULL,
                JML_NON_NULL_ELEMENTS,
                JML_MODEL,
                JML_INSTANCE,
                JML_PURE,
                JML_CODE_BIGINT_MATH,
                JML_CODE_JAVA_MATH,
                JML_CODE_SAFE_MATH,
                JML_SPEC_BIGINT_MATH,
                JML_SPEC_JAVA_MATH,
                JML_SPEC_SAFE_MATH);
        n.getParameters()
                .forEach(p -> validateModifiers(
                        p,
                        reporter,
                        FINAL,
                        JML_NULLABLE,
                        JML_NULLABLE_BY_DEFAULT,
                        JML_NON_NULL,
                        JML_NON_NULL_ELEMENTS));
        duplicateParameters(n, reporter);
        super.visit(n, reporter);
    }

    private void duplicateParameters(JmlPredicateDeclaration n, ProblemReporter reporter) {
        final java.util.Set<String> names = new java.util.HashSet<>();
        for (Parameter parameter : n.getParameters()) {
            if (!names.add(parameter.getNameAsString())) {
                reporter.report(parameter, "Parameter '" + parameter.getNameAsString() + "' is already defined");
            }
        }
    }

    @Override
    public void visit(FieldDeclaration n, ProblemReporter reporter) {
        validateModifiers(
                n,
                reporter,
                PUBLIC,
                PROTECTED,
                PRIVATE,
                STATIC,
                FINAL,
                TRANSIENT,
                VOLATILE,
                JML_NULLABLE,
                JML_NULLABLE_BY_DEFAULT,
                JML_NON_NULL,
                JML_NON_NULL_ELEMENTS,
                JML_SPEC_PACKAGE,
                JML_SPEC_PRIVATE,
                JML_SPEC_PUBLIC,
                JML_SPEC_PRIVATE,
                JML_CODE_BIGINT_MATH,
                JML_CODE_JAVA_MATH,
                JML_CODE_SAFE_MATH,
                JML_SPEC_BIGINT_MATH,
                JML_SPEC_JAVA_MATH,
                JML_SPEC_SAFE_MATH);
        super.visit(n, reporter);
    }

    @Override
    public void visit(MethodDeclaration n, ProblemReporter reporter) {
        if (n.isAbstract()) {
            final SeparatedItemStringBuilder builder =
                    new SeparatedItemStringBuilder("Cannot be 'abstract' and also '", "', '", "'.");
            for (Modifier.DefaultKeyword m : asList(PRIVATE, STATIC, FINAL, NATIVE, STRICTFP, SYNCHRONIZED)) {
                if (n.hasModifier(m)) {
                    builder.append(m.asString());
                }
            }
            if (builder.hasItems()) {
                reporter.report(n, builder.toString());
            }
        }
        if (n.getParentNode().isPresent()) {
            if (n.getParentNode().get() instanceof ClassOrInterfaceDeclaration) {
                if (((ClassOrInterfaceDeclaration) n.getParentNode().get()).isInterface()) {
                    if (hasDefaultAndStaticInterfaceMethods) {
                        if (hasPrivateInterfaceMethods) {
                            validateModifiers(n, reporter, interfaceWithStaticAndDefaultAndPrivate);
                        } else {
                            validateModifiers(n, reporter, interfaceWithStaticAndDefault);
                        }
                    } else {
                        validateModifiers(n, reporter, interfaceWithNothingSpecial);
                    }
                } else {
                    validateModifiers(
                            n,
                            reporter,
                            PUBLIC,
                            PROTECTED,
                            PRIVATE,
                            ABSTRACT,
                            STATIC,
                            FINAL,
                            SYNCHRONIZED,
                            NATIVE,
                            STRICTFP,
                            JML_PURE,
                            JML_STRICTLY_PURE,
                            JML_NULLABLE,
                            JML_NULLABLE_BY_DEFAULT,
                            JML_NON_NULL,
                            JML_NON_NULL_ELEMENTS,
                            JML_HELPER,
                            JML_TWO_STATE,
                            JML_NO_STATE,
                            JML_SPEC_PACKAGE,
                            JML_SPEC_PRIVATE,
                            JML_SPEC_PUBLIC,
                            JML_SPEC_PRIVATE,
                            JML_CODE_BIGINT_MATH,
                            JML_CODE_JAVA_MATH,
                            JML_CODE_SAFE_MATH,
                            JML_SPEC_BIGINT_MATH,
                            JML_SPEC_JAVA_MATH,
                            JML_SPEC_SAFE_MATH);
                }
            }
        }
        n.getParameters()
                .forEach(p -> validateModifiers(
                        p,
                        reporter,
                        FINAL,
                        JML_NULLABLE,
                        JML_NULLABLE_BY_DEFAULT,
                        JML_NON_NULL,
                        JML_NON_NULL_ELEMENTS));
        super.visit(n, reporter);
    }

    @Override
    public void visit(LambdaExpr n, ProblemReporter reporter) {
        n.getParameters().forEach(p -> {
            // Final is not allowed on inferred parameters, but those get caught by the parser.
            validateModifiers(p, reporter, FINAL);
        });
        super.visit(n, reporter);
    }

    @Override
    public void visit(CatchClause n, ProblemReporter reporter) {
        validateModifiers(n.getParameter(), reporter, FINAL);
        super.visit(n, reporter);
    }

    @Override
    public void visit(VariableDeclarationExpr n, ProblemReporter reporter) {
        validateModifiers(n, reporter, FINAL, JML_GHOST, JML_MODEL);
        super.visit(n, reporter);
    }

    @Override
    public void visit(ModuleRequiresDirective n, ProblemReporter reporter) {
        validateModifiers(n, reporter, TRANSITIVE, STATIC);
        super.visit(n, reporter);
    }

    private <T extends NodeWithModifiers<?> & NodeWithTokenRange<?>> void validateModifiers(
            T n, ProblemReporter reporter, Modifier.DefaultKeyword... allowedModifiers) {
        validateAtMostOneOf(n, reporter, PUBLIC, PROTECTED, PRIVATE);
        validateAtMostOneOf(n, reporter, FINAL, ABSTRACT);
        validateAtMostOneOf(n, reporter, JML_INSTANCE, STATIC);
        validateAtMostOneOf(n, reporter, JML_MODEL, JML_GHOST);
        if (hasStrictfp) {
            validateAtMostOneOf(n, reporter, NATIVE, STRICTFP);
        } else {
            allowedModifiers = removeModifierFromArray(STRICTFP, allowedModifiers);
        }
        for (Modifier m : n.getModifiers()) {
            if (!arrayContains(allowedModifiers, m.getKeyword())) {
                reporter.report(n, "'%s' is not allowed here.", m.getKeyword().asString());
            }
        }
    }

    private Modifier.DefaultKeyword[] removeModifierFromArray(
            Modifier.DefaultKeyword m, Modifier.DefaultKeyword[] allowedModifiers) {
        final List<Modifier.DefaultKeyword> newModifiers = new ArrayList<>(asList(allowedModifiers));
        newModifiers.remove(m);
        allowedModifiers = newModifiers.toArray(new Modifier.DefaultKeyword[0]);
        return allowedModifiers;
    }

    private boolean arrayContains(Object[] items, Object searchItem) {
        for (Object o : items) {
            if (o == searchItem) {
                return true;
            }
        }
        return false;
    }

    private <T extends NodeWithModifiers<?> & NodeWithTokenRange<?>> void validateAtMostOneOf(
            T t, ProblemReporter reporter, Modifier.DefaultKeyword... modifiers) {
        List<Modifier.DefaultKeyword> foundModifiers = new ArrayList<>();
        for (Modifier.DefaultKeyword m : modifiers) {
            if (t.hasModifier(m)) {
                foundModifiers.add(m);
            }
        }
        if (foundModifiers.size() > 1) {
            SeparatedItemStringBuilder builder = new SeparatedItemStringBuilder("Can have only one of '", "', '", "'.");
            for (Modifier.DefaultKeyword m : foundModifiers) {
                builder.append(m.asString());
            }
            reporter.report(t, builder.toString());
        }
    }
}
