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
import org.jspecify.annotations.Nullable;

import java.util.Optional;
import java.util.function.Consumer;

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
    public JmlPattern(@Nullable TokenRange tokenRange) {
        super(tokenRange);
        customInitialization();
    }

    @Override
    @Generated("com.github.javaparser.generator.core.node.CloneGenerator")
    public JmlPattern clone() {
        return (JmlPattern) accept(new CloneVisitor(), null);
    }

    @Override
    @Generated("com.github.javaparser.generator.core.node.GetMetaModelGenerator")
    public JmlPatternMetaModel getMetaModel() {
        return JavaParserMetaModel.jmlPatternMetaModel;
    }

    public boolean isJmlConstructorPattern() {
        return false;
    }

    public JmlConstructorPattern asJmlConstructorPattern() {
        throw new IllegalStateException(
                this + " is not a JmlConstructorPattern, it is a " + getClass().getSimpleName());
    }

    public Optional<JmlConstructorPattern> toJmlConstructorPattern() {
        return Optional.empty();
    }

    public void ifJmlConstructorPattern(Consumer<JmlConstructorPattern> action) {}

    public boolean isJmlVariablePattern() {
        return false;
    }

    public JmlVariablePattern asJmlVariablePattern() {
        throw new IllegalStateException(
                this + " is not a JmlVariablePattern, it is a " + getClass().getSimpleName());
    }

    public Optional<JmlVariablePattern> toJmlVariablePattern() {
        return Optional.empty();
    }

    public void ifJmlVariablePattern(Consumer<JmlVariablePattern> action) {}

    public boolean isJmlWildcardPattern() {
        return false;
    }

    public JmlWildcardPattern asJmlWildcardPattern() {
        throw new IllegalStateException(
                this + " is not a JmlWildcardPattern, it is a " + getClass().getSimpleName());
    }

    public Optional<JmlWildcardPattern> toJmlWildcardPattern() {
        return Optional.empty();
    }

    public void ifJmlWildcardPattern(Consumer<JmlWildcardPattern> action) {}
}
