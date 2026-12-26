/* This file is part of jmltoolkit project - https://github.com/jmltoolkit
 * jmltk is licensed under the Lesser GNU General Public License Version 2 and Apache License
 * SPDX-License-Identifier: LGPL-3.0-or-later Apache-2.0
 */
package com.github.javaparser.symbolsolver.javaparsermodel.contexts;

import com.github.javaparser.ast.CompilationUnit;
import com.github.javaparser.ast.ImportDeclaration;
import com.github.javaparser.ast.Node;
import com.github.javaparser.ast.body.TypeDeclaration;
import com.github.javaparser.ast.expr.Name;
import com.github.javaparser.ast.type.ClassOrInterfaceType;
import com.github.javaparser.resolution.TypeSolver;
import com.github.javaparser.resolution.declarations.*;
import com.github.javaparser.resolution.logic.MethodResolutionLogic;
import com.github.javaparser.resolution.model.SymbolReference;
import com.github.javaparser.resolution.types.ResolvedType;
import com.github.javaparser.symbolsolver.javaparsermodel.JavaParserFacade;
import com.github.javaparser.symbolsolver.resolution.SymbolSolver;

import java.util.ArrayList;
import java.util.LinkedList;
import java.util.List;
import java.util.Optional;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/**
 * @author Federico Tomassetti
 */
public class CompilationUnitContext extends AbstractJavaParserContext<CompilationUnit> {

    private static final String DEFAULT_PACKAGE = "java.lang";

    // Contains the names of static import declarations with asterisks that have
    // already been resolved. The aim is to keep a history of name searches for the
    // same resolution attempt in order to avoid a recursive issue leading to a
    // stackoverflow exception. See issues 4450 & 2720
    private static ThreadLocal<List<String>> resolvedStaticImport =
            ThreadLocal.withInitial(() -> new ArrayList<String>());

    ///
    /// Static methods
    ///

    ///
    /// Constructors
    ///

    public CompilationUnitContext(CompilationUnit wrappedNode, TypeSolver typeSolver) {
        super(wrappedNode, typeSolver);
    }

    ///
    /// Public methods
    ///

    @Override
    public SymbolReference<? extends ResolvedValueDeclaration> solveSymbol(String name) {

        // solve absolute references
        String itName = name;
        while (itName.contains(".")) {
            String typeName = getType(itName);
            String memberName = getMember(itName);
            SymbolReference<ResolvedTypeDeclaration> type = this.solveType(typeName);
            if (type.isSolved()) {
                return new SymbolSolver(typeSolver).solveSymbolInType(type.getCorrespondingDeclaration(), memberName);
            }
            itName = typeName;
        }

        // Look among statically imported values
        for (ImportDeclaration importDecl : wrappedNode.getImports()) {
            if (importDecl.isStatic()) {
                if (importDecl.isAsterisk()) {
                    String qName = importDecl.getNameAsString();
                    // Try to resolve the name in from declarations imported with asterisks only if
                    // they have not already been analysed, otherwise this can lead to an infinite
                    // loop via circular dependencies.
                    if (!isAlreadyResolved(qName)) {
                        resolvedStaticImport.get().add(qName);
                        ResolvedTypeDeclaration importedType = typeSolver.solveType(qName);

                        SymbolReference<? extends ResolvedValueDeclaration> ref =
                                new SymbolSolver(typeSolver).solveSymbolInType(importedType, name);
                        if (ref.isSolved()) {
                            resolvedStaticImport.remove(); // clear the search history
                            return ref;
                        }
                    }
                } else {
                    String whole = importDecl.getNameAsString();

                    // split in field/method name and type name
                    String memberName = getMember(whole);
                    String typeName = getType(whole);

                    if (memberName.equals(name)) {
                        ResolvedTypeDeclaration importedType = typeSolver.solveType(typeName);
                        return new SymbolSolver(typeSolver).solveSymbolInType(importedType, memberName);
                    }
                }
            }
        }

        // Clear of the search history because we don't want this context to be reused
        // in another search.
        resolvedStaticImport.remove();
        return SymbolReference.unsolved();
    }

    private boolean isAlreadyResolved(String qName) {
        return resolvedStaticImport.get().contains(qName);
    }

    /**
     * The first identifier of a type name that denotes no type in scope denotes a package (JLS 6.5.4.1).
     */
    @Override
    protected SymbolReference<ResolvedTypeDeclaration> solveTypeInParentContext(
            String name, List<ResolvedType> typeArguments, Node node) {
        Optional<ResolvedReferenceTypeDeclaration> type = solveQualifiedTypeName(name, node);
        return type.isPresent() ? SymbolReference.solved(type.get()) : SymbolReference.unsolved();
    }

