/* This file is part of jmltoolkit project - https://github.com/jmltoolkit
 * jmltk is licensed under the Lesser GNU General Public License Version 2 and Apache License
 * SPDX-License-Identifier: LGPL-3.0-or-later Apache-2.0
 */
package com.github.javaparser.ast.validator.language_level_validations.chunks;

import com.github.javaparser.ast.NodeList;
import com.github.javaparser.ast.body.ClassOrInterfaceDeclaration;
import com.github.javaparser.ast.body.InitializerDeclaration;
import com.github.javaparser.ast.expr.*;
import com.github.javaparser.ast.key.KeyPassiveExpression;
import com.github.javaparser.ast.validator.SimpleValidator;
import com.github.javaparser.ast.validator.SingleNodeTypeValidator;
import com.github.javaparser.ast.validator.TreeVisitorValidator;
import com.github.javaparser.ast.validator.Validators;
import com.github.javaparser.metamodel.NodeMetaModel;
import com.github.javaparser.metamodel.PropertyMetaModel;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Contains validations that are valid for every Java version.
 */
public class CommonValidators extends Validators {

    private static final Map<NodeMetaModel, List<PropertyMetaModel>> NON_EMPTY_NODE_LIST_PROPERTIES =
            new ConcurrentHashMap<>();

    private static List<PropertyMetaModel> nonEmptyNodeListProperties(NodeMetaModel metaModel) {
        List<PropertyMetaModel> result = new ArrayList<>();
        for (PropertyMetaModel ppm : metaModel.getAllPropertyMetaModels()) {
            if (ppm.isNonEmpty() && ppm.isNodeList()) {
                result.add(ppm);
            }
        }
        return List.copyOf(result);
    }

    public CommonValidators() {
        super(
                new SimpleValidator<>(
                        ClassOrInterfaceDeclaration.class,
                        n -> !n.isInterface() && n.getExtendedTypes().size() > 1,
                        (n, reporter) -> reporter.report(
                                n.getExtendedTypes(1), "A class cannot extend more than one other class.")),
                new SimpleValidator<>(
                        ClassOrInterfaceDeclaration.class,
                        n -> n.isInterface() && !n.getImplementedTypes().isEmpty(),
                        (n, reporter) -> reporter.report(
                                n.getImplementedTypes(0), "An interface cannot implement other interfaces.")),
                new SingleNodeTypeValidator<>(ClassOrInterfaceDeclaration.class, (n, reporter) -> {
                    if (n.isInterface()) {
                        n.getMembers().forEach(mem -> {
                            if (mem instanceof InitializerDeclaration) {
                                reporter.report(mem, "An interface cannot have initializers.");
                            }
                        });
                    }
                }),
                new SingleNodeTypeValidator<>(AssignExpr.class, (n, reporter) -> {
                    // https://docs.oracle.com/javase/specs/jls/se8/html/jls-15.html#jls-15.26
                    Expression target = n.getTarget();
                    while (target instanceof EnclosedExpr) {
                        target = ((EnclosedExpr) target).getInner();
                    }
                    if (target instanceof NameExpr
                            || target instanceof ArrayAccessExpr
                            || target instanceof FieldAccessExpr) {
                        return;
                    }
                    // weigl: KeY stuff
                    if (target instanceof KeyPassiveExpression) {
                        return;
                    }
                    reporter.report(n.getTarget(), "Illegal left hand side of an assignment.");
                }),
                new TreeVisitorValidator((node, problemReporter) -> {
                    NodeMetaModel mm = node.getMetaModel();
                    List<PropertyMetaModel> properties = NON_EMPTY_NODE_LIST_PROPERTIES.computeIfAbsent(
                            mm, CommonValidators::nonEmptyNodeListProperties);
                    for (PropertyMetaModel ppm : properties) {
                        NodeList<?> value = (NodeList<?>) ppm.getValue(node);
                        if (value.isEmpty()) {
                            problemReporter.report(node, "%s.%s can not be empty.", mm.getTypeName(), ppm.getName());
                        }
                    }
                }),
                new JmlLemmaValidator());
    }
}
