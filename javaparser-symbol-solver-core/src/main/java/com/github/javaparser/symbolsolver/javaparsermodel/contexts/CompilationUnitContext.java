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
import com.github.javaparser.resolution.declarations.HasAccessSpecifier;
import com.github.javaparser.resolution.declarations.ResolvedFieldDeclaration;
import com.github.javaparser.resolution.declarations.ResolvedMethodDeclaration;
import com.github.javaparser.resolution.declarations.ResolvedReferenceTypeDeclaration;
import com.github.javaparser.resolution.declarations.ResolvedTypeDeclaration;
import com.github.javaparser.resolution.declarations.ResolvedValueDeclaration;
import com.github.javaparser.resolution.logic.MethodResolutionLogic;
import com.github.javaparser.resolution.model.SymbolReference;
import com.github.javaparser.resolution.types.ResolvedType;
import com.github.javaparser.symbolsolver.javaparsermodel.JavaParserFacade;
import com.github.javaparser.symbolsolver.resolution.SymbolSolver;

import java.util.Comparator;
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

        // Look among statically imported fields. A field imported by its name shadows a field with this name that is
        // imported on demand (JLS 6.4.1).
        return wrappedNode.getImports().stream()
                .filter(ImportDeclaration::isStatic)
                .sorted(Comparator.comparing(ImportDeclaration::isAsterisk))
                .map(importDecl -> solveImportedField(name, importDecl))
                .filter(SymbolReference::isSolved)
                .findFirst()
                .orElseGet(SymbolReference::unsolved);
    }

    /**
     * Returns the field with the given name if a static import declaration imports it. The declaration imports the static
     * members of a type that are accessible (JLS 7.5.3, 7.5.4).
     */
    private SymbolReference<ResolvedValueDeclaration> solveImportedField(String name, ImportDeclaration importDecl) {
        Name importedName = importDecl.getName();
        if (!importDecl.isAsterisk() && !importedName.getIdentifier().equals(name)) {
            return SymbolReference.unsolved();
        }
        String typeName = importDecl.isAsterisk() ? importedName.asString() : getType(importedName.asString());
        SymbolReference<ResolvedReferenceTypeDeclaration> reference = typeSolver.tryToSolveType(typeName);
        if (!reference.isSolved()) {
            return SymbolReference.unsolved();
        }
        ResolvedReferenceTypeDeclaration type = reference.getCorrespondingDeclaration();
        if (type.isEnum() && type.asEnum().hasEnumConstant(name)) {
            return SymbolReference.solved(type.asEnum().getEnumConstant(name));
        }
        for (ResolvedFieldDeclaration field : type.getVisibleFields(name)) {
            if (field.isStatic() && isAccessible(field.accessSpecifier(), field.declaringType(), importDecl)) {
                return SymbolReference.solved(field);
            }
        }
        return SymbolReference.unsolved();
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
        Optional<ResolvedReferenceTypeDeclaration> inPackage = solveTypeInPackage(packageName, name);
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

    /**
     * Solves a name among the types of a package. A package only makes its types visible, not its subpackages
     * (JLS 6.5.2, 7.5.2), so the first identifier of a composite name must denote a type of that package.
     */
    private Optional<ResolvedReferenceTypeDeclaration> solveTypeInPackage(String packageName, String name) {
        if (isCompositeName(name)) {
            String prefix = name.substring(0, name.indexOf('.'));
            SymbolReference<ResolvedReferenceTypeDeclaration> outerMostRef =
                    typeSolver.tryToSolveType(packageName.isEmpty() ? prefix : packageName + "." + prefix);
            if (outerMostRef == null || !outerMostRef.isSolved()) {
                return Optional.empty();
            }
        }
        return packageName.isEmpty() ? typeNamed(name) : typeNamed(packageName + "." + name);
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
