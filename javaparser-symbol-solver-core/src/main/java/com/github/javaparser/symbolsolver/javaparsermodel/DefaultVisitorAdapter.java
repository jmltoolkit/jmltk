/* This file is part of jmltoolkit project - https://github.com/jmltoolkit
 * jmltk is licensed under the Lesser GNU General Public License Version 2 and Apache License
 * SPDX-License-Identifier: LGPL-3.0-or-later Apache-2.0
 */
package com.github.javaparser.symbolsolver.javaparsermodel;

import com.github.javaparser.ast.*;
import com.github.javaparser.ast.body.*;
import com.github.javaparser.ast.comments.BlockComment;
import com.github.javaparser.ast.comments.LineComment;
import com.github.javaparser.ast.comments.MarkdownComment;
import com.github.javaparser.ast.comments.TraditionalJavadocComment;
import com.github.javaparser.ast.expr.*;
import com.github.javaparser.ast.jml.body.*;
import com.github.javaparser.ast.jml.clauses.*;
import com.github.javaparser.ast.jml.doc.JmlDoc;
import com.github.javaparser.ast.jml.doc.JmlDocDeclaration;
import com.github.javaparser.ast.jml.doc.JmlDocStmt;
import com.github.javaparser.ast.jml.doc.JmlDocType;
import com.github.javaparser.ast.jml.expr.*;
import com.github.javaparser.ast.jml.proof.*;
import com.github.javaparser.ast.jml.stmt.*;
import com.github.javaparser.ast.key.*;
import com.github.javaparser.ast.key.sv.*;
import com.github.javaparser.ast.modules.*;
import com.github.javaparser.ast.stmt.*;
import com.github.javaparser.ast.type.*;
import com.github.javaparser.ast.visitor.GenericVisitor;
import com.github.javaparser.resolution.types.ResolvedType;

public class DefaultVisitorAdapter implements GenericVisitor<ResolvedType, Boolean> {
    @Override
    public ResolvedType visit(CompilationUnit node, Boolean aBoolean) {
        throw new UnsupportedOperationException(node.getClass().getCanonicalName());
    }

    @Override
    public ResolvedType visit(PackageDeclaration node, Boolean aBoolean) {
        throw new UnsupportedOperationException(node.getClass().getCanonicalName());
    }

    @Override
    public ResolvedType visit(TypeParameter node, Boolean aBoolean) {
        throw new UnsupportedOperationException(node.getClass().getCanonicalName());
    }

    @Override
    public ResolvedType visit(LineComment node, Boolean aBoolean) {
        throw new UnsupportedOperationException(node.getClass().getCanonicalName());
    }

    @Override
    public ResolvedType visit(BlockComment node, Boolean aBoolean) {
        throw new UnsupportedOperationException(node.getClass().getCanonicalName());
    }

    @Override
    public ResolvedType visit(MarkdownComment node, Boolean aBoolean) {
        throw new UnsupportedOperationException(node.getClass().getCanonicalName());
    }

    @Override
    public ResolvedType visit(ClassOrInterfaceDeclaration node, Boolean aBoolean) {
        throw new UnsupportedOperationException(node.getClass().getCanonicalName());
    }

    @Override
    public ResolvedType visit(EnumDeclaration node, Boolean aBoolean) {
        throw new UnsupportedOperationException(node.getClass().getCanonicalName());
    }

    @Override
    public ResolvedType visit(EnumConstantDeclaration node, Boolean aBoolean) {
        throw new UnsupportedOperationException(node.getClass().getCanonicalName());
    }

    @Override
    public ResolvedType visit(AnnotationDeclaration node, Boolean aBoolean) {
        throw new UnsupportedOperationException(node.getClass().getCanonicalName());
    }

    @Override
    public ResolvedType visit(AnnotationMemberDeclaration node, Boolean aBoolean) {
        throw new UnsupportedOperationException(node.getClass().getCanonicalName());
    }

    @Override
    public ResolvedType visit(FieldDeclaration node, Boolean aBoolean) {
        throw new UnsupportedOperationException(node.getClass().getCanonicalName());
    }

    @Override
    public ResolvedType visit(VariableDeclarator node, Boolean aBoolean) {
        throw new UnsupportedOperationException(node.getClass().getCanonicalName());
    }

