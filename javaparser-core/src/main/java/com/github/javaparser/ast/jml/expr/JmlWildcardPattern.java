/* This file is part of jmltoolkit project - https://github.com/jmltoolkit
 * jmltk is licensed under the Lesser GNU General Public License Version 2 and Apache License
 * SPDX-License-Identifier: LGPL-3.0-or-later Apache-2.0
 */
package com.github.javaparser.ast.jml.expr;

import com.github.javaparser.TokenRange;
import com.github.javaparser.ast.AllFieldsConstructor;
import com.github.javaparser.ast.Generated;
import com.github.javaparser.ast.visitor.CloneVisitor;
import com.github.javaparser.ast.visitor.GenericVisitor;
import com.github.javaparser.ast.visitor.VoidVisitor;
import com.github.javaparser.metamodel.JavaParserMetaModel;
import com.github.javaparser.metamodel.JmlWildcardPatternMetaModel;
import org.jspecify.annotations.Nullable;

import java.util.Optional;
import java.util.function.Consumer;

/**
 * The wildcard pattern {@code _} in a JML {@code \match}.
 */
public class JmlWildcardPattern extends JmlPattern {

    @AllFieldsConstructor
    public JmlWildcardPattern() {
        this(null);
    }

    /**
     * This constructor is used by the parser and is considered private.
     */
    @Generated("com.github.javaparser.generator.core.node.MainConstructorGenerator")
    public JmlWildcardPattern(@Nullable TokenRange tokenRange) {
        super(tokenRange);
        customInitialization();
    }

    @Override
    @Generated("com.github.javaparser.generator.core.node.AcceptGenerator")
    public <R extends @Nullable Object, A extends @Nullable Object> R accept(
            final GenericVisitor<R, A> v, final A arg) {
        return v.visit(this, arg);
    }

    @Override
    @Generated("com.github.javaparser.generator.core.node.AcceptGenerator")
    public <A extends @Nullable Object> void accept(final VoidVisitor<A> v, final A arg) {
        v.visit(this, arg);
    }

    @Override
    @Generated("com.github.javaparser.generator.core.node.CloneGenerator")
    public JmlWildcardPattern clone() {
        return (JmlWildcardPattern) accept(new CloneVisitor(), null);
    }

    public boolean isJmlWildcardPattern() {
        return true;
    }

    public JmlWildcardPattern asJmlWildcardPattern() {
        return this;
    }

    public Optional<JmlWildcardPattern> toJmlWildcardPattern() {
        return Optional.of(this);
    }

    public void ifJmlWildcardPattern(Consumer<JmlWildcardPattern> action) {
        action.accept(this);
    }

    @Override
    @Generated("com.github.javaparser.generator.core.node.GetMetaModelGenerator")
    public JmlWildcardPatternMetaModel getMetaModel() {
        return JavaParserMetaModel.jmlWildcardPatternMetaModel;
    }
}
