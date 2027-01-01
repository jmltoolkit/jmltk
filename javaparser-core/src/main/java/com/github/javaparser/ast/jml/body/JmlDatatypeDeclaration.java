/* This file is part of jmltoolkit project - https://github.com/jmltoolkit
 * jmltk is licensed under the Lesser GNU General Public License Version 2 and Apache License
 * SPDX-License-Identifier: LGPL-3.0-or-later Apache-2.0
 */
package com.github.javaparser.ast.jml.body;

import com.github.javaparser.TokenRange;
import com.github.javaparser.ast.AllFieldsConstructor;
import com.github.javaparser.ast.Generated;
import com.github.javaparser.ast.Modifier;
import com.github.javaparser.ast.Node;
import com.github.javaparser.ast.NodeList;
import com.github.javaparser.ast.expr.SimpleName;
import com.github.javaparser.ast.nodeTypes.NodeWithModifiers;
import com.github.javaparser.ast.nodeTypes.NodeWithSimpleName;
import com.github.javaparser.ast.nodeTypes.modifiers.NodeWithAccessModifiers;
import com.github.javaparser.ast.observer.ObservableProperty;
import com.github.javaparser.ast.type.TypeParameter;
import com.github.javaparser.ast.visitor.CloneVisitor;
import com.github.javaparser.ast.visitor.GenericVisitor;
import com.github.javaparser.ast.visitor.VoidVisitor;
import com.github.javaparser.metamodel.JavaParserMetaModel;
import com.github.javaparser.metamodel.JmlDatatypeDeclarationMetaModel;
import org.jspecify.annotations.NonNull;
import org.jspecify.annotations.Nullable;

import java.util.Objects;
import java.util.Optional;
import java.util.function.Consumer;

import static com.github.javaparser.utils.Utils.assertNotNull;

/**
 * A JML algebraic data type declaration, e.g.
 *
 * <pre>{@code
 * //@ \datatype List<A> {
 * //@   nil();
 * //@   cons(A head, List<A> tail);
 * //@   int length(List<A> xs) = \match xs { case nil() => 0; case cons(h, t) => 1 + length(t); };
 * //@ };
 * }</pre>
 *
 * <p>ADTs are specification-only values: no Java class is generated for them.
 * Constructor parameters declare selectors ({@code cons.head(x)}, {@code cons.tail(x)}).
 */