    /**
     * Returns the type with the given simple name: a type of this compilation unit, a type that a single import
     * declaration names, a type of the package, or a type that is imported on demand (JLS 6.4.1).
     */
    @Override
    protected Optional<? extends ResolvedTypeDeclaration> typeExposedToChild(String name, Node child) {
        for (TypeDeclaration<?> type : wrappedNode.getTypes()) {
            if (type.getNameAsString().equals(name)) {
                return Optional.of(JavaParserFacade.get(typeSolver).getTypeDeclaration(type));
            }
        }
        Optional<ResolvedReferenceTypeDeclaration> imported = importedType(name, false);
        if (imported.isPresent()) {
            return imported;
        }
        String packageName = packageNameOf(wrappedNode);
        Optional<ResolvedReferenceTypeDeclaration> inPackage =
                typeNamed(packageName.isEmpty() ? name : packageName + "." + name);
        if (inPackage.isPresent()) {
            return inPackage;
        }
        Optional<ResolvedReferenceTypeDeclaration> importedOnDemand = importedType(name, true);
        if (importedOnDemand.isPresent()) {
            return importedOnDemand;
        }
        for (ImportDeclaration importDecl : wrappedNode.getImports()) {
            if (importDecl.isModule()) {
                SymbolReference<ResolvedReferenceTypeDeclaration> ref =
                        typeSolver.tryToSolveTypeInModule(importDecl.getNameAsString(), name);
                if (ref != null && ref.isSolved()) {
                    return ref.getDeclaration();
                }
            }
        }
        // a compact compilation unit implicitly imports the module java.base (JLS 7.3)
        if (wrappedNode.getTypes().stream()
                .anyMatch(type -> type.isClassOrInterfaceDeclaration()
                        && type.asClassOrInterfaceDeclaration().isCompact())) {
            SymbolReference<ResolvedReferenceTypeDeclaration> ref =
                    typeSolver.tryToSolveTypeInModule(ClassOrInterfaceDeclarationContext.JAVA_BASE_MODULE_NAME, name);
            if (ref != null && ref.isSolved()) {
                return ref.getDeclaration();
            }
        }
        // java.lang is imported on demand, too (JLS 7.3), but the class library can be newer than the program
        return typeNamed(DEFAULT_PACKAGE + "." + name);
    }

    /**
     * Returns the type with the given simple name that is imported on demand, or the type that a single import
     * declaration imports.
     *
     * @throws UnsolvedSymbolException if several types with this name are imported in this way
     */
    private Optional<ResolvedReferenceTypeDeclaration> importedType(String name, boolean onDemand) {
        return uniqueType(
                name,
                wrappedNode.getImports().stream()
                        .filter(importDecl -> importDecl.isAsterisk() == onDemand && !importDecl.isModule())
                        .flatMap(importDecl -> importedTypes(name, importDecl))
                        .collect(Collectors.toList()));
    }

    /**
     * Returns the types with the given simple name that an import declaration imports. An import declaration on demand
     * imports the accessible types (JLS 7.5.2). A static import declaration imports the accessible static member types,
     * declared or inherited (JLS 7.5.3, 7.5.4).
     */
    private Stream<ResolvedReferenceTypeDeclaration> importedTypes(String name, ImportDeclaration importDecl) {
        Name importedName = importDecl.getName();
        if (importDecl.isAsterisk()) {
            return importDecl.isStatic()
                    ? importedMemberTypes(name, importedName)
                    : typeNamed(importedName.asString() + "." + name).filter(this::isAccessible).stream();
        }
        if (!importedName.getIdentifier().equals(name)
                || !importedName.getQualifier().isPresent()) {
            return Stream.empty();
        }
        return importDecl.isStatic()
                ? importedMemberTypes(name, importedName.getQualifier().get())
                : typeNamed(importedName.asString()).stream();
    }

    private Stream<ResolvedReferenceTypeDeclaration> importedMemberTypes(String name, Name typeName) {
        return typeNamed(typeName.asString()).stream()
                .flatMap(type -> type.getMemberTypes(name).stream())
                .filter(member -> member.isStatic() && isAccessible(member));
    }

    private boolean isAccessible(ResolvedReferenceTypeDeclaration type) {
        return isAccessible(((HasAccessSpecifier) type).accessSpecifier(), type, wrappedNode);
    }

    private Optional<ResolvedReferenceTypeDeclaration> typeNamed(String qualifiedName) {
        SymbolReference<ResolvedReferenceTypeDeclaration> ref = typeSolver.tryToSolveType(qualifiedName);
        return ref != null && ref.isSolved() ? Optional.of(ref.getCorrespondingDeclaration()) : Optional.empty();
    }

