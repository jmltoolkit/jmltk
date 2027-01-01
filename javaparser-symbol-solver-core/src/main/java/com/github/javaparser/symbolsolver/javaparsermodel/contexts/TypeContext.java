/* This file is part of jmltoolkit project - https://github.com/jmltoolkit
 * jmltk is licensed under the Lesser GNU General Public License Version 2 and Apache License
 * SPDX-License-Identifier: LGPL-3.0-or-later Apache-2.0
 */
package com.github.javaparser.symbolsolver.javaparsermodel.contexts;

import com.github.javaparser.ast.expr.EnclosedExpr;
import com.github.javaparser.ast.expr.Expression;
import com.github.javaparser.ast.expr.NameExpr;
import com.github.javaparser.ast.expr.ObjectCreationExpr;
import com.github.javaparser.ast.type.ClassOrInterfaceType;
import com.github.javaparser.ast.type.Type;
import com.github.javaparser.resolution.TypeSolver;
import com.github.javaparser.resolution.declarations.ResolvedReferenceTypeDeclaration;
import com.github.javaparser.resolution.declarations.ResolvedTypeDeclaration;
import com.github.javaparser.resolution.model.SymbolReference;
import com.github.javaparser.symbolsolver.javaparsermodel.JavaParserFacade;
import com.github.javaparser.symbolsolver.javaparsermodel.declarations.JavaParserVariableDeclaration;

import java.util.Collection;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.Map;
import java.util.Optional;

public class TypeContext extends AbstractJavaParserContext<Type> {

    /**
     * The types that the current lookup has solved. A name in a nested class can denote a member type that an enclosing
     * class inherits. Its lookup therefore solves the supertypes of all enclosing classes, and the lookup of each of
     * these supertypes solves those of the classes further out.
     */
    private static final ThreadLocal<Map<ClassOrInterfaceType, SymbolReference<ResolvedTypeDeclaration>>> SOLVED_TYPES =
            new ThreadLocal<>();

    public TypeContext(Type wrappedNode, TypeSolver typeSolver) {
        super(wrappedNode, typeSolver);
    }

    @Override
    public SymbolReference<ResolvedTypeDeclaration> solveType(ClassOrInterfaceType type) {
        Map<ClassOrInterfaceType, SymbolReference<ResolvedTypeDeclaration>> solvedTypes = SOLVED_TYPES.get();
        if (solvedTypes == null) {
            SOLVED_TYPES.set(new IdentityHashMap<>());
            try {
                return solveTypeOnce(type);
            } finally {
                SOLVED_TYPES.remove();
            }
        }
        SymbolReference<ResolvedTypeDeclaration> reference = solvedTypes.get(type);
        if (reference == null) {
            reference = solveTypeOnce(type);
            solvedTypes.put(type, reference);
        }
        return reference;
    }

    private SymbolReference<ResolvedTypeDeclaration> solveTypeOnce(ClassOrInterfaceType type) {
        // in a qualified class instance creation expression q.new C<A>(), C denotes a member class of the type of q
        // (JLS 15.9.1)
        if (type == wrappedNode
                && type.getParentNode().orElse(null) instanceof ObjectCreationExpr creation
                && creation.getType() == type
                && creation.hasScope()) {
            Optional<ResolvedReferenceTypeDeclaration> anonymousClass =
                    findAnonymousClass(creation.getScope().get());
            Collection<ResolvedReferenceTypeDeclaration> declarations = anonymousClass.isPresent()
                    ? Collections.singleton(anonymousClass.get())
                    : findTypeDeclarations(creation.getScope());
            for (ResolvedReferenceTypeDeclaration declaration : declarations) {
                Optional<ResolvedReferenceTypeDeclaration> memberClass =
                        memberTypeDenotedBy(type.getNameAsString(), declaration, type);
                if (memberClass.isPresent()) {
                    return SymbolReference.solved(memberClass.get());
                }
            }
            return SymbolReference.unsolved();
        }
        return super.solveType(type);
    }

    /**
     * Returns the anonymous class that is the type of the given expression. The expression is a class instance creation
     * expression with a class body (JLS 15.9.5) or a variable that is declared with var and initialized with such an
     * expression (JLS 14.4.1). JavaParserFacade.getType returns the superclass for these expressions.
     */
    private Optional<ResolvedReferenceTypeDeclaration> findAnonymousClass(Expression expr) {
        if (expr instanceof EnclosedExpr enclosed) {
            return findAnonymousClass(enclosed.getInner());
        }
        if (expr instanceof ObjectCreationExpr creation
                && creation.getAnonymousClassBody().isPresent()) {
            return Optional.of(JavaParserFacade.get(typeSolver).getTypeDeclaration(creation));
        }
        if (expr instanceof NameExpr name
                && JavaParserFacade.get(typeSolver).solve(name).getDeclaration().orElse(null)
                        instanceof JavaParserVariableDeclaration variable
                && variable.getVariableDeclarator().getType().isVarType()) {
            return variable.getVariableDeclarator().getInitializer().flatMap(this::findAnonymousClass);
        }
        return Optional.empty();
    }
}
