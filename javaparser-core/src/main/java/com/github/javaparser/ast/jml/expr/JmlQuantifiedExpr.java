/* This file is part of jmltoolkit project - https://github.com/jmltoolkit
 * jmltk is licensed under the Lesser GNU General Public License Version 2 and Apache License
 * SPDX-License-Identifier: LGPL-3.0-or-later Apache-2.0
 */
package com.github.javaparser.ast.jml.expr;

import com.github.javaparser.JavaToken;
import com.github.javaparser.TokenRange;
import com.github.javaparser.ast.AllFieldsConstructor;
import com.github.javaparser.ast.Generated;
import com.github.javaparser.ast.Node;
import com.github.javaparser.ast.NodeList;
import com.github.javaparser.ast.body.VariableDeclarator;
import com.github.javaparser.ast.expr.Expression;
import com.github.javaparser.ast.jml.JmlKeyword;
import com.github.javaparser.ast.nodeTypes.NodeWithVariables;
import com.github.javaparser.ast.observer.ObservableProperty;
import com.github.javaparser.ast.type.Type;
import com.github.javaparser.ast.visitor.CloneVisitor;
import com.github.javaparser.ast.visitor.GenericVisitor;
import com.github.javaparser.ast.visitor.VoidVisitor;
import com.github.javaparser.metamodel.DerivedProperty;
import com.github.javaparser.metamodel.JavaParserMetaModel;
import com.github.javaparser.metamodel.JmlQuantifiedExprMetaModel;
import com.github.javaparser.metamodel.NonEmptyProperty;
import org.jspecify.annotations.NonNull;
import org.jspecify.annotations.Nullable;

import java.util.Arrays;
import java.util.Objects;
import java.util.Optional;
import java.util.function.Consumer;

import static com.github.javaparser.utils.Utils.assertNotNull;

/**
 * 12.4.24.2 Generalized Quantifiers
 * https://www.cs.ucf.edu/~leavens/JML/jmlrefman/jmlrefman_12.html#SEC163
 *
 * @author Alexander Weigl
 */
public class JmlQuantifiedExpr extends JmlExpression implements NodeWithVariables<JmlQuantifiedExpr> {

    public interface JmlBinder extends JmlKeyword {}

    /**
     * 12.4.24.2 Generalized Quantifiers
     */
    public enum JmlDefaultBinder implements JmlBinder {
        FORALL("\\forall"),
        EXISTS("\\exists"),
        NUM_OF("\\num_of"),
        MIN("\\min"),
        MAX("\\max"),
        SUM("\\sum"),
        BSUM("\\bsum"),
        UNION("\\infinite_union"),
        SEQDEF("\\seq_def"),
        PRODUCT("\\product"),
        CHOOSE("\\choose");

        public final String symbol;

        JmlDefaultBinder(String symbol) {
            this.symbol = symbol;
        }

        public static JmlBinder valueOf(JavaToken binder) {
            Optional<JmlDefaultBinder> b = Arrays.stream(values())
                    .filter(it -> binder.getText().equals(it.symbol))
                    .findFirst();
            if (b.isPresent()) return b.get();
            else {
                return binder::getText;
                // throw new IllegalArgumentException(String.format("Unknown binder %s", binder.getText()));
            }
        }

        @Override
        public String jmlSymbol() {
            return symbol;
        }
    }

    private JmlBinder binder;

    @NonEmptyProperty
    private NodeList<VariableDeclarator> variables;

    @NonEmptyProperty
    private NodeList<Expression> expressions;

    public JmlQuantifiedExpr() {
        this(null, JmlDefaultBinder.EXISTS, new NodeList<>(), new NodeList<>());
    }

    public JmlQuantifiedExpr(final NodeList<VariableDeclarator> variables, final Expression expressions) {
        this(null, JmlDefaultBinder.EXISTS, variables, new NodeList<>(expressions));
    }

    @AllFieldsConstructor
    public JmlQuantifiedExpr(
            final JmlBinder binder, final NodeList<VariableDeclarator> variables, final Expression expressions) {
        this(null, binder, variables, new NodeList<>(expressions));
    }

    public JmlQuantifiedExpr(
            TokenRange tokenRange,
            JavaToken binder,
            NodeList<VariableDeclarator> variables,
            NodeList<Expression> expressions) {
        this(tokenRange, JmlDefaultBinder.valueOf(binder), variables, new NodeList<>(expressions));
    }