    /**
     * Solves a type name that starts with a package name: the name of a type of the package, followed by names of member
     * types (JLS 6.5.5.2).
     */
    private Optional<ResolvedReferenceTypeDeclaration> solveQualifiedTypeName(String name, Node node) {
        for (TypeDeclaration<?> type : wrappedNode.getTypes()) {
            if (type.getFullyQualifiedName().filter(name::equals).isPresent()) {
                return Optional.of(JavaParserFacade.get(typeSolver).getTypeDeclaration(type));
            }
        }
        if (!isCompositeName(name)) {
            return Optional.empty();
        }
        Optional<ResolvedReferenceTypeDeclaration> type = typeNamed(name);
        int dot = name.lastIndexOf('.');
        return type.isPresent()
                ? type
                : solveQualifiedTypeName(name.substring(0, dot), node)
                        .flatMap(qualifier -> memberTypeDenotedBy(name.substring(dot + 1), qualifier, node));
    }

    /*
     * Returns true if the name contains 'dot' separator.
     */
    protected boolean isCompositeName(String name) {
        return name.contains(".");
    }

    private String qName(ClassOrInterfaceType type) {
        if (type.getScope().isPresent()) {
            return qName(type.getScope().get()) + "." + type.getName().getId();
        }
        return type.getName().getId();
    }

    private String qName(Name name) {
        if (name.getQualifier().isPresent()) {
            return qName(name.getQualifier().get()) + "." + name.getId();
        }
        return name.getId();
    }

    private String toSimpleName(String qName) {
        String[] parts = qName.split("\\.");
        return parts[parts.length - 1];
    }

    private String packageName(String qName) {
        int lastDot = qName.lastIndexOf('.');
        if (lastDot == -1) {
            throw new UnsupportedOperationException();
        }
        return qName.substring(0, lastDot);
    }

    @Override
    public SymbolReference<ResolvedMethodDeclaration> solveMethod(
            String name,
            List<ResolvedType> argumentsTypes,
            boolean staticOnly,
            ResolvedReferenceTypeDeclaration invocationContext) {
        for (ImportDeclaration importDecl : wrappedNode.getImports()) {
            if (importDecl.isStatic()) {
                if (importDecl.isAsterisk()) {
                    String importString = importDecl.getNameAsString();

                    if (this.wrappedNode.getPackageDeclaration().isPresent()
                            && this.wrappedNode
                                    .getPackageDeclaration()
                                    .get()
                                    .getName()
                                    .getIdentifier()
                                    .equals(packageName(importString))
                            && this.wrappedNode.getTypes().stream()
                                    .anyMatch(it -> it.getName().getIdentifier().equals(toSimpleName(importString)))) {
                        // We are using a static import on a type defined in this file. It means the value was not found
                        // at a lower level so this will fail
                        return SymbolReference.unsolved();
                    }

                    ResolvedTypeDeclaration ref = typeSolver.solveType(importString);
                    SymbolReference<ResolvedMethodDeclaration> method =
                            MethodResolutionLogic.solveMethodInType(ref, name, argumentsTypes, true, invocationContext);
                    if (method.isSolved()) {
                        return method;
                    }
                } else {
                    String qName = importDecl.getNameAsString();

                    if (qName.equals(name) || qName.endsWith("." + name)) {
                        String typeName = getType(qName);
                        ResolvedTypeDeclaration ref = typeSolver.solveType(typeName);
                        SymbolReference<ResolvedMethodDeclaration> method = MethodResolutionLogic.solveMethodInType(
                                ref, name, argumentsTypes, true, invocationContext);
                        if (method.isSolved()) {
                            return method;
                        }
                        return SymbolReference.unsolved();
                    }
                }
            }
        }
        return SymbolReference.unsolved();
    }

    @Override
    public List<ResolvedFieldDeclaration> fieldsExposedToChild(Node child) {
        List<ResolvedFieldDeclaration> res = new LinkedList<>();
        // Consider the static imports for static fields
        for (ImportDeclaration importDeclaration : wrappedNode.getImports()) {
            if (importDeclaration.isStatic()) {
                Name typeNameAsNode = importDeclaration.isAsterisk()
                        ? importDeclaration.getName()
                        : importDeclaration.getName().getQualifier().get();
                String typeName = typeNameAsNode.asString();
                ResolvedReferenceTypeDeclaration typeDeclaration = typeSolver.solveType(typeName);
                res.addAll(typeDeclaration.getAllFields().stream()
                        .filter(f -> f.isStatic())
                        .filter(f -> importDeclaration.isAsterisk()
                                || importDeclaration.getName().getIdentifier().equals(f.getName()))
                        .collect(Collectors.toList()));
            }
        }
        return res;
    }

    ///
    /// Private methods
    ///

    private String getType(String qName) {
        int index = qName.lastIndexOf('.');
        if (index == -1) {
            throw new UnsupportedOperationException();
        }
        String typeName = qName.substring(0, index);
        return typeName;
    }

    private String getMember(String qName) {
        int index = qName.lastIndexOf('.');
        if (index == -1) {
            throw new UnsupportedOperationException();
        }
        String memberName = qName.substring(index + 1);
        return memberName;
    }
}
