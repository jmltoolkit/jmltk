/* This file is part of jmltoolkit project - https://github.com/jmltoolkit
 * jmltk is licensed under the Lesser GNU General Public License Version 2 and Apache License
 * SPDX-License-Identifier: LGPL-3.0-or-later Apache-2.0
 */
package com.github.javaparser.symbolsolver.javaparsermodel.contexts.jml;

import com.github.javaparser.ast.Node;
import com.github.javaparser.ast.body.VariableDeclarator;
import com.github.javaparser.ast.expr.TypePatternExpr;
import com.github.javaparser.ast.jml.stmt.JmlRefiningStmt;
import com.github.javaparser.resolution.TypeSolver;
import com.github.javaparser.resolution.declarations.ResolvedTypeDeclaration;
import com.github.javaparser.symbolsolver.javaparsermodel.contexts.StatementContext;

import java.util.List;
import java.util.Optional;
import java.util.stream.Collectors;

/**
 * The Java statements between the JML markers begin and end belong to the surrounding block. The markers do not
 * introduce a local scope (JML reference manual, 11.12).
 */
public class JmlRefiningStmtContext extends StatementContext<JmlRefiningStmt> {

    public JmlRefiningStmtContext(JmlRefiningStmt wrappedNode, TypeSolver typeSolver) {
        super(wrappedNode, typeSolver);
    }

    @Override
    public List<VariableDeclarator> localVariablesExposedToChild(Node child) {
        return localVariablesDeclaredBefore(child, wrappedNode.getStatements());
    }

    @Override
    protected Optional<? extends ResolvedTypeDeclaration> typeExposedToChild(String name, Node child) {
        return localTypeDeclaredBefore(name, child, wrappedNode.getStatements(), typeSolver);
    }

    @Override
    public List<TypePatternExpr> typePatternExprsExposedToChild(Node child) {
        return typePatternExprsIntroducedBefore(child, wrappedNode.getStatements(), typeSolver);
    }

    @Override
    public List<TypePatternExpr> getIntroducedTypePatterns() {
        return wrappedNode.getStatements().stream()
                .flatMap(statement -> typePatternExprsIntroducedBy(statement, typeSolver).stream())
                .collect(Collectors.toList());
    }
}