    /**
     * This constructor is used by the parser and is considered private.
     */
    @Generated("com.github.javaparser.generator.core.node.MainConstructorGenerator")
    public JmlQuantifiedExpr(
            @Nullable TokenRange tokenRange,
            JmlBinder binder,
            NodeList<VariableDeclarator> variables,
            NodeList<Expression> expressions) {
        super(tokenRange);
        setBinder(binder);
        setVariables(variables);
        setExpressions(expressions);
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
    @Generated("com.github.javaparser.generator.core.node.TypeCastingGenerator")
    public boolean isJmlBindingExpr() {
        return true;
    }

    @Override
    @Generated("com.github.javaparser.generator.core.node.TypeCastingGenerator")
    public JmlQuantifiedExpr asJmlBindingExpr() {
        return this;
    }

    @Override
    @Generated("com.github.javaparser.generator.core.node.TypeCastingGenerator")
    public Optional<JmlQuantifiedExpr> toJmlBindingExpr() {
        return Optional.of(this);
    }

    @Override
    @Generated("com.github.javaparser.generator.core.node.TypeCastingGenerator")
    public void ifJmlBindingExpr(Consumer<JmlQuantifiedExpr> action) {
        action.accept(this);
    }

    @Generated("com.github.javaparser.generator.core.node.PropertyGenerator")
    public NodeList<Expression> getExpressions() {
        return expressions;
    }

    @Generated("com.github.javaparser.generator.core.node.PropertyGenerator")
    public JmlQuantifiedExpr setExpressions(final @NonNull() NodeList<Expression> expressions) {
        assertNotNull(expressions);
        if (expressions == this.expressions) {
            return this;
        }
        notifyPropertyChange(ObservableProperty.EXPRESSIONS, this.expressions, expressions);
        if (this.expressions != null) this.expressions.setParentNode(null);
        this.expressions = expressions;
        setAsParentNodeOf(expressions);
        return this;
    }

    @Generated("com.github.javaparser.generator.core.node.PropertyGenerator")
    public NodeList<VariableDeclarator> getVariables() {
        return variables;
    }

    @Generated("com.github.javaparser.generator.core.node.PropertyGenerator")
    public JmlQuantifiedExpr setVariables(final @NonNull() NodeList<VariableDeclarator> variables) {
        assertNotNull(variables);
        if (variables == this.variables) {
            return this;
        }
        notifyPropertyChange(ObservableProperty.VARIABLES, this.variables, variables);
        if (this.variables != null) this.variables.setParentNode(null);
        this.variables = variables;
        setAsParentNodeOf(variables);
        return this;
    }

    @Override
    @Generated("com.github.javaparser.generator.core.node.RemoveMethodGenerator")
    public boolean remove(Node node) {
        if (node == null) {
            return false;
        }
        for (int i = 0; i < expressions.size(); i++) {
            if (expressions.get(i) == node) {
                expressions.remove(i);
                return true;
            }
        }
        for (int i = 0; i < variables.size(); i++) {
            if (variables.get(i) == node) {
                variables.remove(i);
                return true;
            }
        }
        return super.remove(node);
    }

    @Override
    @Generated("com.github.javaparser.generator.core.node.ReplaceMethodGenerator")
    public boolean replace(Node node, Node replacementNode) {
        if (node == null) {
            return false;
        }
        for (int i = 0; i < expressions.size(); i++) {
            if (expressions.get(i) == node) {
                expressions.set(i, (Expression) replacementNode);
                return true;
            }
        }
        for (int i = 0; i < variables.size(); i++) {
            if (variables.get(i) == node) {
                variables.set(i, (VariableDeclarator) replacementNode);
                return true;
            }
        }
        return super.replace(node, replacementNode);
    }

    @Override
    @Generated("com.github.javaparser.generator.core.node.CloneGenerator")
    public JmlQuantifiedExpr clone() {
        return (JmlQuantifiedExpr) accept(new CloneVisitor(), null);
    }

    @Generated("com.github.javaparser.generator.core.node.PropertyGenerator")
    public JmlBinder getBinder() {
        return binder;
    }

    @Generated("com.github.javaparser.generator.core.node.PropertyGenerator")
    public JmlQuantifiedExpr setBinder(final @NonNull() JmlBinder binder) {
        assertNotNull(binder);
        if (binder == this.binder) {
            return this;
        }
        notifyPropertyChange(ObservableProperty.BINDER, this.binder, binder);
        this.binder = binder;
        return this;
    }

    @Override
    @Generated("com.github.javaparser.generator.core.node.TypeCastingGenerator")
    public boolean isJmlQuantifiedExpr() {
        return true;
    }

    @Override
    @Generated("com.github.javaparser.generator.core.node.TypeCastingGenerator")
    public JmlQuantifiedExpr asJmlQuantifiedExpr() {
        return this;
    }

    @Override
    @Generated("com.github.javaparser.generator.core.node.TypeCastingGenerator")
    public Optional<JmlQuantifiedExpr> toJmlQuantifiedExpr() {
        return Optional.of(this);
    }

    @Override
    @Generated("com.github.javaparser.generator.core.node.TypeCastingGenerator")
    public void ifJmlQuantifiedExpr(Consumer<JmlQuantifiedExpr> action) {
        action.accept(this);
    }

    @Override
    @Generated("com.github.javaparser.generator.core.node.GetMetaModelGenerator")
    public JmlQuantifiedExprMetaModel getMetaModel() {
        return JavaParserMetaModel.jmlQuantifiedExprMetaModel;
    }

    /**
     * The "one type printed once" scheme (used by the pretty printer and the concrete
     * syntax model) only applies to classic bindings that share a single leading type.
     * Bindings carrying an iterable domain ({@link JmlQuantifiedVariable}) print their
     * own type, so the derived common type is intentionally reported as absent for them.
     */
    @Override
    @DerivedProperty
    public Optional<Type> getMaximumCommonType() {
        if (getVariables().stream().anyMatch(variable -> variable instanceof JmlQuantifiedVariable)) {
            return Optional.empty();
        }
        return NodeWithVariables.super.getMaximumCommonType();
    }

    @com.github.javaparser.ast.key.IgnoreLexPrinting()
    @Generated("com.github.javaparser.generator.core.node.PropertyGenerator")
    public @NonNull() JmlBinder binder() {
        return Objects.requireNonNull(binder);
    }

    @com.github.javaparser.ast.key.IgnoreLexPrinting()
    @Generated("com.github.javaparser.generator.core.node.PropertyGenerator")
    public @NonNull() NodeList<Expression> expressions() {
        return Objects.requireNonNull(expressions);
    }

    @com.github.javaparser.ast.key.IgnoreLexPrinting()
    @Generated("com.github.javaparser.generator.core.node.PropertyGenerator")
    public @NonNull() NodeList<VariableDeclarator> variables() {
        return Objects.requireNonNull(variables);
    }
}
