/* This file is part of jmltoolkit project - https://github.com/jmltoolkit
 * jmltk is licensed under the Lesser GNU General Public License Version 2 and Apache License
 * SPDX-License-Identifier: LGPL-3.0-or-later Apache-2.0
 */
package com.github.javaparser.symbolsolver.javaparsermodel.contexts;

import com.github.javaparser.ast.expr.TypePatternExpr;
import com.github.javaparser.ast.stmt.LabeledStmt;
import com.github.javaparser.resolution.TypeSolver;
import com.github.javaparser.symbolsolver.javaparsermodel.NormalCompletionVisitor;

import java.util.Collections;
import java.util.List;

public class LabeledStatementContext extends StatementContext<LabeledStmt> {

    public LabeledStatementContext(LabeledStmt wrappedNode, TypeSolver typeSolver) {
        super(wrappedNode, typeSolver);
    }

    /**
     * The following rule applies to a labeled statement:
     * - A pattern variable is introduced by a labeled statement L: S (where L is a label) iff
     *   (i) it is introduced by the statement S, and
     *   (ii) S does not contain a reachable break statement for which the labeled statement is the break target.
     *
     * https://docs.oracle.com/javase/specs/jls/se21/html/jls-6.html#jls-6.3.2.7
     */
    @Override
    public List<TypePatternExpr> getIntroducedTypePatterns() {
        return NormalCompletionVisitor.containsCorrespondingBreak(wrappedNode)
                ? Collections.emptyList()
                : typePatternExprsIntroducedBy(wrappedNode.getStatement(), typeSolver);
    }
}
