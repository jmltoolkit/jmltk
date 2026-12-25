/* This file is part of jmltoolkit project - https://github.com/jmltoolkit
 * jmltk is licensed under the Lesser GNU General Public License Version 2 and Apache License
 * SPDX-License-Identifier: LGPL-3.0-or-later Apache-2.0
 */
package com.github.javaparser.symbolsolver.javaparsermodel.contexts;

import com.github.javaparser.ast.expr.Expression;
import com.github.javaparser.resolution.TypeSolver;

/**
 * @author Johannes Coetzee
 */
public class ExpressionContext<N extends Expression> extends AbstractJavaParserContext<N> {

    public ExpressionContext(N wrappedNode, TypeSolver typeSolver) {
        super(wrappedNode, typeSolver);
    }
}
