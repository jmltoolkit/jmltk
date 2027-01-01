/* This file is part of jmltoolkit project - https://github.com/jmltoolkit
 * jmltk is licensed under the Lesser GNU General Public License Version 2 and Apache License
 * SPDX-License-Identifier: LGPL-3.0-or-later Apache-2.0
 */
package com.github.javaparser.resolution.logic;

import com.github.javaparser.resolution.declarations.ResolvedMethodDeclaration;
import com.github.javaparser.resolution.declarations.ResolvedReferenceTypeDeclaration;
import com.github.javaparser.resolution.model.SymbolReference;
import com.github.javaparser.resolution.types.ResolvedType;

import java.util.List;

public interface MethodResolutionCapability {

    SymbolReference<ResolvedMethodDeclaration> solveMethod(
            String name,
            List<ResolvedType> argumentsTypes,
            boolean staticOnly,
            ResolvedReferenceTypeDeclaration invocationContext);

    /**
     * Same as {@link #solveMethod(String, List, boolean, ResolvedReferenceTypeDeclaration)} without an invocation
     * context, so no access filter is applied.
     */
    default SymbolReference<ResolvedMethodDeclaration> solveMethod(
            String name, List<ResolvedType> argumentsTypes, boolean staticOnly) {
        return solveMethod(name, argumentsTypes, staticOnly, (ResolvedReferenceTypeDeclaration) null);
    }

    /**
     * Same as {@link #solveMethod(String, List, boolean)}, for a call on a receiver that supplies
     * {@code typeArguments} for the type parameters of this type. They distinguish overloads that only differ by
     * those type parameters, such as {@code set(T)} and {@code set(U)} called on a {@code Pair<String, Integer>}.
     * Implementations that do not take them into account resolve the call on the declared signatures.
     */
    default SymbolReference<ResolvedMethodDeclaration> solveMethod(
            String name, List<ResolvedType> argumentsTypes, boolean staticOnly, List<ResolvedType> typeArguments) {
        return solveMethod(name, argumentsTypes, staticOnly);
    }

    /**
     * Same as {@link #solveMethod(String, List, boolean, List)}, with the type the call occurs in for the access
     * filter of the resolution.
     */
    default SymbolReference<ResolvedMethodDeclaration> solveMethod(
            String name,
            List<ResolvedType> argumentsTypes,
            boolean staticOnly,
            List<ResolvedType> typeArguments,
            ResolvedReferenceTypeDeclaration invocationContext) {
        return solveMethod(name, argumentsTypes, staticOnly, invocationContext);
    }
}