    @Override
    public ResolvedType visit(ConstructorDeclaration node, Boolean aBoolean) {
        throw new UnsupportedOperationException(node.getClass().getCanonicalName());
    }

    @Override
    public ResolvedType visit(MethodDeclaration node, Boolean aBoolean) {
        throw new UnsupportedOperationException(node.getClass().getCanonicalName());
    }

    @Override
    public ResolvedType visit(Parameter node, Boolean aBoolean) {
        throw new UnsupportedOperationException(node.getClass().getCanonicalName());
    }

    @Override
    public ResolvedType visit(InitializerDeclaration node, Boolean aBoolean) {
        throw new UnsupportedOperationException(node.getClass().getCanonicalName());
    }

    @Override
    public ResolvedType visit(TraditionalJavadocComment node, Boolean aBoolean) {
        throw new UnsupportedOperationException(node.getClass().getCanonicalName());
    }

    @Override
    public ResolvedType visit(ClassOrInterfaceType node, Boolean aBoolean) {
        throw new UnsupportedOperationException(node.getClass().getCanonicalName());
    }

    @Override
    public ResolvedType visit(PrimitiveType node, Boolean aBoolean) {
        throw new UnsupportedOperationException(node.getClass().getCanonicalName());
    }

    @Override
    public ResolvedType visit(ArrayType node, Boolean aBoolean) {
        throw new UnsupportedOperationException(node.getClass().getCanonicalName());
    }

    @Override
    public ResolvedType visit(ArrayCreationLevel node, Boolean aBoolean) {
        throw new UnsupportedOperationException(node.getClass().getCanonicalName());
    }

    @Override
    public ResolvedType visit(IntersectionType node, Boolean aBoolean) {
        throw new UnsupportedOperationException(node.getClass().getCanonicalName());
    }

    @Override
    public ResolvedType visit(UnionType node, Boolean aBoolean) {
        throw new UnsupportedOperationException(node.getClass().getCanonicalName());
    }

    @Override
    public ResolvedType visit(VoidType node, Boolean aBoolean) {
        throw new UnsupportedOperationException(node.getClass().getCanonicalName());
    }

    @Override
    public ResolvedType visit(WildcardType node, Boolean aBoolean) {
        throw new UnsupportedOperationException(node.getClass().getCanonicalName());
    }

    @Override
    public ResolvedType visit(UnknownType node, Boolean aBoolean) {
        throw new UnsupportedOperationException(node.getClass().getCanonicalName());
    }

    @Override
    public ResolvedType visit(ArrayAccessExpr node, Boolean aBoolean) {
        throw new UnsupportedOperationException(node.getClass().getCanonicalName());
    }

    @Override
    public ResolvedType visit(ArrayCreationExpr node, Boolean aBoolean) {
        throw new UnsupportedOperationException(node.getClass().getCanonicalName());
    }

    @Override
    public ResolvedType visit(ArrayInitializerExpr node, Boolean aBoolean) {
        throw new UnsupportedOperationException(node.getClass().getCanonicalName());
    }

    @Override
    public ResolvedType visit(AssignExpr node, Boolean aBoolean) {
        throw new UnsupportedOperationException(node.getClass().getCanonicalName());
    }

    @Override
    public ResolvedType visit(BinaryExpr node, Boolean aBoolean) {
        throw new UnsupportedOperationException(node.getClass().getCanonicalName());
    }

    @Override
    public ResolvedType visit(CastExpr node, Boolean aBoolean) {
        throw new UnsupportedOperationException(node.getClass().getCanonicalName());
    }

    @Override
    public ResolvedType visit(ClassExpr node, Boolean aBoolean) {
        throw new UnsupportedOperationException(node.getClass().getCanonicalName());
    }

    @Override
    public ResolvedType visit(ConditionalExpr node, Boolean aBoolean) {
        throw new UnsupportedOperationException(node.getClass().getCanonicalName());
    }

    @Override
    public ResolvedType visit(EnclosedExpr node, Boolean aBoolean) {
        throw new UnsupportedOperationException(node.getClass().getCanonicalName());
    }

    @Override
    public ResolvedType visit(FieldAccessExpr node, Boolean aBoolean) {
        throw new UnsupportedOperationException(node.getClass().getCanonicalName());
    }

    @Override
    public ResolvedType visit(InstanceOfExpr node, Boolean aBoolean) {
        throw new UnsupportedOperationException(node.getClass().getCanonicalName());
    }

