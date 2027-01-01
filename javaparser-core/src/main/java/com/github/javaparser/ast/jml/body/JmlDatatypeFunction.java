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
import com.github.javaparser.ast.body.Parameter;
import com.github.javaparser.ast.expr.Expression;
import com.github.javaparser.ast.expr.SimpleName;
import com.github.javaparser.ast.nodeTypes.NodeWithSimpleName;
import com.github.javaparser.ast.observer.ObservableProperty;
import com.github.javaparser.ast.type.Type;
import com.github.javaparser.ast.visitor.CloneVisitor;
import com.github.javaparser.ast.visitor.GenericVisitor;
import com.github.javaparser.ast.visitor.VoidVisitor;
import com.github.javaparser.metamodel.JavaParserMetaModel;
import com.github.javaparser.metamodel.JmlDatatypeFunctionMetaModel;
import com.github.javaparser.metamodel.OptionalProperty;
import org.jspecify.annotations.NonNull;
import org.jspecify.annotations.Nullable;

import java.util.Objects;
import java.util.Optional;
import java.util.function.Consumer;

import static com.github.javaparser.utils.Utils.assertNotNull;

/**
 * A function declared inside a JML {@code \datatype}, e.g.
 * {@code int length(List<A> xs) = \match xs { … };} or
 * {@code List<A> append(List<A> xs, List<A> ys);}.
 *
 * <p>The optional {@link #getBody() body} is the default expression; the
 * {@link #getClauses() clauses} are the equations, tried top-to-bottom before the
 * default.
 */
public class JmlDatatypeFunction extends Node implements NodeWithSimpleName<JmlDatatypeFunction> {

    private Type type;

    private SimpleName name;

    private NodeList<Parameter> parameters;

    @OptionalProperty
    private Expression body;

    private NodeList<JmlDatatypeFunctionClause> clauses;

    @AllFieldsConstructor
    public JmlDatatypeFunction(
            Type type,
            SimpleName name,
            NodeList<Parameter> parameters,
            Expression body,
            NodeList<JmlDatatypeFunctionClause> clauses) {
        this(null, type, name, parameters, body, clauses);
    }

