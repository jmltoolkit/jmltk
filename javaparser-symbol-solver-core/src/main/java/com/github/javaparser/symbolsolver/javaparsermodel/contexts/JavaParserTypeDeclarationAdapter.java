/* This file is part of jmltoolkit project - https://github.com/jmltoolkit
 * jmltk is licensed under the Lesser GNU General Public License Version 2 and Apache License
 * SPDX-License-Identifier: LGPL-3.0-or-later Apache-2.0
 */
package com.github.javaparser.symbolsolver.javaparsermodel.contexts;

import com.github.javaparser.ast.Node;
import com.github.javaparser.ast.NodeList;
import com.github.javaparser.ast.body.BodyDeclaration;
import com.github.javaparser.ast.body.ClassOrInterfaceDeclaration;
import com.github.javaparser.ast.body.TypeDeclaration;
import com.github.javaparser.ast.expr.AnnotationExpr;
import com.github.javaparser.ast.nodeTypes.NodeWithExtends;
import com.github.javaparser.ast.nodeTypes.NodeWithImplements;
import com.github.javaparser.ast.nodeTypes.NodeWithTypeParameters;
import com.github.javaparser.ast.type.TypeParameter;
import com.github.javaparser.resolution.Context;
import com.github.javaparser.resolution.TypeSolver;
import com.github.javaparser.resolution.declarations.*;
import com.github.javaparser.resolution.logic.ConstructorResolutionLogic;
import com.github.javaparser.resolution.logic.MethodResolutionLogic;
import com.github.javaparser.resolution.model.SymbolReference;
import com.github.javaparser.resolution.types.ResolvedType;
import com.github.javaparser.symbolsolver.javaparsermodel.JavaParserFacade;
import com.github.javaparser.symbolsolver.javaparsermodel.declarations.JavaParserTypeParameter;
import com.github.javaparser.symbolsolver.logic.MemberResolutionLogic;

import java.util.List;
import java.util.Optional;

/**
 * @author Federico Tomassetti
 */
public class JavaParserTypeDeclarationAdapter {

    private com.github.javaparser.ast.body.TypeDeclaration<?> wrappedNode;
    private TypeSolver typeSolver;
    private Context context;
    private ResolvedReferenceTypeDeclaration typeDeclaration;

    public JavaParserTypeDeclarationAdapter(
            com.github.javaparser.ast.body.TypeDeclaration<?> wrappedNode,
            TypeSolver typeSolver,
            ResolvedReferenceTypeDeclaration typeDeclaration,
            Context context) {
        this.wrappedNode = wrappedNode;
        this.typeSolver = typeSolver;
        this.typeDeclaration = typeDeclaration;
        this.context = context;
    }

    /**
     * Returns the type with the given simple name that the type declaration declares or inherits, if its scope includes
     * the given child. The scope of a member type is the body of the type declaration. The scope of a type parameter
     * also includes the type parameter section and the supertypes (JLS 6.3, 8.5, 9.5).
     */
    Optional<? extends ResolvedTypeDeclaration> typeExposedToChild(String name, Node child) {
        if (!isInBody(child, wrappedNode)) {
            return isPermittedType(child, wrappedNode) ? Optional.empty() : getTypeParameter(name);
        }
        for (BodyDeclaration<?> member : wrappedNode.getMembers()) {
            if (member instanceof TypeDeclaration<?> type
                    && type.getNameAsString().equals(name)) {
                return Optional.of(JavaParserFacade.get(typeSolver).getTypeDeclaration(type));
            }
        }
        Optional<JavaParserTypeParameter> typeParameter = getTypeParameter(name);
        return typeParameter.isPresent()
                ? typeParameter
                : AbstractJavaParserContext.uniqueType(name, typeDeclaration.getInheritedMemberTypes(name));
    }

    /**
     * Returns whether a name in the given child of a type declaration is in the body of the type declaration.
     */
    static boolean isInBody(Node child, TypeDeclaration<?> declaration) {
        return !(child instanceof AnnotationExpr
                || child instanceof TypeParameter
                || declaration instanceof NodeWithExtends<?> subtype && contains(subtype.getExtendedTypes(), child)
                || declaration instanceof NodeWithImplements<?> subclass
                        && contains(subclass.getImplementedTypes(), child)
                || isPermittedType(child, declaration));
    }

    private static boolean isPermittedType(Node child, TypeDeclaration<?> declaration) {
        return declaration instanceof ClassOrInterfaceDeclaration type && contains(type.getPermittedTypes(), child);
    }

    private static boolean contains(NodeList<? extends Node> nodes, Node child) {
        return nodes.stream().anyMatch(node -> node == child);
    }

    private Optional<JavaParserTypeParameter> getTypeParameter(String name) {
        return wrappedNode instanceof NodeWithTypeParameters<?> generic
                ? generic.getTypeParameters().stream()
                        .filter(parameter -> parameter.getNameAsString().equals(name))
                        .findFirst()
                        .map(parameter -> new JavaParserTypeParameter(parameter, typeSolver))
                : Optional.empty();
    }

    public SymbolReference<ResolvedMethodDeclaration> solveMethod(
            String name,
            List<ResolvedType> argumentsTypes,
            boolean staticOnly,
            ResolvedReferenceTypeDeclaration invocationContext) {

        // Begin by locating the methods this type declares or inherits.
        List<ResolvedMethodDeclaration> candidateMethods =
                MemberResolutionLogic.collectCandidateMembers(typeDeclaration, name, argumentsTypes, staticOnly);

        // If we haven't located any candidates that are declared on this type or its ancestors, consider the parent
        // context.
        // This is relevant e.g. with nested classes.
        // Note that we want to avoid infinite recursion when a class is using its own method - see issue #75
        // We also want to avoid infinite recursion when handling static imports - see issue #4358
        if (candidateMethods.isEmpty() && !staticOnly) {
            SymbolReference<ResolvedMethodDeclaration> parentSolution = context.getParent()
                    .orElseThrow(() -> new RuntimeException("Parent context unexpectedly empty."))
                    .solveMethod(name, argumentsTypes, staticOnly, invocationContext);
            if (parentSolution.isSolved()) {
                candidateMethods.add(parentSolution.getCorrespondingDeclaration());
            }
        }

        // if is interface and candidate method list is empty, we should check the Object Methods
        // Limitation: this includes the protected ones, e.g. clone(), which are not members of an interface (JLS 9.2),
        // so an unqualified clone() in an interface resolves to Object.clone().
        if (candidateMethods.isEmpty() && typeDeclaration.isInterface()) {
            SymbolReference<ResolvedMethodDeclaration> res = MethodResolutionLogic.solveMethodInType(
                    typeSolver.getSolvedJavaLangObject(), name, argumentsTypes, false, invocationContext);
            if (res.isSolved()) {
                candidateMethods.add(res.getCorrespondingDeclaration());
            }
        }

        return MethodResolutionLogic.findMostApplicable(
                candidateMethods,
                name,
                argumentsTypes,
                typeSolver,
                MemberResolutionLogic.parameterTypesSeenFrom(typeDeclaration),
                invocationContext);
    }

    public SymbolReference<ResolvedConstructorDeclaration> solveConstructor(List<ResolvedType> argumentsTypes) {
        if (typeDeclaration instanceof ResolvedClassDeclaration) {
            return ConstructorResolutionLogic.findMostApplicable(
                    typeDeclaration.getConstructors(), argumentsTypes, typeSolver);
        }
        return SymbolReference.unsolved();
    }
}
