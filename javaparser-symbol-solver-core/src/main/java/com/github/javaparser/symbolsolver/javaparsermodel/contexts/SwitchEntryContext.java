/* This file is part of jmltoolkit project - https://github.com/jmltoolkit
 * jmltk is licensed under the Lesser GNU General Public License Version 2 and Apache License
 * SPDX-License-Identifier: LGPL-3.0-or-later Apache-2.0
 */
package com.github.javaparser.symbolsolver.javaparsermodel.contexts;

import com.github.javaparser.ast.Node;
import com.github.javaparser.ast.body.VariableDeclarator;
import com.github.javaparser.ast.expr.TypePatternExpr;
import com.github.javaparser.ast.nodeTypes.SwitchNode;
import com.github.javaparser.ast.stmt.Statement;
import com.github.javaparser.ast.stmt.SwitchEntry;
import com.github.javaparser.resolution.TypeSolver;
import com.github.javaparser.resolution.declarations.ResolvedMethodDeclaration;
import com.github.javaparser.resolution.declarations.ResolvedReferenceTypeDeclaration;
import com.github.javaparser.resolution.declarations.ResolvedTypeDeclaration;
import com.github.javaparser.resolution.declarations.ResolvedValueDeclaration;
import com.github.javaparser.resolution.model.SymbolReference;
import com.github.javaparser.resolution.types.ResolvedType;
import com.github.javaparser.symbolsolver.javaparsermodel.JavaParserFacade;
import com.github.javaparser.symbolsolver.javaparsermodel.PatternVariableVisitor;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Optional;
import java.util.stream.Collectors;

import static com.github.javaparser.resolution.Navigator.demandParentNode;

/**
 * @author Federico Tomassetti
 */
public class SwitchEntryContext extends AbstractJavaParserContext<SwitchEntry> {

    public SwitchEntryContext(SwitchEntry wrappedNode, TypeSolver typeSolver) {
        super(wrappedNode, typeSolver);
    }

    /**
     * A case constant can be the simple name of a constant of the enum over which the switch is executed (JLS 14.11.1).
     * This constant is not in scope in the other parts of the switch entry.
     */
    @Override
    protected SymbolReference<? extends ResolvedValueDeclaration> solveSymbolExposedToChild(String name, Node child) {
        if (isLabel(child)) {
            SwitchNode switchNode = (SwitchNode) demandParentNode(wrappedNode);
            ResolvedType type = JavaParserFacade.get(typeSolver).getType(switchNode.getSelector());
            if (type.isReferenceType()
                    && type.asReferenceType().getTypeDeclaration().isPresent()) {
                ResolvedReferenceTypeDeclaration typeDeclaration =
                        type.asReferenceType().getTypeDeclaration().get();
                if (typeDeclaration.isEnum() && typeDeclaration.asEnum().hasEnumConstant(name)) {
                    return SymbolReference.solved(typeDeclaration.asEnum().getEnumConstant(name));
                }
            }
        }
        return super.solveSymbolExposedToChild(name, child);
    }

    /**
     * The scope of a local class or interface declared in a switch block is the rest of its statement group (JLS 6.3).
     */
    @Override
    protected Optional<? extends ResolvedTypeDeclaration> typeExposedToChild(String name, Node child) {
        return StatementContext.localTypeDeclaredBefore(name, child, wrappedNode.getStatements(), typeSolver);
    }

    @Override
    public SymbolReference<ResolvedMethodDeclaration> solveMethod(
            String name,
            List<ResolvedType> argumentsTypes,
            boolean staticOnly,
            ResolvedReferenceTypeDeclaration invocationContext) {
        // TODO: Document why staticOnly is forced to be false.
        return solveMethodInParentContext(name, argumentsTypes, false, invocationContext);
    }

    /**
     * The scope of a local variable declared in a switch block is the rest of the switch block. It includes the entries
     * that follow the entry of the declaration.
     */
    @Override
    public List<VariableDeclarator> localVariablesExposedToChild(Node child) {
        List<VariableDeclarator> variables =
                new ArrayList<>(StatementContext.localVariablesDeclaredBefore(child, wrappedNode.getStatements()));
        for (SwitchEntry entry : ((SwitchNode) demandParentNode(wrappedNode)).getEntries()) {
            if (entry == wrappedNode) {
                break;
            }
            for (Statement statement : entry.getStatements()) {
                variables.addAll(StatementContext.localVariablesDeclaredIn(statement));
            }
        }
        return variables;
    }

    /**
     * The scope of a pattern variable declared by a case pattern includes the guard and all statements of the entry.
     * The scope of a pattern variable that the guard introduces when true includes all statements of the entry (JLS
     * 6.3.3). The scope of a pattern variable that a statement of the entry introduces includes the following
     * statements of the entry (JLS 6.3.2.6).
     */
    @Override
    public List<TypePatternExpr> typePatternExprsExposedToChild(Node child) {
        if (isLabel(child)) {
            return Collections.emptyList();
        }
        List<TypePatternExpr> patterns = wrappedNode.getLabels().stream()
                .filter(label -> label.isComponentPatternExpr())
                .flatMap(label -> typePatternExprsDiscoveredInPattern(label.asComponentPatternExpr()).stream())
                .collect(Collectors.toList());
        if (child instanceof Statement && wrappedNode.getGuard().isPresent()) {
            patterns.addAll(wrappedNode
                    .getGuard()
                    .get()
                    .accept(new PatternVariableVisitor(), null)
                    .getVariablesIntroducedIfTrue());
        }
        patterns.addAll(
                StatementContext.typePatternExprsIntroducedBefore(child, wrappedNode.getStatements(), typeSolver));
        return patterns;
    }

    private boolean isLabel(Node child) {
        return wrappedNode.getLabels().stream().anyMatch(label -> label == child);
    }
}
