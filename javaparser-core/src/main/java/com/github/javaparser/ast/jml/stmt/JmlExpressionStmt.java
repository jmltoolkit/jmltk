/* This file is part of jmltoolkit project - https://github.com/jmltoolkit
 * jmltk is licensed under the Lesser GNU General Public License Version 2 and Apache License
 * SPDX-License-Identifier: LGPL-3.0-or-later Apache-2.0
 */
package com.github.javaparser.ast.jml.stmt;

import com.github.javaparser.GeneratedJavaParserConstants;
import com.github.javaparser.TokenRange;
import com.github.javaparser.ast.AllFieldsConstructor;
import com.github.javaparser.ast.Generated;
import com.github.javaparser.ast.Node;
import com.github.javaparser.ast.NodeList;
import com.github.javaparser.ast.expr.Expression;
import com.github.javaparser.ast.expr.SimpleName;
import com.github.javaparser.ast.jml.JmlKeyword;
import com.github.javaparser.ast.jml.NodeWithJmlTags;
import com.github.javaparser.ast.jml.proof.JmlProofStmt;
import com.github.javaparser.ast.observer.ObservableProperty;
import com.github.javaparser.ast.visitor.CloneVisitor;
import com.github.javaparser.ast.visitor.GenericVisitor;
import com.github.javaparser.ast.visitor.VoidVisitor;
import com.github.javaparser.metamodel.JavaParserMetaModel;
import com.github.javaparser.metamodel.JmlExpressionStmtMetaModel;
import com.github.javaparser.metamodel.OptionalProperty;
import org.jspecify.annotations.NonNull;
import org.jspecify.annotations.Nullable;

import java.util.Arrays;
import java.util.Objects;
import java.util.Optional;
import java.util.function.Consumer;

import static com.github.javaparser.utils.Utils.assertNotNull;

/**
 * A JML specification statement based on an expression, such as {@code assert}, {@code assume},
 * {@code hence_by} or {@code set}, identified by a {@link JmlStmtKind}.
 *
 * @author Alexander Weigl
 * @version 1 (2/21/21)
 */
public class JmlExpressionStmt extends JmlStatement implements NodeWithJmlTags<JmlExpressionStmt> {

    public enum JmlStmtKind implements JmlKeyword {
        ASSERT(GeneratedJavaParserConstants.JML_ASSERT),
        ASSERT_REDUNDANTLY(GeneratedJavaParserConstants.ASSERT_REDUNDANTLY),
        ASSUME(GeneratedJavaParserConstants.ASSUME),
        ASSUME_REDUNDANTLY(GeneratedJavaParserConstants.ASSUME_REDUNDANTLY),
        HENCE_BY(GeneratedJavaParserConstants.HENCE_BY),
        HENCE_BY_REDUNDANTLY(GeneratedJavaParserConstants.HENCE_BY_REDUNDANTLY),
        SET(GeneratedJavaParserConstants.SET);

        final int tokenType;

        JmlStmtKind(int tokenType) {
            this.tokenType = tokenType;
        }

        @Override
        public String jmlSymbol() {
            return name().toLowerCase(java.util.Locale.ROOT);
        }
    }

    private JmlStmtKind kind;

    private Expression expression;

    private NodeList<SimpleName> jmlTags;

    @OptionalProperty
    private NodeList<JmlProofStmt> script;

    /**
     * Optional label in KeY's label-after-keyword form, e.g. {@code assert LAB: e;}.
     * The JML-standard prefix form {@code LAB: assert e;} is represented by {@link JmlLabelStmt}.
     */
    @OptionalProperty
    private SimpleName label;

    @AllFieldsConstructor
    public JmlExpressionStmt(
            NodeList<SimpleName> jmlTags,
            final JmlStmtKind kind,
            final Expression expression,
            NodeList<JmlProofStmt> script) {
        this(null, jmlTags, kind, expression, script);
    }

    public JmlExpressionStmt(NodeList<SimpleName> jmlTags, final JmlStmtKind kind, final Expression expression) {
        this(jmlTags, kind, expression, null);
    }

    public JmlExpressionStmt(TokenRange range, NodeList<SimpleName> jmlTags, final Expression expression) {
        this(range, jmlTags, expression, null);
    }