    @Override
    public ResolvedType visit(TypePatternExpr node, Boolean aBoolean) {
        throw new UnsupportedOperationException(node.getClass().getCanonicalName());
    }

    @Override
    public ResolvedType visit(RecordPatternExpr node, Boolean aBoolean) {
        throw new UnsupportedOperationException(node.getClass().getCanonicalName());
    }

    @Override
    public ResolvedType visit(JmlQuantifiedExpr n, Boolean arg) {
        throw new UnsupportedOperationException(n.getClass().getCanonicalName());
    }

    @Override
    public ResolvedType visit(JmlQuantifiedVariable n, Boolean arg) {
        throw new UnsupportedOperationException(n.getClass().getCanonicalName());
    }

    @Override
    public ResolvedType visit(JmlMergePointStmt n, Boolean arg) {
        throw new UnsupportedOperationException(n.getClass().getCanonicalName());
    }

    @Override
    public ResolvedType visit(JmlProofCmdStmt n, Boolean arg) {
        throw new UnsupportedOperationException(n.getClass().getCanonicalName());
    }

    @Override
    public ResolvedType visit(JmlProofArg n, Boolean arg) {
        throw new UnsupportedOperationException(n.getClass().getCanonicalName());
    }

    @Override
    public ResolvedType visit(JmlProofCaseStmt n, Boolean arg) {
        throw new UnsupportedOperationException(n.getClass().getCanonicalName());
    }

    @Override
    public ResolvedType visit(JmlLabeledClause n, Boolean arg) {
        throw new UnsupportedOperationException(n.getClass().getCanonicalName());
    }

    @Override
    public ResolvedType visit(JmlExpressionStmt n, Boolean arg) {
        throw new UnsupportedOperationException(n.getClass().getCanonicalName());
    }

    @Override
    public ResolvedType visit(JmlLabelExpr n, Boolean arg) {
        throw new UnsupportedOperationException(n.getClass().getCanonicalName());
    }

    @Override
    public ResolvedType visit(JmlLetExpr n, Boolean arg) {
        throw new UnsupportedOperationException(n.getClass().getCanonicalName());
    }

    @Override
    public ResolvedType visit(JmlMultiCompareExpr n, Boolean arg) {
        throw new UnsupportedOperationException(n.getClass().getCanonicalName());
    }

    @Override
    public ResolvedType visit(JmlSimpleExprClause n, Boolean arg) {
        throw new UnsupportedOperationException(n.getClass().getCanonicalName());
    }

    @Override
    public ResolvedType visit(JmlSignalsClause n, Boolean arg) {
        throw new UnsupportedOperationException(n.getClass().getCanonicalName());
    }

    @Override
    public ResolvedType visit(JmlSignalsOnlyClause n, Boolean arg) {
        throw new UnsupportedOperationException(n.getClass().getCanonicalName());
    }

    @Override
    public ResolvedType visit(JmlUnreachableStmt n, Boolean arg) {
        throw new UnsupportedOperationException(n.getClass().getCanonicalName());
    }

    @Override
    public ResolvedType visit(JmlCallableClause n, Boolean arg) {
        throw new UnsupportedOperationException(n.getClass().getCanonicalName());
    }

    @Override
    public ResolvedType visit(JmlForallClause n, Boolean arg) {
        throw new UnsupportedOperationException(n.getClass().getCanonicalName());
    }

    @Override
    public ResolvedType visit(JmlRefiningStmt n, Boolean arg) {
        throw new UnsupportedOperationException(n.getClass().getCanonicalName());
    }

    @Override
    public ResolvedType visit(JmlConditionalClause n, Boolean arg) {
        throw new UnsupportedOperationException(n.getClass().getCanonicalName());
    }

    @Override
    public ResolvedType visit(JmlClassExprDeclaration n, Boolean arg) {
        throw new UnsupportedOperationException(n.getClass().getCanonicalName());
    }

    @Override
    public ResolvedType visit(JmlLemmaDeclaration n, Boolean arg) {
        throw new UnsupportedOperationException(n.getClass().getCanonicalName());
    }

    @Override
    public ResolvedType visit(JmlClassAccessibleDeclaration n, Boolean arg) {
        throw new UnsupportedOperationException(n.getClass().getCanonicalName());
    }

