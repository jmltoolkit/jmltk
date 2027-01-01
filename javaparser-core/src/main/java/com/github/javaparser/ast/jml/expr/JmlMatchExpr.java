/* This file is part of jmltoolkit project - https://github.com/jmltoolkit
 * jmltk is licensed under the Lesser GNU General Public License Version 2 and Apache License
 * SPDX-License-Identifier: LGPL-3.0-or-later Apache-2.0
 */
package com.github.javaparser.ast.jml.expr;

import com.github.javaparser.TokenRange;
import com.github.javaparser.ast.AllFieldsConstructor;
import com.github.javaparser.ast.Generated;
import com.github.javaparser.ast.Node;
import com.github.javaparser.ast.NodeList;
import com.github.javaparser.ast.expr.Expression;
import com.github.javaparser.ast.observer.ObservableProperty;
import com.github.javaparser.ast.visitor.CloneVisitor;
import com.github.javaparser.ast.visitor.GenericVisitor;
import com.github.javaparser.ast.visitor.VoidVisitor;
import com.github.javaparser.metamodel.JavaParserMetaModel;
import com.github.javaparser.metamodel.JmlMatchExprMetaModel;
import org.jspecify.annotations.NonNull;
import org.jspecify.annotations.Nullable;

import java.util.Objects;
import java.util.Optional;
import java.util.function.Consumer;

import static com.github.javaparser.utils.Utils.assertNotNull;

/**
 * A JML {@code \match} expression, e.g.
 *
 * <pre>{@code
 * \match xs { case nil() => 0; case cons(h, t) => 1 + length(t); }
 * }</pre>
 *
 * <p>Arms are tried in order; the match must be exhaustive (checked by the JML
 * datatype validator). Construction represents a spec-only value: no Java code is
 * generated.
 */
public class JmlMatchExpr extends JmlExpression {

    private Expression selector;

    private NodeList<JmlMatchArm> arms;

    @AllFieldsConstructor
    public JmlMatchExpr(Expression selector, NodeList<JmlMatchArm> arms) {
        this(null, selector, arms);
    }

    /**
     * This constructor is used by the parser and is considered private.
     */
    @Generated("com.github.javaparser.generator.core.node.MainConstructorGenerator")
    public JmlMatchExpr(@Nullable TokenRange tokenRange, Expression selector, NodeList<JmlMatchArm> arms) {
        super(tokenRange);
        setSelector(selector);
        setArms(arms);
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
    public Expression getSelector() {
        return selector;
    }

    @Generated("com.github.javaparser.generator.core.node.PropertyGenerator")
    public JmlMatchExpr setSelector(final @NonNull() Expression selector) {
        assertNotNull(selector);
        if (selector == this.selector) {
            return this;
        }
        notifyPropertyChange(ObservableProperty.SELECTOR, this.selector, selector);
        if (this.selector != null) this.selector.setParentNode(null);
        this.selector = selector;
        setAsParentNodeOf(selector);
        return this;
    }

    @Generated("com.github.javaparser.generator.core.node.PropertyGenerator")
    public NodeList<JmlMatchArm> getArms() {
        return arms;
    }

    @Generated("com.github.javaparser.generator.core.node.PropertyGenerator")
    public JmlMatchExpr setArms(final @NonNull() NodeList<JmlMatchArm> arms) {
        assertNotNull(arms);
        if (arms == this.arms) {
            return this;
        }
        notifyPropertyChange(ObservableProperty.ARMS, this.arms, arms);
        if (this.arms != null) this.arms.setParentNode(null);
        this.arms = arms;
        setAsParentNodeOf(arms);
        return this;
    }

    @Override
    @Generated("com.github.javaparser.generator.core.node.ReplaceMethodGenerator")
    public boolean replace(Node node, Node replacementNode) {
        if (node == null) {
            return false;
        }
        for (int i = 0; i < arms.size(); i++) {
            if (arms.get(i) == node) {
                arms.set(i, (JmlMatchArm) replacementNode);
                return true;
            }
        }
        if (node == selector) {
            setSelector((Expression) replacementNode);
            return true;
        }
        return super.replace(node, replacementNode);
    }

    @Override
    @Generated("com.github.javaparser.generator.core.node.RemoveMethodGenerator")
    public boolean remove(Node node) {
        if (node == null) {
            return false;
        }
        for (int i = 0; i < arms.size(); i++) {
            if (arms.get(i) == node) {
                arms.remove(i);
                return true;
            }
        }
        return super.remove(node);
    }

    @Override
    @Generated("com.github.javaparser.generator.core.node.CloneGenerator")
    public JmlMatchExpr clone() {
        return (JmlMatchExpr) accept(new CloneVisitor(), null);
    }

    @Override
    @Generated("com.github.javaparser.generator.core.node.TypeCastingGenerator")
    public boolean isJmlMatchExpr() {
        return true;
    }

    @Override
    @Generated("com.github.javaparser.generator.core.node.TypeCastingGenerator")
    public JmlMatchExpr asJmlMatchExpr() {
        return this;
    }

    @Override
    @Generated("com.github.javaparser.generator.core.node.TypeCastingGenerator")
    public Optional<JmlMatchExpr> toJmlMatchExpr() {
        return Optional.of(this);
    }

    @Override
    @Generated("com.github.javaparser.generator.core.node.TypeCastingGenerator")
    public void ifJmlMatchExpr(Consumer<JmlMatchExpr> action) {
        action.accept(this);
    }

    @com.github.javaparser.ast.key.IgnoreLexPrinting()
    @Generated("com.github.javaparser.generator.core.node.PropertyGenerator")
    public @NonNull() NodeList<JmlMatchArm> arms() {
        return Objects.requireNonNull(arms);
    }

    @com.github.javaparser.ast.key.IgnoreLexPrinting()
    @Generated("com.github.javaparser.generator.core.node.PropertyGenerator")
    public @NonNull() Expression selector() {
        return Objects.requireNonNull(selector);
    }

    @Override
    @Generated("com.github.javaparser.generator.core.node.GetMetaModelGenerator")
    public JmlMatchExprMetaModel getMetaModel() {
        return JavaParserMetaModel.jmlMatchExprMetaModel;
    }
}
