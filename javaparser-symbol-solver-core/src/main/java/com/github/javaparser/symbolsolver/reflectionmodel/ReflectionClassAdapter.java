/* This file is part of jmltoolkit project - https://github.com/jmltoolkit
 * jmltk is licensed under the Lesser GNU General Public License Version 2 and Apache License
 * SPDX-License-Identifier: LGPL-3.0-or-later Apache-2.0
 */
package com.github.javaparser.symbolsolver.reflectionmodel;

import com.github.javaparser.resolution.TypeSolver;
import com.github.javaparser.resolution.declarations.*;
import com.github.javaparser.resolution.logic.FunctionalInterfaceLogic;
import com.github.javaparser.resolution.model.LambdaArgumentTypePlaceholder;
import com.github.javaparser.resolution.model.typesystem.NullType;
import com.github.javaparser.resolution.model.typesystem.ReferenceTypeImpl;
import com.github.javaparser.resolution.types.ResolvedReferenceType;
import com.github.javaparser.resolution.types.ResolvedType;

import java.lang.annotation.Annotation;
import java.lang.reflect.ParameterizedType;
import java.lang.reflect.TypeVariable;
import java.util.*;
import java.util.function.Supplier;
import java.util.stream.Collectors;

/**
 * @author Federico Tomassetti
 */
class ReflectionClassAdapter {

    private Class<?> clazz;
    private TypeSolver typeSolver;
    private ResolvedReferenceTypeDeclaration typeDeclaration;

    public ReflectionClassAdapter(
            Class<?> clazz, TypeSolver typeSolver, ResolvedReferenceTypeDeclaration typeDeclaration) {
        this.clazz = clazz;
        this.typeSolver = typeSolver;
        this.typeDeclaration = typeDeclaration;
    }

    public Optional<ReferenceTypeImpl> getSuperClass() {
        java.lang.reflect.Type superType = orElseRaw(clazz::getGenericSuperclass, clazz::getSuperclass);
        if (superType == null) {
            // There isn't a super class (e.g. when this refers to java.lang.Object)
            return Optional.empty();
        }
        if (superType instanceof ParameterizedType) {
            ParameterizedType parameterizedType = (ParameterizedType) superType;
            List<ResolvedType> typeParameters = Arrays.stream(parameterizedType.getActualTypeArguments())
                    .map((t) -> ReflectionFactory.typeUsageFor(t, typeSolver))
                    .collect(Collectors.toList());
            return Optional.of(new ReferenceTypeImpl(
                    new ReflectionClassDeclaration(clazz.getSuperclass(), typeSolver), typeParameters));
        }
        return Optional.of(new ReferenceTypeImpl(new ReflectionClassDeclaration(clazz.getSuperclass(), typeSolver)));
    }

    public List<ResolvedReferenceType> getInterfaces() {
        List<ResolvedReferenceType> interfaces = new ArrayList<>();
        for (java.lang.reflect.Type superInterface : orElseRaw(clazz::getGenericInterfaces, clazz::getInterfaces)) {
            if (superInterface instanceof ParameterizedType) {
                ParameterizedType parameterizedType = (ParameterizedType) superInterface;
                List<ResolvedType> typeParameters = Arrays.stream(parameterizedType.getActualTypeArguments())
                        .map((t) -> ReflectionFactory.typeUsageFor(t, typeSolver))
                        .collect(Collectors.toList());
                interfaces.add(new ReferenceTypeImpl(
                        new ReflectionInterfaceDeclaration(
                                (Class<?>) ((ParameterizedType) superInterface).getRawType(), typeSolver),
                        typeParameters));
            } else {
                interfaces.add(new ReferenceTypeImpl(
                        new ReflectionInterfaceDeclaration((Class<?>) superInterface, typeSolver)));
            }
        }
        return interfaces;
    }

    /**
     * Returns the supertypes with their type arguments. If the class of a type argument is missing, the supertypes are
     * raw types.
     */
    private static <T> T orElseRaw(Supplier<T> supertypes, Supplier<? extends T> rawSupertypes) {
        try {
            return supertypes.get();
        } catch (TypeNotPresentException e) {
            return rawSupertypes.get();
        }
    }

