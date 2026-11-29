/* This file is part of jmltoolkit project - https://github.com/jmltoolkit
 * jmltk is licensed under the Lesser GNU General Public License Version 2 and Apache License
 * SPDX-License-Identifier: LGPL-3.0-or-later Apache-2.0
 */
package com.github.javaparser.symbolsolver.javaparsermodel.contexts.key;

import com.github.javaparser.ast.Node;
import com.github.javaparser.ast.body.Parameter;
import com.github.javaparser.ast.body.VariableDeclarator;
import com.github.javaparser.ast.key.KeyCcatchParameter;
import com.github.javaparser.resolution.SymbolDeclarator;
import com.github.javaparser.resolution.TypeSolver;
import com.github.javaparser.resolution.declarations.ResolvedMethodDeclaration;
import com.github.javaparser.resolution.declarations.ResolvedReferenceTypeDeclaration;
import com.github.javaparser.resolution.declarations.ResolvedValueDeclaration;
import com.github.javaparser.resolution.model.SymbolReference;
import com.github.javaparser.resolution.model.Value;
import com.github.javaparser.resolution.types.ResolvedType;
import com.github.javaparser.symbolsolver.javaparsermodel.JavaParserFactory;
import com.github.javaparser.symbolsolver.javaparsermodel.contexts.AbstractJavaParserContext;

import java.util.Collections;
import java.util.List;
import java.util.Optional;

/**
 * Context for a KeY {@code ccatch(SomeException t) { ... }} branch: the exception parameter is visible inside the
 * branch block, just like a Java {@code catch} parameter.
 */
public class KeyCcatchParameterContext extends AbstractJavaParserContext<KeyCcatchParameter> {

    public KeyCcatchParameterContext(KeyCcatchParameter wrappedNode, TypeSolver typeSolver) {
        super(wrappedNode, typeSolver);
    }

    @Override
    public SymbolReference<? extends ResolvedValueDeclaration> solveSymbol(String name) {
        if (wrappedNode.getParameter().isPresent()) {
            SymbolDeclarator sb = JavaParserFactory.getSymbolDeclarator(
                    wrappedNode.getParameter().get(), typeSolver);
            SymbolReference<? extends ResolvedValueDeclaration> symbolReference =
                    AbstractJavaParserContext.solveWith(sb, name);
            if (symbolReference.isSolved()) {
                return symbolReference;
            }
        }

        return solveSymbolInParentContext(name);
    }

    @Override
    public Optional<Value> solveSymbolAsValue(String name) {
        if (wrappedNode.getParameter().isPresent()) {
            SymbolDeclarator sb = JavaParserFactory.getSymbolDeclarator(
                    wrappedNode.getParameter().get(), typeSolver);
            Optional<Value> symbolReference = solveWithAsValue(sb, name);
            if (symbolReference.isPresent()) {
                return symbolReference;
            }
        }

        return solveSymbolAsValueInParentContext(name);
    }

    @Override
    public SymbolReference<ResolvedMethodDeclaration> solveMethod(
            String name,
            List<ResolvedType> argumentsTypes,
            boolean staticOnly,
            ResolvedReferenceTypeDeclaration invocationContext) {
        return solveMethodInParentContext(name, argumentsTypes, false, invocationContext);
    }

    @Override
    public List<VariableDeclarator> localVariablesExposedToChild(Node child) {
        return Collections.emptyList();
    }

    @Override
    public List<Parameter> parametersExposedToChild(Node child) {
        if (getWrappedNode().getParameter().isPresent()
                && getWrappedNode().getBlock().isPresent()
                && child == getWrappedNode().getBlock().get()) {
            return Collections.singletonList(getWrappedNode().getParameter().get());
        }
        return Collections.emptyList();
    }
}
