/* This file is part of jmltoolkit project - https://github.com/jmltoolkit
 * jmltk is licensed under the Lesser GNU General Public License Version 2 and Apache License
 * SPDX-License-Identifier: LGPL-3.0-or-later Apache-2.0
 */
package com.github.javaparser.jml.datatype;

import com.github.javaparser.ast.CompilationUnit;
import com.github.javaparser.ast.body.Parameter;
import com.github.javaparser.ast.jml.body.JmlDatatypeConstructor;
import com.github.javaparser.ast.jml.body.JmlDatatypeDeclaration;
import com.github.javaparser.ast.jml.body.JmlDatatypeFunction;
import com.github.javaparser.ast.type.ClassOrInterfaceType;
import com.github.javaparser.ast.type.Type;

import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * File-wide index of JML {@code \datatype} declarations in a compilation unit.
 *
 * <p>ADTs are specification-only values, so this index is the resolution entry point
 * for JML-level tools; the Java symbol solver is deliberately not involved.
 */
public final class JmlDatatypeIndex {

    private final Map<String, JmlDatatypeDeclaration> datatypes = new LinkedHashMap<>();

    private final Map<String, JmlDatatypeConstructor> constructors = new LinkedHashMap<>();

    private final Map<String, JmlDatatypeFunction> functions = new LinkedHashMap<>();

    private final Map<String, JmlDatatypeDeclaration> constructorOwners = new LinkedHashMap<>();

    private final Map<String, JmlDatatypeDeclaration> functionOwners = new LinkedHashMap<>();

    private JmlDatatypeIndex() {}

    public static JmlDatatypeIndex of(CompilationUnit cu) {
        JmlDatatypeIndex index = new JmlDatatypeIndex();
        for (JmlDatatypeDeclaration datatype : cu.findAll(JmlDatatypeDeclaration.class)) {
            index.datatypes.putIfAbsent(datatype.getNameAsString(), datatype);
            for (JmlDatatypeConstructor constructor : datatype.getConstructors()) {
                index.constructors.putIfAbsent(constructor.getNameAsString(), constructor);
                index.constructorOwners.putIfAbsent(constructor.getNameAsString(), datatype);
            }
            for (JmlDatatypeFunction function : datatype.getFunctions()) {
                index.functions.putIfAbsent(function.getNameAsString(), function);
                index.functionOwners.putIfAbsent(function.getNameAsString(), datatype);
            }
        }
        return index;
    }

    public Collection<JmlDatatypeDeclaration> all() {
        return datatypes.values();
    }

    public Optional<JmlDatatypeDeclaration> datatype(String name) {
        return Optional.ofNullable(datatypes.get(name));
    }

    public Optional<JmlDatatypeConstructor> constructor(String name) {
        return Optional.ofNullable(constructors.get(name));
    }

    public Optional<JmlDatatypeFunction> function(String name) {
        return Optional.ofNullable(functions.get(name));
    }

    public Optional<JmlDatatypeDeclaration> datatypeOfConstructor(String name) {
        return Optional.ofNullable(constructorOwners.get(name));
    }

    public Optional<JmlDatatypeDeclaration> datatypeOfFunction(String name) {
        return Optional.ofNullable(functionOwners.get(name));
    }

    /**
     * The declared type of the selector {@code constructor.field}, if any.
     */
    public Optional<Type> selectorType(String constructor, String field) {
        return constructor(constructor)
                .flatMap(c -> c.getParameters().stream()
                        .filter(p -> p.getNameAsString().equals(field))
                        .findFirst()
                        .map(Parameter::getType));
    }

    public List<JmlDatatypeConstructor> constructorsOf(String datatype) {
        return datatype(datatype)
                .map(JmlDatatypeDeclaration::getConstructors)
                .<List<JmlDatatypeConstructor>>map(list -> List.copyOf(list))
                .orElse(List.of());
    }

    /**
     * Resolves a type whose outer name matches a declared datatype.
     */
    public Optional<JmlDatatypeDeclaration> datatypeOf(Type type) {
        if (type instanceof ClassOrInterfaceType classType) {
            return datatype(classType.getNameAsString());
        }
        return Optional.empty();
    }
}