    public List<ResolvedReferenceType> getAncestors() {
        List<ResolvedReferenceType> ancestors = new LinkedList<>();
        if ((typeDeclaration.isClass() || typeDeclaration.isEnum() || typeDeclaration.isRecord())
                && !Object.class.getCanonicalName().equals(clazz.getCanonicalName())) {
            if (getSuperClass().isPresent()) {
                ReferenceTypeImpl superClass = getSuperClass().get();
                ancestors.add(superClass);
            } else {
                // Inject the implicitly added extends java.lang.Object
                ReferenceTypeImpl object =
                        new ReferenceTypeImpl(new ReflectionClassDeclaration(Object.class, typeSolver));
                ancestors.add(object);
            }
        }
        ancestors.addAll(getInterfaces());
        return ancestors;
    }

    /**
     * Returns the declared fields. Reflection does not return them if the class of the type of a field is missing. The
     * class file contains them.
     */
    public List<ResolvedFieldDeclaration> getDeclaredFields() {
        try {
            return Arrays.stream(clazz.getDeclaredFields())
                    .map(field -> new ReflectionFieldDeclaration(field, typeSolver))
                    .collect(Collectors.toList());
        } catch (NoClassDefFoundError e) {
            return ReflectionFactory.declarationInClassFile(clazz, typeSolver).getDeclaredFields();
        }
    }

    public Set<ResolvedMethodDeclaration> getDeclaredMethods() {
        return Arrays.stream(clazz.getDeclaredMethods())
                .filter(m -> !m.isSynthetic() && !m.isBridge())
                .map(m -> new ReflectionMethodDeclaration(m, typeSolver))
                .collect(Collectors.toSet());
    }

    public List<ResolvedTypeParameterDeclaration> getTypeParameters() {
        List<ResolvedTypeParameterDeclaration> params = new ArrayList<>();
        for (TypeVariable<?> tv : this.clazz.getTypeParameters()) {
            params.add(new ReflectionTypeParameter(tv, true, typeSolver));
        }
        return params;
    }

    public boolean isAssignableBy(ResolvedType type) {
        if (type instanceof NullType) {
            return true;
        }
        if (type instanceof LambdaArgumentTypePlaceholder) {
            return isFunctionalInterface();
        }
        if (type.isArray()) {
            return false;
        }
        if (type.isPrimitive()) {
            return false;
        }
        if (type.describe().equals(typeDeclaration.getQualifiedName())) {
            return true;
        }
        if (type instanceof ReferenceTypeImpl) {
            ReferenceTypeImpl otherTypeDeclaration = (ReferenceTypeImpl) type;
            if (otherTypeDeclaration.getTypeDeclaration().isPresent()) {
                return otherTypeDeclaration.getTypeDeclaration().get().canBeAssignedTo(typeDeclaration);
            }
        }

        return false;
    }

    public boolean hasDirectlyAnnotation(String canonicalName) {
        for (Annotation a : clazz.getDeclaredAnnotations()) {
            if (a.annotationType().getCanonicalName().equals(canonicalName)) {
                return true;
            }
        }
        return false;
    }

    private final boolean isFunctionalInterface() {
        return FunctionalInterfaceLogic.getFunctionalMethod(typeDeclaration).isPresent();
    }

    public List<ResolvedConstructorDeclaration> getConstructors() {
        return Arrays.stream(clazz.getDeclaredConstructors())
                .filter(m -> !m.isSynthetic())
                .map(m -> new ReflectionConstructorDeclaration(m, typeSolver))
                .collect(Collectors.toList());
    }

    public Optional<ResolvedReferenceTypeDeclaration> containerType() {
        Class<?> declaringClass = clazz.getDeclaringClass();
        return declaringClass == null
                ? Optional.empty()
                : Optional.of(ReflectionFactory.typeDeclarationFor(declaringClass, typeSolver));
    }

    /**
     * Returns the declared member types. Reflection does not return them if a supertype of one of them is missing. The
     * class file contains them.
     */
    public Set<ResolvedReferenceTypeDeclaration> internalTypes() {
        try {
            return Arrays.stream(clazz.getDeclaredClasses())
                    .map(type -> ReflectionFactory.typeDeclarationFor(type, typeSolver))
                    .collect(Collectors.toSet());
        } catch (NoClassDefFoundError e) {
            return ReflectionFactory.declarationInClassFile(clazz, typeSolver).internalTypes();
        }
    }
}