    @Override
    public ResolvedType visit(JmlRepresentsDeclaration n, Boolean arg) {
        throw new UnsupportedOperationException(n.getClass().getCanonicalName());
    }

    @Override
    public ResolvedType visit(JmlContract n, Boolean arg) {
        throw new UnsupportedOperationException(n.getClass().getCanonicalName());
    }

    @Override
    public ResolvedType visit(JmlSetComprehensionExpr n, Boolean arg) {
        throw new UnsupportedOperationException(n.getClass().getCanonicalName());
    }

    @Override
    public ResolvedType visit(JmlGhostStmt n, Boolean arg) {
        throw new UnsupportedOperationException(n.getClass().getCanonicalName());
    }

    @Override
    public ResolvedType visit(JmlMethodDeclaration n, Boolean arg) {
        throw new UnsupportedOperationException(n.getClass().getCanonicalName());
    }

    @Override
    public ResolvedType visit(JmlBinaryInfixExpr n, Boolean arg) {
        throw new UnsupportedOperationException(n.getClass().getCanonicalName());
    }

    @Override
    public ResolvedType visit(JmlDocDeclaration n, Boolean arg) {
        throw new UnsupportedOperationException(n.getClass().getCanonicalName());
    }

    @Override
    public ResolvedType visit(JmlDocStmt n, Boolean arg) {
        throw new UnsupportedOperationException(n.getClass().getCanonicalName());
    }

    @Override
    public ResolvedType visit(JmlDocType n, Boolean arg) {
        throw new UnsupportedOperationException(n.getClass().getCanonicalName());
    }

    @Override
    public ResolvedType visit(JmlFieldDeclaration n, Boolean arg) {
        throw new UnsupportedOperationException(n.getClass().getCanonicalName());
    }

    @Override
    public ResolvedType visit(JmlOldClause n, Boolean arg) {
        throw new UnsupportedOperationException(n.getClass().getCanonicalName());
    }

    @Override
    public ResolvedType visit(JmlTypeExpr n, Boolean arg) {
        throw new UnsupportedOperationException(n.getClass().getCanonicalName());
    }

    @Override
    public ResolvedType visit(JmlMultiExprClause n, Boolean arg) {
        throw new UnsupportedOperationException(n.getClass().getCanonicalName());
    }

    @Override
    public ResolvedType visit(JmlBeginStmt n, Boolean arg) {
        throw new UnsupportedOperationException(n.getClass().getCanonicalName());
    }

    @Override
    public ResolvedType visit(JmlEndStmt n, Boolean arg) {
        throw new UnsupportedOperationException(n.getClass().getCanonicalName());
    }

    @Override
    public ResolvedType visit(JmlLabelStmt n, Boolean arg) {
        throw new UnsupportedOperationException(n.getClass().getCanonicalName());
    }

    @Override
    public ResolvedType visit(JmlMethodSignature n, Boolean arg) {
        return null;
    }

    @Override
    public ResolvedType visit(MatchAllPatternExpr node, Boolean aBoolean) {
        throw new UnsupportedOperationException(node.getClass().getCanonicalName());
    }

    @Override
    public ResolvedType visit(KeyCcatchBreak n, Boolean arg) {
        throw new UnsupportedOperationException(n.getClass().getCanonicalName());
    }

    @Override
    public ResolvedType visit(KeyCcatchContinue n, Boolean arg) {
        throw new UnsupportedOperationException(n.getClass().getCanonicalName());
    }

    @Override
    public ResolvedType visit(KeyCcatchParameter n, Boolean arg) {
        throw new UnsupportedOperationException(n.getClass().getCanonicalName());
    }

    @Override
    public ResolvedType visit(KeyCcatchReturn n, Boolean arg) {
        throw new UnsupportedOperationException(n.getClass().getCanonicalName());
    }

    @Override
    public ResolvedType visit(KeyCatchAllStmt n, Boolean arg) {
        throw new UnsupportedOperationException(n.getClass().getCanonicalName());
    }

    @Override
    public ResolvedType visit(KeyEscapeExpression n, Boolean arg) {
        throw new UnsupportedOperationException(n.getClass().getCanonicalName());
    }

    @Override
    public ResolvedType visit(KeyExecStmt n, Boolean arg) {
        throw new UnsupportedOperationException(n.getClass().getCanonicalName());
    }

