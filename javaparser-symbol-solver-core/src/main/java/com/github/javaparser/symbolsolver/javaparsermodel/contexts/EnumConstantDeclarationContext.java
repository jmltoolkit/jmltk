/* This file is part of jmltoolkit project - https://github.com/jmltoolkit
 * jmltk is licensed under the Lesser GNU General Public License Version 2 and Apache License
 * SPDX-License-Identifier: LGPL-3.0-or-later Apache-2.0
 */
package com.github.javaparser.symbolsolver.javaparsermodel.contexts;

import com.github.javaparser.ast.Node;
import com.github.javaparser.ast.body.BodyDeclaration;
import com.github.javaparser.ast.body.EnumConstantDeclaration;
import com.github.javaparser.resolution.TypeSolver;
import com.github.javaparser.resolution.declarations.ResolvedTypeDeclaration;
import com.github.javaparser.resolution.declarations.ResolvedValueDeclaration;
import com.github.javaparser.resolution.model.SymbolReference;
import com.github.javaparser.symbolsolver.javaparsermodel.JavaParserFacade;
import com.github.javaparser.symbolsolver.javaparsermodel.JavaParserFactory;

import java.util.Optional;

public class EnumConstantDeclarationContext extends AbstractJavaParserContext<EnumConstantDeclaration> {

    public EnumConstantDeclarationContext(EnumConstantDeclaration wrappedNode, TypeSolver typeSolver) {
        super(wrappedNode, typeSolver);
    }

    /**
     * The scope of a field declared in the class body of an enum constant is this class body (JLS 6.3), which does not
     * include the arguments of the enum constant.
     */
    @Override
    protected SymbolReference<? extends ResolvedValueDeclaration> solveSymbolExposedToChild(String name, Node child) {
        if (child instanceof BodyDeclaration) {
            for (BodyDeclaration<?> member : wrappedNode.getClassBody()) {
                SymbolReference<? extends ResolvedValueDeclaration> field =
                        solveWith(JavaParserFactory.getSymbolDeclarator(member, typeSolver), name);
                if (field.isSolved()) {
                    return field;
                }
            }
        }
        return solveSymbolInParentContext(name);
    }

    /**
     * The scope of a member type of the class body of an enum constant is this class body (JLS 6.3).
     */
    @Override
    protected Optional<? extends ResolvedTypeDeclaration> typeExposedToChild(String name, Node child) {
        return child instanceof BodyDeclaration
                ? wrappedNode.getClassBody().stream()
                        .filter(BodyDeclaration::isTypeDeclaration)
                        .map(BodyDeclaration::asTypeDeclaration)
                        .filter(type -> type.getNameAsString().equals(name))
                        .findFirst()
                        .map(JavaParserFacade.get(typeSolver)::getTypeDeclaration)
                : Optional.empty();
    }
}