    /**
     * This constructor is used by the parser and is considered private.
     */
    @Generated("com.github.javaparser.generator.core.node.MainConstructorGenerator")
    public JmlDatatypeFunction(
            @Nullable TokenRange tokenRange,
            Type type,
            SimpleName name,
            NodeList<Parameter> parameters,
            @Nullable Expression body,
            NodeList<JmlDatatypeFunctionClause> clauses) {
        super(tokenRange);
        setType(type);
        setName(name);
        setParameters(parameters);
        setBody(body);
        setClauses(clauses);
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
    public Type getType() {
        return type;
    }

    @Generated("com.github.javaparser.generator.core.node.PropertyGenerator")
    public JmlDatatypeFunction setType(final @NonNull() Type type) {
        assertNotNull(type);
        if (type == this.type) {
            return this;
        }
        notifyPropertyChange(ObservableProperty.TYPE, this.type, type);
        if (this.type != null) this.type.setParentNode(null);
        this.type = type;
        setAsParentNodeOf(type);
        return this;
    }

    @Generated("com.github.javaparser.generator.core.node.PropertyGenerator")
    public SimpleName getName() {
        return name;
    }

    @Generated("com.github.javaparser.generator.core.node.PropertyGenerator")
    public JmlDatatypeFunction setName(final @NonNull() SimpleName name) {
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
    public NodeList<Parameter> getParameters() {
        return parameters;
    }

    @Generated("com.github.javaparser.generator.core.node.PropertyGenerator")
    public JmlDatatypeFunction setParameters(final @NonNull() NodeList<Parameter> parameters) {
        assertNotNull(parameters);
        if (parameters == this.parameters) {
            return this;
        }
        notifyPropertyChange(ObservableProperty.PARAMETERS, this.parameters, parameters);
        if (this.parameters != null) this.parameters.setParentNode(null);
        this.parameters = parameters;
        setAsParentNodeOf(parameters);
        return this;
    }

    @Generated("com.github.javaparser.generator.core.node.PropertyGenerator")
    public Optional<Expression> getBody() {
        return Optional.ofNullable(body);
    }

    @Generated("com.github.javaparser.generator.core.node.PropertyGenerator")
    public JmlDatatypeFunction setBody(final @Nullable() Expression body) {
        if (body == this.body) {
            return this;
        }
        notifyPropertyChange(ObservableProperty.BODY, this.body, body);
        if (this.body != null) this.body.setParentNode(null);
        this.body = body;
        setAsParentNodeOf(body);
        return this;
    }

    @Generated("com.github.javaparser.generator.core.node.PropertyGenerator")
    public NodeList<JmlDatatypeFunctionClause> getClauses() {
        return clauses;
    }

    @Generated("com.github.javaparser.generator.core.node.PropertyGenerator")
    public JmlDatatypeFunction setClauses(final @NonNull() NodeList<JmlDatatypeFunctionClause> clauses) {
        assertNotNull(clauses);
        if (clauses == this.clauses) {
            return this;
        }
        notifyPropertyChange(ObservableProperty.CLAUSES, this.clauses, clauses);
        if (this.clauses != null) this.clauses.setParentNode(null);
        this.clauses = clauses;
        setAsParentNodeOf(clauses);
        return this;
    }

    @Override
    @Generated("com.github.javaparser.generator.core.node.ReplaceMethodGenerator")
    public boolean replace(Node node, Node replacementNode) {
        if (node == null) {
            return false;
        }
        if (body != null) {
            if (node == body) {
                setBody((Expression) replacementNode);
                return true;
            }
        }
        for (int i = 0; i < clauses.size(); i++) {
            if (clauses.get(i) == node) {
                clauses.set(i, (JmlDatatypeFunctionClause) replacementNode);
                return true;
            }
        }
        if (node == name) {
            setName((SimpleName) replacementNode);
            return true;
        }
        for (int i = 0; i < parameters.size(); i++) {
            if (parameters.get(i) == node) {
                parameters.set(i, (Parameter) replacementNode);
                return true;
            }
        }
        if (node == type) {
            setType((Type) replacementNode);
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
        if (body != null) {
            if (node == body) {
                removeBody();
                return true;
            }
        }
        for (int i = 0; i < clauses.size(); i++) {
            if (clauses.get(i) == node) {
                clauses.remove(i);
                return true;
            }
        }
        for (int i = 0; i < parameters.size(); i++) {
            if (parameters.get(i) == node) {
                parameters.remove(i);
                return true;
            }
        }
        return super.remove(node);
    }

    @Override
    @Generated("com.github.javaparser.generator.core.node.CloneGenerator")
    public JmlDatatypeFunction clone() {
        return (JmlDatatypeFunction) accept(new CloneVisitor(), null);
    }

    @Generated("com.github.javaparser.generator.core.node.TypeCastingGenerator")
    public boolean isJmlDatatypeFunction() {
        return true;
    }

    @Generated("com.github.javaparser.generator.core.node.TypeCastingGenerator")
    public JmlDatatypeFunction asJmlDatatypeFunction() {
        return this;
    }

    @Generated("com.github.javaparser.generator.core.node.TypeCastingGenerator")
    public Optional<JmlDatatypeFunction> toJmlDatatypeFunction() {
        return Optional.of(this);
    }

    @Generated("com.github.javaparser.generator.core.node.TypeCastingGenerator")
    public void ifJmlDatatypeFunction(Consumer<JmlDatatypeFunction> action) {
        action.accept(this);
    }

    @com.github.javaparser.ast.key.IgnoreLexPrinting()
    @Generated("com.github.javaparser.generator.core.node.PropertyGenerator")
    public @NonNull() Type type() {
        return Objects.requireNonNull(type);
    }

    @com.github.javaparser.ast.key.IgnoreLexPrinting()
    @Generated("com.github.javaparser.generator.core.node.PropertyGenerator")
    public @NonNull() SimpleName name() {
        return Objects.requireNonNull(name);
    }

    @com.github.javaparser.ast.key.IgnoreLexPrinting()
    @Generated("com.github.javaparser.generator.core.node.PropertyGenerator")
    public @NonNull() NodeList<Parameter> parameters() {
        return Objects.requireNonNull(parameters);
    }

    @com.github.javaparser.ast.key.IgnoreLexPrinting()
    @Generated("com.github.javaparser.generator.core.node.PropertyGenerator")
    public @NonNull() NodeList<JmlDatatypeFunctionClause> clauses() {
        return Objects.requireNonNull(clauses);
    }

    @com.github.javaparser.ast.key.IgnoreLexPrinting()
    @Generated("com.github.javaparser.generator.core.node.PropertyGenerator")
    public @Nullable() Expression body() {
        return body;
    }

    @Generated("com.github.javaparser.generator.core.node.RemoveMethodGenerator")
    public JmlDatatypeFunction removeBody() {
        return setBody((Expression) null);
    }

    @Override
    @Generated("com.github.javaparser.generator.core.node.GetMetaModelGenerator")
    public JmlDatatypeFunctionMetaModel getMetaModel() {
        return JavaParserMetaModel.jmlDatatypeFunctionMetaModel;
    }
}