    @Override
    public ResolvedType visit(KeyExecutionContext n, Boolean arg) {
        throw new UnsupportedOperationException(n.getClass().getCanonicalName());
    }

    @Override
    public ResolvedType visit(KeyLoopScopeBlockStmt n, Boolean arg) {
        throw new UnsupportedOperationException(n.getClass().getCanonicalName());
    }

    @Override
    public ResolvedType visit(KeyMethodBodyStatement n, Boolean arg) {
        throw new UnsupportedOperationException(n.getClass().getCanonicalName());
    }

    @Override
    public ResolvedType visit(KeyMethodCallStmt n, Boolean arg) {
        throw new UnsupportedOperationException(n.getClass().getCanonicalName());
    }

    @Override
    public ResolvedType visit(KeyMethodSignature n, Boolean arg) {
        throw new UnsupportedOperationException(n.getClass().getCanonicalName());
    }

    @Override
    public ResolvedType visit(KeyTransactionStmt n, Boolean arg) {
        throw new UnsupportedOperationException(n.getClass().getCanonicalName());
    }

    @Override
    public ResolvedType visit(KeyContextStatementBlock n, Boolean arg) {
        throw new UnsupportedOperationException(n.getClass().getCanonicalName());
    }

    @Override
    public ResolvedType visit(KeyExecCtxtSV n, Boolean arg) {
        throw new UnsupportedOperationException(n.getClass().getCanonicalName());
    }

    @Override
    public ResolvedType visit(KeyExpressionSV n, Boolean arg) {
        throw new UnsupportedOperationException(n.getClass().getCanonicalName());
    }

    @Override
    public ResolvedType visit(KeyJumpLabelSV n, Boolean arg) {
        throw new UnsupportedOperationException(n.getClass().getCanonicalName());
    }

    @Override
    public ResolvedType visit(KeyMetaConstruct n, Boolean arg) {
        throw new UnsupportedOperationException(n.getClass().getCanonicalName());
    }

    @Override
    public ResolvedType visit(KeyMetaConstructType n, Boolean arg) {
        throw new UnsupportedOperationException(n.getClass().getCanonicalName());
    }

    @Override
    public ResolvedType visit(KeyMethodSignatureSV n, Boolean arg) {
        throw new UnsupportedOperationException(n.getClass().getCanonicalName());
    }

    @Override
    public ResolvedType visit(KeyPassiveExpression n, Boolean arg) {
        throw new UnsupportedOperationException(n.getClass().getCanonicalName());
    }

    @Override
    public ResolvedType visit(KeyProgramVariableSV n, Boolean arg) {
        throw new UnsupportedOperationException(n.getClass().getCanonicalName());
    }

    @Override
    public ResolvedType visit(KeyStatementSV n, Boolean arg) {
        throw new UnsupportedOperationException(n.getClass().getCanonicalName());
    }

    @Override
    public ResolvedType visit(KeyTypeSV n, Boolean arg) {
        throw new UnsupportedOperationException(n.getClass().getCanonicalName());
    }

    @Override
    public ResolvedType visit(KeyCcatchSV n, Boolean arg) {
        throw new UnsupportedOperationException(n.getClass().getCanonicalName());
    }

    @Override
    public ResolvedType visit(KeyExecutionContextSV n, Boolean arg) {
        throw new UnsupportedOperationException(n.getClass().getCanonicalName());
    }

    @Override
    public ResolvedType visit(JmlDoc n, Boolean arg) {
        throw new UnsupportedOperationException(n.getClass().getCanonicalName());
    }

    @Override
    public ResolvedType visit(KeyMarkerStatement n, Boolean arg) {
        throw new UnsupportedOperationException(n.getClass().getCanonicalName());
    }

    @Override
    public ResolvedType visit(JmlInfFlowClause n, Boolean arg) {
        throw new UnsupportedOperationException(n.getClass().getCanonicalName());
    }

    @Override
    public ResolvedType visit(JmlProofObtainStmt n, Boolean arg) {
        throw new UnsupportedOperationException(n.getClass().getCanonicalName());
    }

    @Override
    public ResolvedType visit(JmlBodyClauseKind n, Boolean arg) {
        throw new UnsupportedOperationException(n.getClass().getCanonicalName());
    }

    @Override
    public ResolvedType visit(JmlClauseKind n, Boolean arg) {
        throw new UnsupportedOperationException(n.getClass().getCanonicalName());
    }

