/* This file is part of jmltoolkit project - https://github.com/jmltoolkit
 * jmltk is licensed under the Lesser GNU General Public License Version 2 and Apache License
 * SPDX-License-Identifier: LGPL-3.0-or-later Apache-2.0
 */
package com.github.javaparser.symbolsolver.javaparsermodel.contexts;

import com.github.javaparser.ast.Node;
import com.github.javaparser.ast.body.TypeDeclaration;
import com.github.javaparser.ast.body.VariableDeclarator;
import com.github.javaparser.ast.expr.TypePatternExpr;
import com.github.javaparser.ast.jml.stmt.JmlGhostStmt;
import com.github.javaparser.ast.jml.stmt.JmlRefiningStmt;
import com.github.javaparser.ast.stmt.LocalClassDeclarationStmt;
import com.github.javaparser.ast.stmt.LocalEnumDeclarationStmt;
import com.github.javaparser.ast.stmt.LocalRecordDeclarationStmt;
import com.github.javaparser.ast.stmt.Statement;
import com.github.javaparser.resolution.TypeSolver;
import com.github.javaparser.resolution.declarations.ResolvedMethodDeclaration;
import com.github.javaparser.resolution.declarations.ResolvedReferenceTypeDeclaration;
import com.github.javaparser.resolution.declarations.ResolvedTypeDeclaration;
import com.github.javaparser.resolution.model.SymbolReference;
import com.github.javaparser.resolution.types.ResolvedType;
import com.github.javaparser.symbolsolver.javaparsermodel.JavaParserFacade;
import com.github.javaparser.symbolsolver.javaparsermodel.JavaParserFactory;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Optional;
import java.util.stream.Collectors;

/**
 * @author Federico Tomassetti
 */
public class StatementContext<N extends Statement> extends AbstractJavaParserContext<N> {

    public StatementContext(N wrappedNode, TypeSolver typeSolver) {
        super(wrappedNode, typeSolver);
    }

    /**
     * Returns the statements of a block that precede the given child of the block. The child can also be a JML contract
     * of the block, which no statement precedes.
     */
    private static List<Statement> statementsBefore(Node child, List<Statement> statements) {
        for (int i = 0; i < statements.size(); i++) {
            if (statements.get(i) == child) {
                return statements.subList(0, i);
            }
        }
        return Collections.emptyList();
    }

    /**
     * Returns the local variables declared in the statements of a block that precede the given child of the block, the
     * nearest one first.
     */
    protected static List<VariableDeclarator> localVariablesDeclaredBefore(Node child, List<Statement> statements) {
        List<VariableDeclarator> variables = new ArrayList<>();
        for (Statement statement : statementsBefore(child, statements).reversed()) {
            variables.addAll(localVariablesDeclaredIn(statement));
        }
        return variables;
    }

    /**
     * Returns the pattern variables introduced by the statements of a block that precede the given child of the block,
     * the nearest one first.
     */
    protected static List<TypePatternExpr> typePatternExprsIntroducedBefore(
            Node child, List<Statement> statements, TypeSolver typeSolver) {
        return typePatternExprsIntroducedBy(statementsBefore(child, statements), typeSolver);
    }

    /**
     * Returns the pattern variables introduced by a list of statements, those of the last statement first. A loop
     * condition can contain the names of pattern variables of the statements in front of it. The source order limits the
     * depth of the recursion.
     */
    protected static List<TypePatternExpr> typePatternExprsIntroducedBy(
            List<Statement> statements, TypeSolver typeSolver) {
        List<TypePatternExpr> patterns = new ArrayList<>();
        for (Statement statement : statements) {
            patterns.addAll(0, typePatternExprsIntroducedBy(statement, typeSolver));
        }
        return patterns;
    }

    /**
     * Returns the local variables of a local variable declaration statement. The scope of a local variable declared in
     * any other statement ends with that statement (JLS 6.3).
     */
    static List<VariableDeclarator> localVariablesDeclaredIn(Statement statement) {
        if (statement instanceof JmlGhostStmt ghostStmt) {
            return localVariablesDeclaredIn(ghostStmt.getStatement());
        }
        if (statement instanceof JmlRefiningStmt refiningStmt) {
            // the JML markers begin and end do not introduce a local scope (JML reference manual, 11.12)
            return refiningStmt.getStatements().stream()
                    .flatMap(contained -> localVariablesDeclaredIn(contained).stream())
                    .collect(Collectors.toList());
        }
        if (statement.isExpressionStmt()
                && statement.asExpressionStmt().getExpression().isVariableDeclarationExpr()) {
            return statement
                    .asExpressionStmt()
                    .getExpression()
                    .asVariableDeclarationExpr()
                    .getVariables();
        }
        return Collections.emptyList();
    }

    /**
     * Returns the pattern variables introduced by a statement. Their scope includes the following statements of the block
     * (JLS 6.3.2). An expression statement introduces none.
     */
    protected static List<TypePatternExpr> typePatternExprsIntroducedBy(Statement statement, TypeSolver typeSolver) {
        if (statement.isExpressionStmt()) {
            return Collections.emptyList();
        }
        return ((StatementContext<?>) JavaParserFactory.getContext(statement, typeSolver)).getIntroducedTypePatterns();
    }

    /**
     * Returns the local class or interface with the given name that a statement of a block before the given child of the
     * block declares.
     */
    protected static Optional<ResolvedTypeDeclaration> localTypeDeclaredBefore(
            String name, Node child, List<Statement> statements, TypeSolver typeSolver) {
        return localTypeDeclaredIn(name, statementsBefore(child, statements), typeSolver);
    }

    private static Optional<ResolvedTypeDeclaration> localTypeDeclaredIn(
            String name, List<Statement> statements, TypeSolver typeSolver) {
        for (Statement statement : statements) {
            for (TypeDeclaration<?> type : localTypesDeclaredIn(statement)) {
                if (type.getNameAsString().equals(name)) {
                    return Optional.of(JavaParserFacade.get(typeSolver).getTypeDeclaration(type));
                }
            }
        }
        return Optional.empty();
    }

    private static List<TypeDeclaration<?>> localTypesDeclaredIn(Statement statement) {
        if (statement instanceof LocalClassDeclarationStmt classDeclarationStmt) {
            return List.of(classDeclarationStmt.getClassDeclaration());
        }
        if (statement instanceof LocalEnumDeclarationStmt enumDeclarationStmt) {
            return List.of(enumDeclarationStmt.getEnumDeclaration());
        }
        if (statement instanceof LocalRecordDeclarationStmt recordDeclarationStmt) {
            return List.of(recordDeclarationStmt.getRecordDeclaration());
        }
        if (statement instanceof JmlRefiningStmt refiningStmt) {
            return refiningStmt.getStatements().stream()
                    .flatMap(contained -> localTypesDeclaredIn(contained).stream())
                    .collect(Collectors.toList());
        }
        return Collections.emptyList();
    }

    /**
     * The scope of a local class or interface is the rest of the block, which includes its own declaration (JLS 6.3).
     */
    @Override
    protected Optional<? extends ResolvedTypeDeclaration> typeExposedToChild(String name, Node child) {
        return localTypeDeclaredIn(name, List.of(wrappedNode), typeSolver);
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

    public List<TypePatternExpr> getIntroducedTypePatterns() {
        return Collections.emptyList();
    }
}
