/* This file is part of jmltoolkit project - https://github.com/jmltoolkit
 * jmltk is licensed under the Lesser GNU General Public License Version 2 and Apache License
 * SPDX-License-Identifier: LGPL-3.0-or-later Apache-2.0
 */
package com.github.javaparser.ast.visitor;

import org.jspecify.annotations.Nullable;

public interface Visitable {

    /**
     * Accept method for visitor support.
     *
     * @param <R> the type of the return value of the visitor
     * @param <A> the type the user argument passed to the visitor
     * @param v   the visitor implementation
     * @param arg the argument passed to the visitor (of type A)
     * @return the result of the visit (of type R)
     */
    <R extends @Nullable Object, A extends @Nullable Object> R accept(GenericVisitor<R, A> v, A arg);

    /**
     * Accept method for visitor support.
     *
     * @param <A> the type the argument passed for the visitor
     * @param v   the visitor implementation
     * @param arg any value relevant for the visitor (of type A)
     */
    <A extends @Nullable Object> void accept(VoidVisitor<A> v, A arg);
}