public class JmlDatatypeDeclaration extends JmlClassLevelDeclaration<JmlDatatypeDeclaration>
        implements NodeWithModifiers<JmlDatatypeDeclaration>,
                NodeWithAccessModifiers<JmlDatatypeDeclaration>,
                NodeWithSimpleName<JmlDatatypeDeclaration> {

    private NodeList<SimpleName> jmlTags;

    private NodeList<Modifier> modifiers;

    private SimpleName name;

    private NodeList<TypeParameter> typeParameters;

    private NodeList<JmlDatatypeConstructor> constructors;

    private NodeList<JmlDatatypeFunction> functions;

    public JmlDatatypeDeclaration() {
        super(null);
    }

    /**
     * Convenience constructor without JML tags and modifiers.
     */
    public JmlDatatypeDeclaration(
            SimpleName name,
            NodeList<TypeParameter> typeParameters,
            NodeList<JmlDatatypeConstructor> constructors,
            NodeList<JmlDatatypeFunction> functions) {
        this(null, new NodeList<>(), new NodeList<>(), name, typeParameters, constructors, functions);
    }

    @AllFieldsConstructor
    public JmlDatatypeDeclaration(
            NodeList<SimpleName> jmlTags,
            NodeList<Modifier> modifiers,
            SimpleName name,
            NodeList<TypeParameter> typeParameters,
            NodeList<JmlDatatypeConstructor> constructors,
            NodeList<JmlDatatypeFunction> functions) {
        this(null, jmlTags, modifiers, name, typeParameters, constructors, functions);
    }

    /**
     * This constructor is used by the parser and is considered private.
     */
    @Generated("com.github.javaparser.generator.core.node.MainConstructorGenerator")
    public JmlDatatypeDeclaration(
            @Nullable TokenRange tokenRange,
            NodeList<SimpleName> jmlTags,
            NodeList<Modifier> modifiers,
            SimpleName name,
            NodeList<TypeParameter> typeParameters,
            NodeList<JmlDatatypeConstructor> constructors,
            NodeList<JmlDatatypeFunction> functions) {
        super(tokenRange);
        setJmlTags(jmlTags);
        setModifiers(modifiers);
        setName(name);
        setTypeParameters(typeParameters);
        setConstructors(constructors);
        setFunctions(functions);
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
    @Generated("com.github.javaparser.generator.core.node.PropertyGenerator")
    public NodeList<SimpleName> getJmlTags() {
        return jmlTags;
    }

    @Generated("com.github.javaparser.generator.core.node.PropertyGenerator")
    public JmlDatatypeDeclaration setJmlTags(final @NonNull() NodeList<SimpleName> jmlTags) {
        assertNotNull(jmlTags);
        if (jmlTags == this.jmlTags) {
            return this;
        }
        notifyPropertyChange(ObservableProperty.JML_TAGS, this.jmlTags, jmlTags);
        if (this.jmlTags != null) this.jmlTags.setParentNode(null);
        this.jmlTags = jmlTags;
        setAsParentNodeOf(jmlTags);
        return this;
    }

    @Generated("com.github.javaparser.generator.core.node.PropertyGenerator")
    public NodeList<Modifier> getModifiers() {
        return modifiers;
    }

    @Generated("com.github.javaparser.generator.core.node.PropertyGenerator")
    public JmlDatatypeDeclaration setModifiers(final @NonNull() NodeList<Modifier> modifiers) {
        assertNotNull(modifiers);
        if (modifiers == this.modifiers) {
            return this;
        }
        notifyPropertyChange(ObservableProperty.MODIFIERS, this.modifiers, modifiers);
        if (this.modifiers != null) this.modifiers.setParentNode(null);
        this.modifiers = modifiers;
        setAsParentNodeOf(modifiers);
        return this;
    }

    @Generated("com.github.javaparser.generator.core.node.PropertyGenerator")
    public SimpleName getName() {
        return name;
    }

    @Generated("com.github.javaparser.generator.core.node.PropertyGenerator")
    public JmlDatatypeDeclaration setName(final @NonNull() SimpleName name) {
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
    public NodeList<TypeParameter> getTypeParameters() {
        return typeParameters;
    }

    @Generated("com.github.javaparser.generator.core.node.PropertyGenerator")
    public JmlDatatypeDeclaration setTypeParameters(final @NonNull() NodeList<TypeParameter> typeParameters) {
        assertNotNull(typeParameters);
        if (typeParameters == this.typeParameters) {
            return this;
        }
        notifyPropertyChange(ObservableProperty.TYPE_PARAMETERS, this.typeParameters, typeParameters);
        if (this.typeParameters != null) this.typeParameters.setParentNode(null);
        this.typeParameters = typeParameters;
        setAsParentNodeOf(typeParameters);
        return this;
    }

    @Generated("com.github.javaparser.generator.core.node.PropertyGenerator")
    public NodeList<JmlDatatypeConstructor> getConstructors() {
        return constructors;
    }

    @Generated("com.github.javaparser.generator.core.node.PropertyGenerator")
    public JmlDatatypeDeclaration setConstructors(final @NonNull() NodeList<JmlDatatypeConstructor> constructors) {
        assertNotNull(constructors);
        if (constructors == this.constructors) {
            return this;
        }
        notifyPropertyChange(ObservableProperty.CONSTRUCTORS, this.constructors, constructors);
        if (this.constructors != null) this.constructors.setParentNode(null);
        this.constructors = constructors;
        setAsParentNodeOf(constructors);
        return this;
    }

    @Generated("com.github.javaparser.generator.core.node.PropertyGenerator")
    public NodeList<JmlDatatypeFunction> getFunctions() {
        return functions;
    }

    @Generated("com.github.javaparser.generator.core.node.PropertyGenerator")
    public JmlDatatypeDeclaration setFunctions(final @NonNull() NodeList<JmlDatatypeFunction> functions) {
        assertNotNull(functions);
        if (functions == this.functions) {
            return this;
        }
        notifyPropertyChange(ObservableProperty.FUNCTIONS, this.functions, functions);
        if (this.functions != null) this.functions.setParentNode(null);
        this.functions = functions;
        setAsParentNodeOf(functions);
        return this;
    }

    @Override
    @Generated("com.github.javaparser.generator.core.node.ReplaceMethodGenerator")
    public boolean replace(Node node, Node replacementNode) {
        if (node == null) {
            return false;
        }
        for (int i = 0; i < constructors.size(); i++) {
            if (constructors.get(i) == node) {
                constructors.set(i, (JmlDatatypeConstructor) replacementNode);
                return true;
            }
        }
        for (int i = 0; i < functions.size(); i++) {
            if (functions.get(i) == node) {
                functions.set(i, (JmlDatatypeFunction) replacementNode);
                return true;
            }
        }
        for (int i = 0; i < jmlTags.size(); i++) {
            if (jmlTags.get(i) == node) {
                jmlTags.set(i, (SimpleName) replacementNode);
                return true;
            }
        }
        for (int i = 0; i < modifiers.size(); i++) {
            if (modifiers.get(i) == node) {
                modifiers.set(i, (Modifier) replacementNode);
                return true;
            }
        }
        if (node == name) {
            setName((SimpleName) replacementNode);
            return true;
        }
        for (int i = 0; i < typeParameters.size(); i++) {
            if (typeParameters.get(i) == node) {
                typeParameters.set(i, (TypeParameter) replacementNode);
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
        for (int i = 0; i < constructors.size(); i++) {
            if (constructors.get(i) == node) {
                constructors.remove(i);
                return true;
            }
        }
        for (int i = 0; i < functions.size(); i++) {
            if (functions.get(i) == node) {
                functions.remove(i);
                return true;
            }
        }
        for (int i = 0; i < jmlTags.size(); i++) {
            if (jmlTags.get(i) == node) {
                jmlTags.remove(i);
                return true;
            }
        }
        for (int i = 0; i < modifiers.size(); i++) {
            if (modifiers.get(i) == node) {
                modifiers.remove(i);
                return true;
            }
        }
        for (int i = 0; i < typeParameters.size(); i++) {
            if (typeParameters.get(i) == node) {
                typeParameters.remove(i);
                return true;
            }
        }
        return super.remove(node);
    }

    @Override
    @Generated("com.github.javaparser.generator.core.node.CloneGenerator")
    public JmlDatatypeDeclaration clone() {
        return (JmlDatatypeDeclaration) accept(new CloneVisitor(), null);
    }

    @Override
    @Generated("com.github.javaparser.generator.core.node.TypeCastingGenerator")
    public boolean isJmlDatatypeDeclaration() {
        return true;
    }

    @Override
    @Generated("com.github.javaparser.generator.core.node.TypeCastingGenerator")
    public JmlDatatypeDeclaration asJmlDatatypeDeclaration() {
        return this;
    }

    @Override
    @Generated("com.github.javaparser.generator.core.node.TypeCastingGenerator")
    public Optional<JmlDatatypeDeclaration> toJmlDatatypeDeclaration() {
        return Optional.of(this);
    }

    @Override
    @Generated("com.github.javaparser.generator.core.node.TypeCastingGenerator")
    public void ifJmlDatatypeDeclaration(Consumer<JmlDatatypeDeclaration> action) {
        action.accept(this);
    }

    @com.github.javaparser.ast.key.IgnoreLexPrinting()
    @Generated("com.github.javaparser.generator.core.node.PropertyGenerator")
    public @NonNull() NodeList<SimpleName> jmlTags() {
        return Objects.requireNonNull(jmlTags);
    }

    @com.github.javaparser.ast.key.IgnoreLexPrinting()
    @Generated("com.github.javaparser.generator.core.node.PropertyGenerator")
    public @NonNull() SimpleName name() {
        return Objects.requireNonNull(name);
    }

    @com.github.javaparser.ast.key.IgnoreLexPrinting()
    @Generated("com.github.javaparser.generator.core.node.PropertyGenerator")
    public @NonNull() NodeList<TypeParameter> typeParameters() {
        return Objects.requireNonNull(typeParameters);
    }

    @com.github.javaparser.ast.key.IgnoreLexPrinting()
    @Generated("com.github.javaparser.generator.core.node.PropertyGenerator")
    public @NonNull() NodeList<JmlDatatypeConstructor> constructors() {
        return Objects.requireNonNull(constructors);
    }

    @com.github.javaparser.ast.key.IgnoreLexPrinting()
    @Generated("com.github.javaparser.generator.core.node.PropertyGenerator")
    public @NonNull() NodeList<JmlDatatypeFunction> functions() {
        return Objects.requireNonNull(functions);
    }

    @com.github.javaparser.ast.key.IgnoreLexPrinting()
    @Generated("com.github.javaparser.generator.core.node.PropertyGenerator")
    public @NonNull() NodeList<Modifier> modifiers() {
        return Objects.requireNonNull(modifiers);
    }

    @Override
    @Generated("com.github.javaparser.generator.core.node.GetMetaModelGenerator")
    public JmlDatatypeDeclarationMetaModel getMetaModel() {
        return JavaParserMetaModel.jmlDatatypeDeclarationMetaModel;
    }
}
