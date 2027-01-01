/* This file is part of jmltoolkit project - https://github.com/jmltoolkit
 * jmltk is licensed under the Lesser GNU General Public License Version 2 and Apache License
 * SPDX-License-Identifier: LGPL-3.0-or-later Apache-2.0
 */
package com.github.javaparser.symbolsolver.javaparsermodel.contexts;

import com.github.javaparser.ast.body.CompactConstructorDeclaration;
import com.github.javaparser.ast.body.Parameter;
import com.github.javaparser.ast.body.RecordDeclaration;
import com.github.javaparser.resolution.TypeSolver;
import com.github.javaparser.resolution.declarations.ResolvedValueDeclaration;
import com.github.javaparser.resolution.model.SymbolReference;
import com.github.javaparser.symbolsolver.javaparsermodel.declarations.JavaParserSymbolDeclaration;

import static com.github.javaparser.resolution.Navigator.demandParentNode;

public class CompactConstructorContext extends AbstractJavaParserContext<CompactConstructorDeclaration> {

    public CompactConstructorContext(CompactConstructorDeclaration wrappedNode, TypeSolver typeSolver) {
        super(wrappedNode, typeSolver);
    }

    /**
     * The formal parameters of a compact canonical constructor are declared implicitly. They have the names and types
     * of the record components (JLS 8.10.4.2).
     */
    @Override
    public SymbolReference<? extends ResolvedValueDeclaration> solveSymbol(String name) {
        for (Parameter parameter : ((RecordDeclaration) demandParentNode(wrappedNode)).getParameters()) {
            if (parameter.getNameAsString().equals(name)) {
                return SymbolReference.solved(JavaParserSymbolDeclaration.parameter(parameter, typeSolver));
            }
        }
        return solveSymbolInParentContext(name);
    }
}