    @Override
    public ResolvedType visit(JmlContractBehavior n, Boolean arg) {
        throw new UnsupportedOperationException(n.getClass().getCanonicalName());
    }

    @Override
    public ResolvedType visit(StringLiteralExpr node, Boolean aBoolean) {
        throw new UnsupportedOperationException(node.getClass().getCanonicalName());
    }

    @Override
    public ResolvedType visit(IntegerLiteralExpr node, Boolean aBoolean) {
        throw new UnsupportedOperationException(node.getClass().getCanonicalName());
    }

    @Override
    public ResolvedType visit(LongLiteralExpr node, Boolean aBoolean) {
        throw new UnsupportedOperationException(node.getClass().getCanonicalName());
    }

    @Override
    public ResolvedType visit(CharLiteralExpr node, Boolean aBoolean) {
        throw new UnsupportedOperationException(node.getClass().getCanonicalName());
    }

    @Override
    public ResolvedType visit(DoubleLiteralExpr node, Boolean aBoolean) {
        throw new UnsupportedOperationException(node.getClass().getCanonicalName());
    }

    @Override
    public ResolvedType visit(BooleanLiteralExpr node, Boolean aBoolean) {
        throw new UnsupportedOperationException(node.getClass().getCanonicalName());
    }

    @Override
    public ResolvedType visit(NullLiteralExpr node, Boolean aBoolean) {
        throw new UnsupportedOperationException(node.getClass().getCanonicalName());
    }

    @Override
    public ResolvedType visit(MethodCallExpr node, Boolean aBoolean) {
        throw new UnsupportedOperationException(node.getClass().getCanonicalName());
    }

    @Override
    public ResolvedType visit(NameExpr node, Boolean aBoolean) {
        throw new UnsupportedOperationException(node.getClass().getCanonicalName());
    }

    @Override
    public ResolvedType visit(ObjectCreationExpr node, Boolean aBoolean) {
        throw new UnsupportedOperationException(node.getClass().getCanonicalName());
    }

    @Override
    public ResolvedType visit(ThisExpr node, Boolean aBoolean) {
        throw new UnsupportedOperationException(node.getClass().getCanonicalName());
    }

    @Override
    public ResolvedType visit(SuperExpr node, Boolean aBoolean) {
        throw new UnsupportedOperationException(node.getClass().getCanonicalName());
    }

    @Override
    public ResolvedType visit(UnaryExpr node, Boolean aBoolean) {
        throw new UnsupportedOperationException(node.getClass().getCanonicalName());
    }

    @Override
    public ResolvedType visit(VariableDeclarationExpr node, Boolean aBoolean) {
        throw new UnsupportedOperationException(node.getClass().getCanonicalName());
    }

    @Override
    public ResolvedType visit(MarkerAnnotationExpr node, Boolean aBoolean) {
        throw new UnsupportedOperationException(node.getClass().getCanonicalName());
    }

    @Override
    public ResolvedType visit(SingleMemberAnnotationExpr node, Boolean aBoolean) {
        throw new UnsupportedOperationException(node.getClass().getCanonicalName());
    }

    @Override
    public ResolvedType visit(NormalAnnotationExpr node, Boolean aBoolean) {
        throw new UnsupportedOperationException(node.getClass().getCanonicalName());
    }

    @Override
    public ResolvedType visit(MemberValuePair node, Boolean aBoolean) {
        throw new UnsupportedOperationException(node.getClass().getCanonicalName());
    }

    @Override
    public ResolvedType visit(ExplicitConstructorInvocationStmt node, Boolean aBoolean) {
        throw new UnsupportedOperationException(node.getClass().getCanonicalName());
    }

    @Override
    public ResolvedType visit(LocalClassDeclarationStmt node, Boolean aBoolean) {
        throw new UnsupportedOperationException(node.getClass().getCanonicalName());
    }

    @Override
    public ResolvedType visit(LocalEnumDeclarationStmt node, Boolean aBoolean) {
        throw new UnsupportedOperationException(node.getClass().getCanonicalName());
    }

    @Override
    public ResolvedType visit(LocalRecordDeclarationStmt node, Boolean aBoolean) {
        throw new UnsupportedOperationException(node.getClass().getCanonicalName());
    }

    @Override
    public ResolvedType visit(AssertStmt node, Boolean aBoolean) {
        throw new UnsupportedOperationException(node.getClass().getCanonicalName());
    }

