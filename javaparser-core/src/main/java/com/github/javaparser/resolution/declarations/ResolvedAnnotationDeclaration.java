/* This file is part of jmltoolkit project - https://github.com/jmltoolkit
 * jmltk is licensed under the Lesser GNU General Public License Version 2 and Apache License
 * SPDX-License-Identifier: LGPL-3.0-or-later Apache-2.0
 */
package com.github.javaparser.resolution.declarations;

import com.github.javaparser.resolution.types.ResolvedType;

import java.lang.annotation.Annotation;
import java.util.List;

/**
 * @author Federico Tomassetti
 */
public interface ResolvedAnnotationDeclaration extends ResolvedReferenceTypeDeclaration, HasAccessSpecifier {

    @Override
    default boolean isAnnotation() {
        return true;
    }

    @Override
    default ResolvedAnnotationDeclaration asAnnotation() {
        return this;
    }

    List<ResolvedAnnotationMemberDeclaration> getAnnotationMembers();

    boolean isInheritable();

    @Override
    default boolean isAssignableBy(ResolvedType type) {
        if (type.isNull()) {
            return true;
        }
        if (type.isReferenceType()) {
            return type.asReferenceType()
                    .getTypeDeclaration()
                    .map(this::isAssignableBy)
                    .orElse(false);
        }
        return false;
    }

    @Override
    default boolean isAssignableBy(ResolvedReferenceTypeDeclaration other) {
        // Delegating to other.canBeAssignedTo(this) would recurse infinitely
        if (other.getQualifiedName().equals(getQualifiedName())) {
            return true;
        }
        return other.getAllAncestors().stream()
                .anyMatch(ancestor -> ancestor.getQualifiedName().equals(getQualifiedName()));
    }

    /**
     * The supertypes of an annotation interface are {@link Annotation} and {@link Object} (JLS 4.10.2, 9.6).
     */
    @Override
    default boolean canBeAssignedTo(ResolvedReferenceTypeDeclaration other) {
        return other.isJavaLangObject()
                || other.getQualifiedName().equals(getQualifiedName())
                || other.getQualifiedName().equals(Annotation.class.getCanonicalName());
    }
}
