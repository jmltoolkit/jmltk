/* This file is part of jmltoolkit project - https://github.com/jmltoolkit
 * jmltk is licensed under the Lesser GNU General Public License Version 2 and Apache License
 * SPDX-License-Identifier: LGPL-3.0-or-later Apache-2.0
 */
package com.github.javaparser.symbolsolver.javaparsermodel;

import com.github.javaparser.ast.CompilationUnit;
import com.github.javaparser.ast.Node;
import com.github.javaparser.ast.body.*;
import com.github.javaparser.ast.expr.*;
import com.github.javaparser.ast.jml.body.JmlLemmaDeclaration;
import com.github.javaparser.ast.jml.clauses.JmlContract;
import com.github.javaparser.ast.jml.clauses.JmlForallClause;
import com.github.javaparser.ast.jml.clauses.JmlSignalsClause;
import com.github.javaparser.ast.jml.clauses.JmlSimpleExprClause;
import com.github.javaparser.ast.jml.expr.JmlLetExpr;
import com.github.javaparser.ast.jml.expr.JmlQuantifiedExpr;
import com.github.javaparser.ast.jml.stmt.JmlRefiningStmt;
import com.github.javaparser.ast.key.KeyCcatchParameter;
import com.github.javaparser.ast.key.KeyCcatchReturn;
import com.github.javaparser.ast.key.KeyMethodCallStmt;
import com.github.javaparser.ast.stmt.*;
import com.github.javaparser.ast.type.ClassOrInterfaceType;
import com.github.javaparser.resolution.Context;
import com.github.javaparser.resolution.SymbolDeclarator;
import com.github.javaparser.resolution.TypeSolver;
import com.github.javaparser.symbolsolver.javaparsermodel.contexts.*;
import com.github.javaparser.symbolsolver.javaparsermodel.contexts.jml.*;
import com.github.javaparser.symbolsolver.javaparsermodel.contexts.key.KeyCcatchParameterContext;
import com.github.javaparser.symbolsolver.javaparsermodel.contexts.key.KeyCcatchReturnContext;
import com.github.javaparser.symbolsolver.javaparsermodel.declarators.*;

import static com.github.javaparser.resolution.Navigator.demandParentNode;

/**
 * @author Federico Tomassetti
 */
public class JavaParserFactory {

