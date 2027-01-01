/* This file is part of jmltoolkit project - https://github.com/jmltoolkit
 * jmltk is licensed under the Lesser GNU General Public License Version 2 and Apache License
 * SPDX-License-Identifier: LGPL-3.0-or-later Apache-2.0
 */
package com.github.javaparser.ast.jml.body;

import com.github.javaparser.TokenRange;
import com.github.javaparser.ast.AllFieldsConstructor;
import com.github.javaparser.ast.Generated;
import com.github.javaparser.ast.Node;
import com.github.javaparser.ast.NodeList;
import com.github.javaparser.ast.expr.Expression;
import com.github.javaparser.ast.expr.SimpleName;
import com.github.javaparser.ast.jml.expr.JmlPattern;
import com.github.javaparser.ast.nodeTypes.NodeWithSimpleName;
import com.github.javaparser.ast.observer.ObservableProperty;
import com.github.javaparser.ast.visitor.CloneVisitor;
import com.github.javaparser.ast.visitor.GenericVisitor;
import com.github.javaparser.ast.visitor.VoidVisitor;
import com.github.javaparser.metamodel.JavaParserMetaModel;
import com.github.javaparser.metamodel.JmlDatatypeFunctionClauseMetaModel;
import org.jspecify.annotations.NonNull;
import org.jspecify.annotations.Nullable;

import java.util.Objects;
import java.util.Optional;
import java.util.function.Consumer;

import static com.github.javaparser.utils.Utils.assertNotNull;

/**
 * One equation of a JML datatype function, e.g.
 * {@code append(cons(h, t), ys) = cons(h, append(t, ys));}.
 *
 * <p>{@link #getName()} is the written name; the validator checks that it matches the
 * preceding {@link JmlDatatypeFunction}.
 */
public class JmlDatatypeFunctionClause extends Node implements NodeWithSimpleName<JmlDatatypeFunctionClause> {

    private SimpleName name;

    private NodeList<JmlPattern> patterns;

    private Expression body;

    @AllFieldsConstructor
    public JmlDatatypeFunctionClause(SimpleName name, NodeList<JmlPattern> patterns, Expression body) {
        this(null, name, patterns, body);
    }

    /**
     * This constructor is used by the parser and is considered private.
     */
    @Generated("com.github.javaparser.generator.core.node.MainConstructorGenerator")
    public JmlDatatypeFunctionClause(
            @Nullable TokenRange tokenRange, SimpleName name, NodeList<JmlPattern> patterns, Expression body) {
        super(tokenRange);
        setName(name);
        setPatterns(patterns);
        setBody(body);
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

    @Generated("com.github.javaparser.generator.core.node.PropertyGenerator")
    public SimpleName getName() {
        return name;
    }

    @Generated("com.github.javaparser.generator.core.node.PropertyGenerator")
    public JmlDatatypeFunctionClause setName(final @NonNull() SimpleName name) {
        assertNotNull(name);
        if (name == this.name) {
            return this;
        }
        notifyPropertyChange(ObservableProperty.NAME, this.name, name);
        if (this.name != null) this.name.setParentNode(null);
        this.name = name;
        setAsParentNodeOf(name);
        return this;
    }

    @Generated("com.github.javaparser.generator.core.node.PropertyGenerator")
    public NodeList<JmlPattern> getPatterns() {
        return patterns;
    }

    @Generated("com.github.javaparser.generator.core.node.PropertyGenerator")
    public JmlDatatypeFunctionClause setPatterns(final @NonNull() NodeList<JmlPattern> patterns) {
        assertNotNull(patterns);
        if (patterns == this.patterns) {
            return this;
        }
        notifyPropertyChange(ObservableProperty.PATTERNS, this.patterns, patterns);
        if (this.patterns != null) this.patterns.setParentNode(null);
        this.patterns = patterns;
        setAsParentNodeOf(patterns);
        return this;
    }

    @Generated("com.github.javaparser.generator.core.node.PropertyGenerator")
    public Expression getBody() {
        return body;
    }

    @Generated("com.github.javaparser.generator.core.node.PropertyGenerator")
    public JmlDatatypeFunctionClause setBody(final @NonNull() Expression body) {
        assertNotNull(body);
        if (body == this.body) {
            return this;
        }
        notifyPropertyChange(ObservableProperty.BODY, this.body, body);
        if (this.body != null) this.body.setParentNode(null);
        this.body = body;
        setAsParentNodeOf(body);
        return this;
    }

    @Override
    @Generated("com.github.javaparser.generator.core.node.ReplaceMethodGenerator")
    public boolean replace(Node node, Node replacementNode) {
        if (node == null) {
            return false;
        }
        if (node == body) {
            setBody((Expression) replacementNode);
            return true;
        }
        if (node == name) {
            setName((SimpleName) replacementNode);
            return true;
        }
        for (int i = 0; i < patterns.size(); i++) {
            if (patterns.get(i) == node) {
                patterns.set(i, (JmlPattern) replacementNode);
                return true;
            }
        }
        return super.replace(node, replacementNode);
    }

    @Override
    @Generated("com.github.javaparser.generator.core.node.RemoveMethodGenerator")
    public boolean remove(Node node) {
        if (node == null) {
            return false;
        }
        for (int i = 0; i < patterns.size(); i++) {
            if (patterns.get(i) == node) {
                patterns.remove(i);
                return true;
            }
        }
        return super.remove(node);
    }

    @Override
    @Generated("com.github.javaparser.generator.core.node.CloneGenerator")
    public JmlDatatypeFunctionClause clone() {
        return (JmlDatatypeFunctionClause) accept(new CloneVisitor(), null);
    }

    @Override
    @Generated("com.github.javaparser.generator.core.node.GetMetaModelGenerator")
    public JmlDatatypeFunctionClauseMetaModel getMetaModel() {
        return JavaParserMetaModel.jmlDatatypeFunctionClauseMetaModel;
    }

    @Generated("com.github.javaparser.generator.core.node.TypeCastingGenerator")
    public boolean isJmlDatatypeFunctionClause() {
        return true;
    }

    @Generated("com.github.javaparser.generator.core.node.TypeCastingGenerator")
    public JmlDatatypeFunctionClause asJmlDatatypeFunctionClause() {
        return this;
    }

    @Generated("com.github.javaparser.generator.core.node.TypeCastingGenerator")
    public Optional<JmlDatatypeFunctionClause> toJmlDatatypeFunctionClause() {
        return Optional.of(this);
    }

    @Generated("com.github.javaparser.generator.core.node.TypeCastingGenerator")
    public void ifJmlDatatypeFunctionClause(Consumer<JmlDatatypeFunctionClause> action) {
        action.accept(this);
    }

    @com.github.javaparser.ast.key.IgnoreLexPrinting()
    @Generated("com.github.javaparser.generator.core.node.PropertyGenerator")
    public @NonNull() SimpleName name() {
        return Objects.requireNonNull(name);
    }

    @com.github.javaparser.ast.key.IgnoreLexPrinting()
    @Generated("com.github.javaparser.generator.core.node.PropertyGenerator")
    public @NonNull() NodeList<JmlPattern> patterns() {
        return Objects.requireNonNull(patterns);
    }

    @com.github.javaparser.ast.key.IgnoreLexPrinting()
    @Generated("com.github.javaparser.generator.core.node.PropertyGenerator")
    public @NonNull() Expression body() {
        return Objects.requireNonNull(body);
    }
}
