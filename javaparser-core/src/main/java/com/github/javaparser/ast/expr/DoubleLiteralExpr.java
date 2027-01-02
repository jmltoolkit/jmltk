/* This file is part of jmltoolkit project - https://github.com/jmltoolkit
 * jmltk is licensed under the Lesser GNU General Public License Version 2 and Apache License
 * SPDX-License-Identifier: LGPL-3.0-or-later Apache-2.0
 */
package com.github.javaparser.ast.expr;

import com.github.javaparser.TokenRange;
import com.github.javaparser.ast.AllFieldsConstructor;
import com.github.javaparser.ast.Generated;
import com.github.javaparser.ast.visitor.CloneVisitor;
import com.github.javaparser.ast.visitor.GenericVisitor;
import com.github.javaparser.ast.visitor.VoidVisitor;
import com.github.javaparser.metamodel.DoubleLiteralExprMetaModel;
import com.github.javaparser.metamodel.JavaParserMetaModel;
import org.jspecify.annotations.Nullable;

import java.util.Optional;
import java.util.function.Consumer;

/**
 * A float or a double constant. This value is stored exactly as found in the source.
 * <br>{@code 100.1f}
 * <br>{@code 23958D}
 * <br>{@code 0x4.5p1f}
 *
 * @author Julio Vilmar Gesser
 */
public class DoubleLiteralExpr extends LiteralStringValueExpr {

    public DoubleLiteralExpr() {
        this(null, "0");
    }

    @AllFieldsConstructor
    public DoubleLiteralExpr(final String value) {
        this(null, value);
    }

    /**
     * This constructor is used by the parser and is considered private.
     */
    @Generated("com.github.javaparser.generator.core.node.MainConstructorGenerator")
    public DoubleLiteralExpr(@Nullable TokenRange tokenRange, String value) {
        super(tokenRange, value);
        customInitialization();
    }

    /**
     * Constructs a DoubleLiteralExpr with the given value.
     *
     * @param value a finite double value
     * @throws IllegalArgumentException if {@code value} is {@code NaN} or infinite
     */
    public DoubleLiteralExpr(final double value) {
        this(null, validateDouble(value));
    }

    private static String validateDouble(double value) {
        if (!Double.isFinite(value)) {
            throw new IllegalArgumentException("DoubleLiteralExpr cannot represent non-finite values: " + value);
        }
        return String.valueOf(value);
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

    /**
     * @return the literal value as a double
     */
    public double asDouble() {
        // Underscores are allowed in number literals for readability reasons but cause a NumberFormatException if
        // passed along to Double#parseDouble. Hence, we apply a simple filter to remove all underscores.
        // See https://github.com/javaparser/javaparser/issues/1980 for more information.
        String noUnderscoreValue = value.replaceAll("_", "");
        return Double.parseDouble(noUnderscoreValue);
    }

    /**
     * Sets the literal value to the given finite double, keeping any existing
     * {@code f}, {@code F}, {@code d}, or {@code D} suffix. The caller must ensure
     * that {@code value} fits the existing suffix type; for example, calling
     * {@code setDouble(1e40)} on {@code 1.0f} produces {@code 1.0E40f} and
     * {@code setDouble(1e-50)} produces {@code 1.0E-50f}, both of which javac
     * rejects because a non-zero floating-point literal must not round to infinity
     * or to zero (JLS §3.10.2).
     *
     * @param value a finite double value
     * @return this expression
     * @throws IllegalArgumentException if {@code value} is {@code NaN} or infinite
     */
    public DoubleLiteralExpr setDouble(double value) {
        String str = validateDouble(value);
        String suffix = "";
        if (this.value != null) {
            if (this.value.endsWith("f")) {
                suffix = "f";
            } else if (this.value.endsWith("F")) {
                suffix = "F";
            } else if (this.value.endsWith("d")) {
                suffix = "d";
            } else if (this.value.endsWith("D")) {
                suffix = "D";
            }
        }
        setValue(str + suffix);
        return this;
    }

    @Override
    @Generated("com.github.javaparser.generator.core.node.CloneGenerator")
    public DoubleLiteralExpr clone() {
        return (DoubleLiteralExpr) accept(new CloneVisitor(), null);
    }

    @Override
    @Generated("com.github.javaparser.generator.core.node.GetMetaModelGenerator")
    public DoubleLiteralExprMetaModel getMetaModel() {
        return JavaParserMetaModel.doubleLiteralExprMetaModel;
    }

    @Override
    @Generated("com.github.javaparser.generator.core.node.TypeCastingGenerator")
    public boolean isDoubleLiteralExpr() {
        return true;
    }

    @Override
    @Generated("com.github.javaparser.generator.core.node.TypeCastingGenerator")
    public DoubleLiteralExpr asDoubleLiteralExpr() {
        return this;
    }

    @Override
    @Generated("com.github.javaparser.generator.core.node.TypeCastingGenerator")
    public void ifDoubleLiteralExpr(Consumer<DoubleLiteralExpr> action) {
        action.accept(this);
    }

    @Override
    @Generated("com.github.javaparser.generator.core.node.TypeCastingGenerator")
    public Optional<DoubleLiteralExpr> toDoubleLiteralExpr() {
        return Optional.of(this);
    }
}