    @Override
    public ResolvedType visit(BlockStmt node, Boolean aBoolean) {
        throw new UnsupportedOperationException(node.getClass().getCanonicalName());
    }

    @Override
    public ResolvedType visit(LabeledStmt node, Boolean aBoolean) {
        throw new UnsupportedOperationException(node.getClass().getCanonicalName());
    }

    @Override
    public ResolvedType visit(EmptyStmt node, Boolean aBoolean) {
        throw new UnsupportedOperationException(node.getClass().getCanonicalName());
    }

    @Override
    public ResolvedType visit(ExpressionStmt node, Boolean aBoolean) {
        throw new UnsupportedOperationException(node.getClass().getCanonicalName());
    }

    @Override
    public ResolvedType visit(SwitchStmt node, Boolean aBoolean) {
        throw new UnsupportedOperationException(node.getClass().getCanonicalName());
    }

    @Override
    public ResolvedType visit(SwitchEntry node, Boolean aBoolean) {
        throw new UnsupportedOperationException(node.getClass().getCanonicalName());
    }

    @Override
    public ResolvedType visit(BreakStmt node, Boolean aBoolean) {
        throw new UnsupportedOperationException(node.getClass().getCanonicalName());
    }

    @Override
    public ResolvedType visit(ReturnStmt node, Boolean aBoolean) {
        throw new UnsupportedOperationException(node.getClass().getCanonicalName());
    }

    @Override
    public ResolvedType visit(IfStmt node, Boolean aBoolean) {
        throw new UnsupportedOperationException(node.getClass().getCanonicalName());
    }

    @Override
    public ResolvedType visit(WhileStmt node, Boolean aBoolean) {
        throw new UnsupportedOperationException(node.getClass().getCanonicalName());
    }

    @Override
    public ResolvedType visit(ContinueStmt node, Boolean aBoolean) {
        throw new UnsupportedOperationException(node.getClass().getCanonicalName());
    }

    @Override
    public ResolvedType visit(DoStmt node, Boolean aBoolean) {
        throw new UnsupportedOperationException(node.getClass().getCanonicalName());
    }

    @Override
    public ResolvedType visit(ForEachStmt node, Boolean aBoolean) {
        throw new UnsupportedOperationException(node.getClass().getCanonicalName());
    }

    @Override
    public ResolvedType visit(ForStmt node, Boolean aBoolean) {
        throw new UnsupportedOperationException(node.getClass().getCanonicalName());
    }

    @Override
    public ResolvedType visit(ThrowStmt node, Boolean aBoolean) {
        throw new UnsupportedOperationException(node.getClass().getCanonicalName());
    }

    @Override
    public ResolvedType visit(SynchronizedStmt node, Boolean aBoolean) {
        throw new UnsupportedOperationException(node.getClass().getCanonicalName());
    }

    @Override
    public ResolvedType visit(TryStmt node, Boolean aBoolean) {
        throw new UnsupportedOperationException(node.getClass().getCanonicalName());
    }

    @Override
    public ResolvedType visit(CatchClause node, Boolean aBoolean) {
        throw new UnsupportedOperationException(node.getClass().getCanonicalName());
    }

    @Override
    public ResolvedType visit(LambdaExpr node, Boolean aBoolean) {
        throw new UnsupportedOperationException(node.getClass().getCanonicalName());
    }

    @Override
    public ResolvedType visit(MethodReferenceExpr node, Boolean aBoolean) {
        throw new UnsupportedOperationException(node.getClass().getCanonicalName());
    }

    @Override
    public ResolvedType visit(TypeExpr node, Boolean aBoolean) {
        throw new UnsupportedOperationException(node.getClass().getCanonicalName());
    }

    @Override
    public ResolvedType visit(NodeList node, Boolean aBoolean) {
        throw new UnsupportedOperationException(node.getClass().getCanonicalName());
    }

    @Override
    public ResolvedType visit(Name node, Boolean aBoolean) {
        throw new UnsupportedOperationException(node.getClass().getCanonicalName());
    }

    @Override
    public ResolvedType visit(SimpleName node, Boolean aBoolean) {
        throw new UnsupportedOperationException(node.getClass().getCanonicalName());
    }

    @Override
    public ResolvedType visit(ImportDeclaration node, Boolean aBoolean) {
        throw new UnsupportedOperationException(node.getClass().getCanonicalName());
    }

