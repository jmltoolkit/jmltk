/* This file is part of jmltoolkit project - https://github.com/jmltoolkit
 * jmltk is licensed under the Lesser GNU General Public License Version 2 and Apache License
 * SPDX-License-Identifier: LGPL-3.0-or-later Apache-2.0
 */
package com.github.javaparser.symbolsolver.javaparsermodel.contexts;

import com.github.javaparser.ast.Node;
import com.github.javaparser.ast.body.VariableDeclarator;
import com.github.javaparser.ast.expr.TypePatternExpr;
import com.github.javaparser.ast.stmt.BlockStmt;
import com.github.javaparser.resolution.TypeSolver;
import com.github.javaparser.resolution.declarations.ResolvedTypeDeclaration;

import java.util.List;
import java.util.Optional;

public class BlockStmtContext extends StatementContext<BlockStmt> {

    public BlockStmtContext(BlockStmt wrappedNode, TypeSolver typeSolver) {
        super(wrappedNode, typeSolver);
    }

    @Override
    protected Optional<? extends ResolvedTypeDeclaration> typeExposedToChild(String name, Node child) {
        return localTypeDeclaredBefore(name, child, wrappedNode.getStatements(), typeSolver);
    }

    @Override
    public List<VariableDeclarator> localVariablesExposedToChild(Node child) {
        return localVariablesDeclaredBefore(child, wrappedNode.getStatements());
    }

    /**
     * The following rule applies to a block statement S contained in a block that is not a switch block:
     * - A pattern variable introduced by S is definitely matched at all the block statements following S, if any,
     *   in the block.
     *
     * https://docs.oracle.com/javase/specs/jls/se22/html/jls-6.html#jls-6.3.2.1
     */
    @Override
    public List<TypePatternExpr> typePatternExprsExposedToChild(Node child) {
        return typePatternExprsIntroducedBefore(child, wrappedNode.getStatements(), typeSolver);
    }
}
