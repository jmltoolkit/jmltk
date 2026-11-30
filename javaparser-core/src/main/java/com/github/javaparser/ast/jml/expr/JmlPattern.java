/* This file is part of jmltoolkit project - https://github.com/jmltoolkit
 * jmltk is licensed under the Lesser GNU General Public License Version 2 and Apache License
 * SPDX-License-Identifier: LGPL-3.0-or-later Apache-2.0
 */
package com.github.javaparser.ast.jml.expr;

import com.github.javaparser.TokenRange;
import com.github.javaparser.ast.AllFieldsConstructor;
import com.github.javaparser.ast.Generated;
import com.github.javaparser.ast.Node;
import com.github.javaparser.ast.visitor.CloneVisitor;
import com.github.javaparser.metamodel.JavaParserMetaModel;
import com.github.javaparser.metamodel.JmlPatternMetaModel;

/**
 * Base class for patterns used in JML {@code \match} expressions.
 *
 * <p>Currently the concrete patterns are {@link JmlConstructorPattern},
 * {@link JmlVariablePattern} and {@link JmlWildcardPattern}.
 */
public abstract class JmlPattern extends Node {

    @AllFieldsConstructor
    public JmlPattern() {
        this(null);
    }

    /**
     * This constructor is used by the parser and is considered private.
     */
    @Generated("com.github.javaparser.generator.core.node.MainConstructorGenerator")
    public JmlPattern(TokenRange tokenRange) {
        super(tokenRange);
        customInitialization();
    }

    @Override
    @Generated("com.github.javaparser.generator.core.node.CloneGenerator")
    public JmlPattern clone() {
        return (JmlPattern) accept(new CloneVisitor(), null);
    }

    @Override
    public JmlPatternMetaModel getMetaModel() {
        return JavaParserMetaModel.jmlPatternMetaModel;
    }
}