    public JmlExpressionStmt(
            TokenRange range,
            NodeList<SimpleName> jmlTags,
            final Expression expression,
            NodeList<JmlProofStmt> script) {
        this(range, jmlTags, JmlStmtKind.ASSERT, expression, script);
        int tt = range.getBegin().getKind();
        Optional<JmlStmtKind> k = Arrays.stream(JmlStmtKind.values())
                .filter(i -> i.tokenType == tt)
                .findFirst();
        k.ifPresent(this::setKind);
        if (!k.isPresent()) {
            throw new IllegalArgumentException("wrong token type");
        }
    }

    /**
     * Parser constructor for formatted JML statements that carry a label, e.g.
     * {@code assert LAB: expr;} or {@code set LAB: expr = value;}.
     */
    public JmlExpressionStmt(
            TokenRange range,
            NodeList<SimpleName> jmlTags,
            final Expression expression,
            NodeList<JmlProofStmt> script,
            SimpleName label) {
        this(range, jmlTags, expression, script);
        setLabel(label);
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
    @Generated("com.github.javaparser.generator.core.node.ReplaceMethodGenerator")
    public boolean replace(Node node, Node replacementNode) {
        if (node == null) {
            return false;
        }
        if (node == expression) {
            setExpression((Expression) replacementNode);
            return true;
        }
        for (int i = 0; i < jmlTags.size(); i++) {
            if (jmlTags.get(i) == node) {
                jmlTags.set(i, (SimpleName) replacementNode);
                return true;
            }
        }
        if (label != null) {
            if (node == label) {
                setLabel((SimpleName) replacementNode);
                return true;
            }
        }
        if (script != null) {
            for (int i = 0; i < script.size(); i++) {
                if (script.get(i) == node) {
                    script.set(i, (JmlProofStmt) replacementNode);
                    return true;
                }
            }
        }
        return super.replace(node, replacementNode);
    }

    @Override
    @Generated("com.github.javaparser.generator.core.node.CloneGenerator")
    public JmlExpressionStmt clone() {
        return (JmlExpressionStmt) accept(new CloneVisitor(), null);
    }

    @Override
    @Generated("com.github.javaparser.generator.core.node.GetMetaModelGenerator")
    public JmlExpressionStmtMetaModel getMetaModel() {
        return JavaParserMetaModel.jmlExpressionStmtMetaModel;
    }

    /**
     * This constructor is used by the parser and is considered private.
     */
    @Generated("com.github.javaparser.generator.core.node.MainConstructorGenerator")
    public JmlExpressionStmt(TokenRange tokenRange) {
        super(tokenRange);
        customInitialization();
    }

    @Generated("com.github.javaparser.generator.core.node.PropertyGenerator")
    public Expression getExpression() {
        return expression;
    }

    @Generated("com.github.javaparser.generator.core.node.PropertyGenerator")
    public JmlExpressionStmt setExpression(final @NonNull() Expression expression) {
        assertNotNull(expression);
        if (expression == this.expression) {
            return this;
        }
        notifyPropertyChange(ObservableProperty.EXPRESSION, this.expression, expression);
        if (this.expression != null) this.expression.setParentNode(null);
        this.expression = expression;
        setAsParentNodeOf(expression);
        return this;
    }

    /**
     * This constructor is used by the parser and is considered private.
     */
    @Generated("com.github.javaparser.generator.core.node.MainConstructorGenerator")
    public JmlExpressionStmt(
            @Nullable TokenRange tokenRange,
            NodeList<SimpleName> jmlTags,
            JmlStmtKind kind,
            Expression expression,
            @Nullable NodeList<JmlProofStmt> script) {
        super(tokenRange);
        setJmlTags(jmlTags);
        setKind(kind);
        setExpression(expression);
        setScript(script);
        customInitialization();
    }

    @Generated("com.github.javaparser.generator.core.node.PropertyGenerator")
    public JmlStmtKind getKind() {
        return kind;
    }

    @Generated("com.github.javaparser.generator.core.node.PropertyGenerator")
    public JmlExpressionStmt setKind(final @NonNull() JmlStmtKind kind) {
        assertNotNull(kind);
        if (kind == this.kind) {
            return this;
        }
        notifyPropertyChange(ObservableProperty.KIND, this.kind, kind);
        this.kind = kind;
        return this;
    }

    @Generated("com.github.javaparser.generator.core.node.PropertyGenerator")
    public NodeList<SimpleName> getJmlTags() {
        return jmlTags;
    }

    @Generated("com.github.javaparser.generator.core.node.PropertyGenerator")
    public JmlExpressionStmt setJmlTags(final @NonNull() NodeList<SimpleName> jmlTags) {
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

    @Override
    @Generated("com.github.javaparser.generator.core.node.RemoveMethodGenerator")
    public boolean remove(Node node) {
        if (node == null) {
            return false;
        }
        for (int i = 0; i < jmlTags.size(); i++) {
            if (jmlTags.get(i) == node) {
                jmlTags.remove(i);
                return true;
            }
        }
        if (label != null) {
            if (node == label) {
                removeLabel();
                return true;
            }
        }
        if (script != null) {
            for (int i = 0; i < script.size(); i++) {
                if (script.get(i) == node) {
                    script.remove(i);
                    return true;
                }
            }
        }
        return super.remove(node);
    }

    @com.github.javaparser.ast.key.IgnoreLexPrinting()
    @Generated("com.github.javaparser.generator.core.node.PropertyGenerator")
    public @NonNull() Expression expression() {
        return Objects.requireNonNull(expression);
    }

    @com.github.javaparser.ast.key.IgnoreLexPrinting()
    @Generated("com.github.javaparser.generator.core.node.PropertyGenerator")
    public @NonNull() NodeList<SimpleName> jmlTags() {
        return Objects.requireNonNull(jmlTags);
    }

    @com.github.javaparser.ast.key.IgnoreLexPrinting()
    @Generated("com.github.javaparser.generator.core.node.PropertyGenerator")
    public @NonNull() JmlStmtKind kind() {
        return Objects.requireNonNull(kind);
    }

    @Generated("com.github.javaparser.generator.core.node.PropertyGenerator")
    public Optional<NodeList<JmlProofStmt>> getScript() {
        return Optional.ofNullable(script);
    }

    @com.github.javaparser.ast.key.IgnoreLexPrinting()
    @Generated("com.github.javaparser.generator.core.node.PropertyGenerator")
    public @Nullable() NodeList<JmlProofStmt> script() {
        return script;
    }

    @Override
    @Generated("com.github.javaparser.generator.core.node.TypeCastingGenerator")
    public boolean isJmlExpressionStmt() {
        return true;
    }

    @Override
    @Generated("com.github.javaparser.generator.core.node.TypeCastingGenerator")
    public JmlExpressionStmt asJmlExpressionStmt() {
        return this;
    }

    @Override
    @Generated("com.github.javaparser.generator.core.node.TypeCastingGenerator")
    public Optional<JmlExpressionStmt> toJmlExpressionStmt() {
        return Optional.of(this);
    }

    @Override
    @Generated("com.github.javaparser.generator.core.node.TypeCastingGenerator")
    public void ifJmlExpressionStmt(Consumer<JmlExpressionStmt> action) {
        action.accept(this);
    }

    @Generated("com.github.javaparser.generator.core.node.PropertyGenerator")
    public JmlExpressionStmt setScript(final @Nullable() NodeList<JmlProofStmt> script) {
        if (script == this.script) {
            return this;
        }
        notifyPropertyChange(ObservableProperty.SCRIPT, this.script, script);
        if (this.script != null) this.script.setParentNode(null);
        this.script = script;
        setAsParentNodeOf(script);
        return this;
    }

    @Generated("com.github.javaparser.generator.core.node.PropertyGenerator")
    public Optional<SimpleName> getLabel() {
        return Optional.ofNullable(label);
    }

    @com.github.javaparser.ast.key.IgnoreLexPrinting()
    @Generated("com.github.javaparser.generator.core.node.PropertyGenerator")
    public @Nullable() SimpleName label() {
        return label;
    }

    @Generated("com.github.javaparser.generator.core.node.PropertyGenerator")
    public JmlExpressionStmt setLabel(final @Nullable() SimpleName label) {
        if (label == this.label) {
            return this;
        }
        notifyPropertyChange(ObservableProperty.LABEL, this.label, label);
        if (this.label != null) this.label.setParentNode(null);
        this.label = label;
        setAsParentNodeOf(label);
        return this;
    }

    @Generated("com.github.javaparser.generator.core.node.RemoveMethodGenerator")
    public JmlExpressionStmt removeLabel() {
        return setLabel((SimpleName) null);
    }
}