    public static Context getContext(Node node, TypeSolver typeSolver) {
        if (node == null) {
            throw new NullPointerException("Node should not be null");
        }

        if (node instanceof KeyCcatchReturn kcr) {
            return new KeyCcatchReturnContext(kcr, typeSolver);
        }

        if (node instanceof KeyCcatchParameter kcp) {
            return new KeyCcatchParameterContext(kcp, typeSolver);
        }

        if (node instanceof KeyMethodCallStmt kcr) {
            return new KeyMethodCallStmtContext(kcr, typeSolver);
        }

        if (node instanceof JmlQuantifiedExpr) {
            return new JmlQuantifiedExprContext((JmlQuantifiedExpr) node, typeSolver);
        }

        if (node instanceof JmlContract) {
            return new JmlContractContext((JmlContract) node, typeSolver);
        }

        if (node instanceof JmlLetExpr) {
            return new JmlLetExprContext((JmlLetExpr) node, typeSolver);
        }

        if (node instanceof JmlSignalsClause) {
            return new JmlSignalsClauseContext((JmlSignalsClause) node, typeSolver);
        }

        if (node instanceof JmlForallClause) {
            return new JmlForallClauseContext((JmlForallClause) node, typeSolver);
        }

        if (node instanceof JmlSimpleExprClause) {
            return new JmlSimpleExprClauseContext((JmlSimpleExprClause) node, typeSolver);
        }

        if (node instanceof JmlLemmaDeclaration) {
            return new JmlLemmaDeclarationContext((JmlLemmaDeclaration) node, typeSolver);
        }

        if (node instanceof JmlRefiningStmt) {
            return new JmlRefiningStmtContext((JmlRefiningStmt) node, typeSolver);
        }

        if (node instanceof ArrayAccessExpr) {
            return new ArrayAccessExprContext((ArrayAccessExpr) node, typeSolver);
        }
        if (node instanceof AnnotationDeclaration) {
            return new AnnotationDeclarationContext((AnnotationDeclaration) node, typeSolver);
        }
        if (node instanceof BinaryExpr) {
            return new BinaryExprContext((BinaryExpr) node, typeSolver);
        }
        if (node instanceof BlockStmt) {
            return new BlockStmtContext((BlockStmt) node, typeSolver);
        }
        if (node instanceof CompilationUnit) {
            return new CompilationUnitContext((CompilationUnit) node, typeSolver);
        }
        if (node instanceof EnclosedExpr) {
            return new EnclosedExprContext((EnclosedExpr) node, typeSolver);
        }
        if (node instanceof ForEachStmt) {
            return new ForEachStatementContext((ForEachStmt) node, typeSolver);
        }
        if (node instanceof ForStmt) {
            return new ForStatementContext((ForStmt) node, typeSolver);
        }
        if (node instanceof IfStmt) {
            return new IfStatementContext((IfStmt) node, typeSolver);
        }
        if (node instanceof WhileStmt) {
            return new WhileStatementContext((WhileStmt) node, typeSolver);
        }
        if (node instanceof DoStmt) {
            return new DoStatementContext((DoStmt) node, typeSolver);
        }
        if (node instanceof LabeledStmt) {
            return new LabeledStatementContext((LabeledStmt) node, typeSolver);
        }
        if (node instanceof LambdaExpr) {
            return new LambdaExprContext((LambdaExpr) node, typeSolver);
        }
        if (node instanceof MethodDeclaration) {
            return new MethodContext((MethodDeclaration) node, typeSolver);
        }
        if (node instanceof ConstructorDeclaration) {
            return new ConstructorContext((ConstructorDeclaration) node, typeSolver);
        }
        if (node instanceof CompactConstructorDeclaration) {
            return new CompactConstructorContext((CompactConstructorDeclaration) node, typeSolver);
        }
        if (node instanceof ClassOrInterfaceDeclaration) {
            return new ClassOrInterfaceDeclarationContext((ClassOrInterfaceDeclaration) node, typeSolver);
        }
        if (node instanceof MethodCallExpr) {
            return new MethodCallExprContext((MethodCallExpr) node, typeSolver);
        }
        if (node instanceof MethodReferenceExpr) {
            return new MethodReferenceExprContext((MethodReferenceExpr) node, typeSolver);
        }
        if (node instanceof EnumConstantDeclaration) {
            return new EnumConstantDeclarationContext((EnumConstantDeclaration) node, typeSolver);
        }
        if (node instanceof EnumDeclaration) {
            return new EnumDeclarationContext((EnumDeclaration) node, typeSolver);
        }
        if (node instanceof RecordDeclaration) {
            return new RecordDeclarationContext((RecordDeclaration) node, typeSolver);
        }
        if (node instanceof FieldAccessExpr) {
            return new FieldAccessContext((FieldAccessExpr) node, typeSolver);
        }
        if (node instanceof SwitchEntry) {
            return new SwitchEntryContext((SwitchEntry) node, typeSolver);
        }
        if (node instanceof TryStmt) {
            return new TryWithResourceContext((TryStmt) node, typeSolver);
        }
        if (node instanceof Statement) {
            return new StatementContext<>((Statement) node, typeSolver);
        }
        if (node instanceof CatchClause) {
            return new CatchClauseContext((CatchClause) node, typeSolver);
        }
        if (node instanceof UnaryExpr) {
            return new UnaryExprContext((UnaryExpr) node, typeSolver);
        }
        if (node instanceof VariableDeclarator) {
            return new VariableDeclaratorContext((VariableDeclarator) node, typeSolver);
        }
        if (node instanceof VariableDeclarationExpr) {
            return new VariableDeclarationExprContext((VariableDeclarationExpr) node, typeSolver);
        }
        if (node instanceof ObjectCreationExpr
                && ((ObjectCreationExpr) node).getAnonymousClassBody().isPresent()) {
            return new AnonymousClassDeclarationContext((ObjectCreationExpr) node, typeSolver);
        }
        if (node instanceof ObjectCreationExpr) {
            return new ObjectCreationContext((ObjectCreationExpr) node, typeSolver);
        }
        if (node instanceof ConditionalExpr) {
            return new ConditionalExprContext((ConditionalExpr) node, typeSolver);
        }
        if (node instanceof Expression) {
            return new ExpressionContext<>((Expression) node, typeSolver);
        }
        final Node parentNode = demandParentNode(node);
        if (node instanceof ClassOrInterfaceType && parentNode instanceof ClassOrInterfaceDeclaration) {
            ClassOrInterfaceDeclaration parentDeclaration = (ClassOrInterfaceDeclaration) parentNode;
            if (parentDeclaration.getImplementedTypes().contains(node)
                    || parentDeclaration.getExtendedTypes().contains(node)) {
                // When resolving names in implements and extends the body of the declaration
                // should not be searched so use limited context.
                return new ClassOrInterfaceDeclarationExtendsContext(parentDeclaration, typeSolver);
            }
        }
        return getContext(parentNode, typeSolver);
    }

    public static SymbolDeclarator getSymbolDeclarator(Node node, TypeSolver typeSolver) {
        if (node instanceof FieldDeclaration) {
            return new FieldSymbolDeclarator((FieldDeclaration) node, typeSolver);
        }
        if (node instanceof Parameter) {
            return new ParameterSymbolDeclarator((Parameter) node, typeSolver);
        }
        if (node instanceof TypePatternExpr) {
            return new TypePatternSymbolDeclarator((TypePatternExpr) node, typeSolver);
        }
        return new NoSymbolDeclarator<>(node, typeSolver);
    }
}