    @Override
    public ResolvedType visit(ModuleDeclaration node, Boolean arg) {
        throw new UnsupportedOperationException(node.getClass().getCanonicalName());
    }

    @Override
    public ResolvedType visit(ModuleRequiresDirective node, Boolean arg) {
        throw new UnsupportedOperationException(node.getClass().getCanonicalName());
    }

    @Override
    public ResolvedType visit(ModuleExportsDirective node, Boolean arg) {
        throw new UnsupportedOperationException(node.getClass().getCanonicalName());
    }

    @Override
    public ResolvedType visit(ModuleProvidesDirective node, Boolean arg) {
        throw new UnsupportedOperationException(node.getClass().getCanonicalName());
    }

    @Override
    public ResolvedType visit(ModuleUsesDirective node, Boolean arg) {
        throw new UnsupportedOperationException(node.getClass().getCanonicalName());
    }

    @Override
    public ResolvedType visit(ModuleOpensDirective node, Boolean arg) {
        throw new UnsupportedOperationException(node.getClass().getCanonicalName());
    }

    @Override
    public ResolvedType visit(UnparsableStmt node, Boolean arg) {
        throw new UnsupportedOperationException(node.getClass().getCanonicalName());
    }

    @Override
    public ResolvedType visit(ReceiverParameter node, Boolean arg) {
        throw new UnsupportedOperationException(node.getClass().getCanonicalName());
    }

    @Override
    public ResolvedType visit(VarType node, Boolean arg) {
        throw new UnsupportedOperationException(node.getClass().getCanonicalName());
    }

    @Override
    public ResolvedType visit(Modifier node, Boolean arg) {
        throw new UnsupportedOperationException(node.getClass().getCanonicalName());
    }

    @Override
    public ResolvedType visit(SwitchExpr node, Boolean arg) {
        throw new UnsupportedOperationException(node.getClass().getCanonicalName());
    }

    @Override
    public ResolvedType visit(YieldStmt node, Boolean arg) {
        throw new UnsupportedOperationException(node.getClass().getCanonicalName());
    }

    @Override
    public ResolvedType visit(TextBlockLiteralExpr node, Boolean arg) {
        throw new UnsupportedOperationException(node.getClass().getCanonicalName());
    }

    @Override
    public ResolvedType visit(RecordDeclaration node, Boolean arg) {
        throw new UnsupportedOperationException(node.getClass().getCanonicalName());
    }

    @Override
    public ResolvedType visit(CompactConstructorDeclaration node, Boolean aBoolean) {
        throw new UnsupportedOperationException(node.getClass().getCanonicalName());
    }

    @Override
    public ResolvedType visit(JmlDatatypeDeclaration node, Boolean aBoolean) {
        throw new UnsupportedOperationException(node.getClass().getCanonicalName());
    }

    @Override
    public ResolvedType visit(JmlDatatypeConstructor node, Boolean aBoolean) {
        throw new UnsupportedOperationException(node.getClass().getCanonicalName());
    }

    @Override
    public ResolvedType visit(JmlDatatypeFunction node, Boolean aBoolean) {
        throw new UnsupportedOperationException(node.getClass().getCanonicalName());
    }

    @Override
    public ResolvedType visit(JmlDatatypeFunctionClause node, Boolean aBoolean) {
        throw new UnsupportedOperationException(node.getClass().getCanonicalName());
    }

    @Override
    public ResolvedType visit(JmlMatchExpr node, Boolean aBoolean) {
        throw new UnsupportedOperationException(node.getClass().getCanonicalName());
    }

    @Override
    public ResolvedType visit(JmlMatchArm node, Boolean aBoolean) {
        throw new UnsupportedOperationException(node.getClass().getCanonicalName());
    }

    @Override
    public ResolvedType visit(JmlConstructorPattern node, Boolean aBoolean) {
        throw new UnsupportedOperationException(node.getClass().getCanonicalName());
    }

    @Override
    public ResolvedType visit(JmlVariablePattern node, Boolean aBoolean) {
        throw new UnsupportedOperationException(node.getClass().getCanonicalName());
    }

    @Override
    public ResolvedType visit(JmlWildcardPattern node, Boolean aBoolean) {
        throw new UnsupportedOperationException(node.getClass().getCanonicalName());
    }
}
