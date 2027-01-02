/* This file is part of jmltoolkit project - https://github.com/jmltoolkit
 * jmltk is licensed under the Lesser GNU General Public License Version 2 and Apache License
 * SPDX-License-Identifier: LGPL-3.0-or-later Apache-2.0
 */
package com.github.javaparser.symbolsolver.javaparsermodel.contexts;

import com.github.javaparser.ast.Node;
import com.github.javaparser.ast.body.TypeDeclaration;
import com.github.javaparser.ast.nodeTypes.NodeWithTypeParameters;
import com.github.javaparser.ast.type.TypeParameter;
import com.github.javaparser.resolution.TypeSolver;
import com.github.javaparser.resolution.declarations.ResolvedTypeDeclaration;
import com.github.javaparser.symbolsolver.javaparsermodel.declarations.JavaParserTypeParameter;

import java.util.Optional;

/**
 * Context of the types named in the extends, implements and permits clauses of a type declaration.
 * <p>
 * The member types of the declaration are not in scope in these clauses, since the scope of a member is the body of
 * the declaration (JLS 6.3). Names are resolved against the type parameters of the declaration, which are in scope
 * in the type arguments of its superclass and superinterface types (JLS 6.3), then against the context containing
 * the declaration.
 * <p>
 * The permits clause (JLS 8.1.6, JLS 9.1.4) names classes and interfaces: javac rejects a name of a type parameter
 * there, so looking at the type parameters first does not change the resolution of a valid permits clause.
 */
public class TypeDeclarationExtendsContext extends AbstractJavaParserContext<TypeDeclaration<?>> {

    public TypeDeclarationExtendsContext(TypeDeclaration<?> wrappedNode, TypeSolver typeSolver) {
        super(wrappedNode, typeSolver);
    }

    @Override
    protected Optional<? extends ResolvedTypeDeclaration> typeExposedToChild(String name, Node child) {
        if (wrappedNode instanceof NodeWithTypeParameters) {
            for (TypeParameter typeParameter : ((NodeWithTypeParameters<?>) wrappedNode).getTypeParameters()) {
                if (typeParameter.getName().getId().equals(name)) {
                    return Optional.of(new JavaParserTypeParameter(typeParameter, typeSolver));
                }
            }
        }
        return Optional.empty();
    }
}
