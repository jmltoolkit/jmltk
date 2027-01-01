/* This file is part of jmltoolkit project - https://github.com/jmltoolkit
 * jmltk is licensed under the Lesser GNU General Public License Version 2 and Apache License
 * SPDX-License-Identifier: LGPL-3.0-or-later Apache-2.0
 */
package com.github.javaparser.symbolsolver.javaparsermodel;

import com.github.javaparser.ast.DataKey;
import com.github.javaparser.ast.Node;
import com.github.javaparser.ast.NodeList;
import com.github.javaparser.ast.body.BodyDeclaration;
import com.github.javaparser.ast.expr.Expression;
import com.github.javaparser.ast.expr.LambdaExpr;
import com.github.javaparser.ast.expr.SimpleName;
import com.github.javaparser.ast.jml.doc.JmlDocStmt;
import com.github.javaparser.ast.jml.stmt.JmlRefiningStmt;
import com.github.javaparser.ast.jml.stmt.JmlStatement;
import com.github.javaparser.ast.nodeTypes.NodeWithBody;
import com.github.javaparser.ast.stmt.*;
import com.github.javaparser.ast.visitor.GenericVisitorWithDefaults;
import com.github.javaparser.resolution.TypeSolver;
import com.github.javaparser.resolution.UnsolvedSymbolException;
import com.github.javaparser.resolution.types.ResolvedReferenceType;
import com.github.javaparser.resolution.types.ResolvedType;

import java.util.List;
import java.util.Optional;

import static com.github.javaparser.resolution.Navigator.demandParentNode;

/**
 * When deciding into which scope pattern variables should be introduced, it is sometimes necessary to determine whether
 * a statement can complete normally {@see https://docs.oracle.com/javase/specs/jls/se22/html/jls-14.html#jls-14.22}.
 * The JLS specifies that a statement can complete normally only if it is reachable and specifies rules for what it
 * means for a statement to be reachable, but that part can be ignored in JavaParser since having unreachable code
 * results in a compilation error and is thus not supported. This means that all of the rules are implemented with the
 * assumption that provided nodes are reachable.
 *
 * An example of where this is needed is for the following rule regarding pattern variables introduced by if-statements.
 * 6.3.2.2. if Statements {@see https://docs.oracle.com/javase/specs/jls/se22/html/jls-6.html#jls-6.3.2.2}:
 *   The following rules apply to a statement if (e) S (§14.9.1):
 *     A pattern variable is introduced by if (e) S iff (i) it is introduced by e when false and (ii) S cannot complete
 *     normally.
 *
 * This means that in this example:
 * {@code
 *   if (!(x instanceof Foo f)) {
 *       return;
 *   }
 *   System.out.println(f);
 * }
 * f will be in scope for the println call since the block making up the then-block of the if statement (S in the rule
 * above) cannot complete normally (since the last statement, return, cannot complete normally).
 * But, in this example:
 * {@code
 *   if (!(x instanceof Foo f)) { }
 * }
 * f is not introduced by the if statement since the empty then-block can complete normally.
 */
public class NormalCompletionVisitor extends GenericVisitorWithDefaults<Boolean, Void> {

    private static String[] nonEnhancedSwitchTypes = new String[] {
        "java.lang.Byte", "java.lang.Character", "java.lang.Integer", "java.lang.Short", "java.lang.String"
    };

    private static final DataKey<Optional<Object>> CONSTANT_VALUE = new DataKey<Optional<Object>>() {};

    private final TypeSolver typeSolver;

    private final boolean undetermined;

    /**
     * @param undetermined the answer to the question whether the condition of a loop is a constant expression with value
     *     true, and to the question whether a switch statement is enhanced, if the answer cannot be determined. A
     *     statement that can complete normally with the answer true can complete normally with any answer. A statement
     *     that cannot complete normally with the answer false cannot complete normally with any answer.
     */
    public NormalCompletionVisitor(TypeSolver typeSolver, boolean undetermined) {
        this.typeSolver = typeSolver;
        this.undetermined = undetermined;
    }

    @Override
    public Boolean defaultAction(Node n, Void unused) {
        return true;
    }

    /**
     * A break statement cannot complete normally.
     */
    @Override
    public Boolean visit(BreakStmt breakStmt, Void unused) {
        return false;
    }

    /**
     * A continue statement cannot complete normally.
     */
    @Override
    public Boolean visit(ContinueStmt continueStmt, Void unused) {
        return false;
    }

    /**
     * A return statement cannot complete normally.
     */
    @Override
    public Boolean visit(ReturnStmt returnStmt, Void unused) {
        return false;
    }

    /**
     * A throw statement cannot complete normally.
     */
    @Override
    public Boolean visit(ThrowStmt throwStmt, Void unused) {
        return false;
    }

    /**
     * A yield statement cannot complete normally.
     */
    @Override
    public Boolean visit(YieldStmt yieldStmt, Void unused) {
        return false;
    }

    /**
     * An empty block that is not a switch block can complete normally iff it is reachable.
     *
     * A non-empty block that is not a switch block can complete normally iff the last statement in it can complete
     * normally (we assume the last statement is reachable. If it weren't, the code wouldn't compile and
     * would therefore be unsupported).
     *
     * The first statement in a non-empty block that is not a switch block is reachable iff the block is reachable.
     *
     * Every other statement S in a non-empty block that is not a switch block is reachable iff the statement preceding
     * S can complete normally.
     */
    @Override
    public Boolean visit(BlockStmt block, Void unused) {
        return canCompleteNormally(block.getStatements());
    }

    /**
     * The Java statements between the JML markers begin and end belong to the surrounding block (JML reference manual,
     * 11.12).
     */
    @Override
    public Boolean visit(JmlRefiningStmt refiningStmt, Void unused) {
        return canCompleteNormally(refiningStmt.getStatements());
    }

    /**
     * Checks the last Java statement, because a JML annotation can follow it. Every Java statement in front of it can
     * complete normally, since it would be unreachable otherwise.
     */
    private boolean canCompleteNormally(List<Statement> statements) {
        return statements.reversed().stream()
                .filter(NormalCompletionVisitor::isJavaStatement)
                .findFirst()
                .map(statement -> statement.accept(this, null))
                .orElse(true);
    }

    /**
     * Checks whether a statement is a Java statement or contains one between the JML markers begin and end. An
     * annotation is a {@link JmlStatement}, or a {@link JmlDocStmt} if the parser does not process JML.
     */
    private static boolean isJavaStatement(Statement statement) {
        return statement instanceof JmlRefiningStmt refiningStmt
                ? refiningStmt.getStatements().stream().anyMatch(NormalCompletionVisitor::isJavaStatement)
                : !(statement instanceof JmlStatement || statement instanceof JmlDocStmt);
    }

    /**
     * A labeled statement can complete normally if at least one of the following is true:
     * - The contained statement can complete normally.
     * - There is a reachable break statement that exits the labeled statement.
     */
    @Override
    public Boolean visit(LabeledStmt labeledStmt, Void unused) {
        return labeledStmt.getStatement().accept(this, unused) || containsExitingBreak(labeledStmt);
    }

    /**
     * An if-then statement can complete normally iff it is reachable.
     *
     * An if-then-else statement can complete normally iff the then-statement can complete normally or the
     * else-statement can complete normally.
     */
    @Override
    public Boolean visit(IfStmt ifStmt, Void unused) {
        if (!ifStmt.getElseStmt().isPresent()) {
            return true;
        }

        return ifStmt.getThenStmt().accept(this, unused)
                || ifStmt.getElseStmt().get().accept(this, unused);
    }

    /**
     * A while statement can complete normally iff at least one of the following is true:
     * - The while statement is reachable and the condition expression is not a constant expression with value true.
     * - There is a reachable break statement that exits the while statement.
     */
    @Override
    public Boolean visit(WhileStmt whileStmt, Void unused) {
        return !isConstantTrue(whileStmt.getCondition()) || containsExitingBreak(whileStmt);
    }

    /**
     * A do statement can complete normally iff at least one of the following is true:
     * - The contained statement can complete normally and the condition expression is not a constant expression
     *   with value true.
     * - The do statement contains a reachable continue statement with no label, and the do statement is the innermost
     *   while, do, or for statement that contains that continue statement, and the continue statement continues that do
     *   statement, and the condition expression is not a constant expression with value true.
     * - The do statement contains a reachable continue statement with label L, and the do statement has label L, and
     *   the continue statement continues that do statement, and the condition expression is not a constant expression
     *   with value true.
     * - There is a reachable break statement that exits the do statement.
     */
    @Override
    public Boolean visit(DoStmt doStmt, Void unused) {
        return containsExitingBreak(doStmt)
                || (!isConstantTrue(doStmt.getCondition())
                        && (doStmt.getBody().accept(this, unused) || containsContinue(doStmt)));
    }

    /**
     * A basic for statement can complete normally iff at least one of the following is true:
     * - The for statement is reachable, there is a condition expression, and the condition expression is not a constant
     *   expression with value true.
     * - There is a reachable break statement that exits the for statement.
     */
    @Override
    public Boolean visit(ForStmt forStmt, Void unused) {
        return (forStmt.getCompare().isPresent()
                        && !isConstantTrue(forStmt.getCompare().get()))
                || containsExitingBreak(forStmt);
    }

    /**
     * Checks whether a condition is a constant expression with value true. The value is stored at the condition. A name
     * in the condition can be the name of a pattern variable of the statements in front of it. Without the stored value,
     * the number of evaluations doubles with every such statement.
     */
    private boolean isConstantTrue(Expression condition) {
        if (!condition.containsData(CONSTANT_VALUE)) {
            condition.setData(
                    CONSTANT_VALUE,
                    Optional.ofNullable(condition.accept(new ConstantExpressionVisitor(typeSolver), null)));
        }
        Object value = condition.getData(CONSTANT_VALUE).orElse(false);
        return value == ConstantExpressionVisitor.UNKNOWN ? undetermined : value.equals(true);
    }

    /**
     * A synchronized statement can complete normally iff the contained statement can complete normally.
     */
    @Override
    public Boolean visit(SynchronizedStmt synchronizedStmt, Void unused) {
        return synchronizedStmt.getBody().accept(this, unused);
    }

    /**
     * A try statement can complete normally iff both of the following are true:
     * - The try block can complete normally or any catch block can complete normally.
     * - If the try statement has a finally block, then the finally block can complete normally.
     */
    @Override
    public Boolean visit(TryStmt tryStmt, Void unused) {
        if (tryStmt.getFinallyBlock().isPresent() && !(tryStmt.getFinallyBlock().get()).accept(this, unused)) {
            return false;
        }

        if (tryStmt.getTryBlock().accept(this, unused)) {
            return true;
        }

        return tryStmt.getCatchClauses().stream()
                .anyMatch(catchClause -> catchClause.getBody().accept(this, unused));
    }

    /**
     * A switch statement whose switch block is empty, or contains only switch labels, can complete normally.
     *
     * A switch statement whose switch block consists of switch labeled statement groups can complete normally iff at
     *   least one of the following is true:
     * - The last statement in the switch block can complete normally.
     * - There is at least one switch label after the last switch block statement group.
     * - There is a reachable break statement that exits the switch statement.
     * - The switch statement is not enhanced and its switch block does not contain a default label.
     *
     * A switch statement whose switch block consists of switch rules can complete normally iff at least one of the
     *   following is true:
     * - One of the switch rules introduces a switch rule expression (which is necessarily a statement expression).
     * - One of the switch rules introduces a switch rule block that can complete normally.
     * - One of the switch rules introduces a switch rule block that contains a reachable break statement which exits
     *   the switch statement.
     * - The switch statement is not enhanced and its switch block does not contain a default label.
     */
    @Override
    public Boolean visit(SwitchStmt switchStmt, Void unused) {
        // TODO
        NodeList<SwitchEntry> entries = switchStmt.getEntries();

        if (entries.isEmpty()) {
            return true;
        }

        if (entries.get(0).getType().equals(SwitchEntry.Type.STATEMENT_GROUP)) {
            // In this case, the switch stmt is a classic switch, so check:
            // - The last statement in the switch block can complete normally.
            // - There is at least one switch label after the last switch block statement group.
            if (canCompleteNormally(entries.getOLast().get().getStatements())) {
                return true;
            }
        } else if (entries.stream().anyMatch(entry -> switchRuleCompletesNormally(entry, unused))) {
            return true;
        }

        if (containsExitingBreak(switchStmt)) {
            return true;
        }

        if (!entries.stream().anyMatch(entry -> entry.isDefault()) && !isEnhanced(switchStmt)) {
            return true;
        }

        return false;
    }

    /**
     * A switch statement whose switch block consists of switch rules can complete normally iff at least one of the
     *   following is true:
     * - One of the switch rules introduces a switch rule expression (which is necessarily a statement
     *   expression).
     * - One of the switch rules introduces a switch rule block that can complete normally.
     */
    private boolean switchRuleCompletesNormally(SwitchEntry switchEntry, Void unused) {
        if (switchEntry.getType().equals(SwitchEntry.Type.EXPRESSION)) {
            return true;
        }

        if (switchEntry.getStatements().getOLast().isPresent()
                && switchEntry.getStatements().getOLast().get().accept(this, unused)) {
            return true;
        }

        return false;
    }

    /**
     * @param statement should be one of: SwitchStatement, WhileStatement, DoStatement, ForStatement, LabeledStatement
     * @return true if a break corresponding to the statement is found; false otherwise
     */
    public static boolean containsCorrespondingBreak(Statement statement) {
        return statement
                .findFirst(BreakStmt.class, breakStmt -> getBreakTarget(breakStmt) == statement)
                .isPresent();
    }

    /**
     * Checks whether a statement contains a break statement that exits it (JLS 14.22).
     */
    private boolean containsExitingBreak(Statement statement) {
        return statement
                .findFirst(
                        BreakStmt.class,
                        breakStmt -> getBreakTarget(breakStmt) == statement && transfersControl(breakStmt, statement))
                .isPresent();
    }

    /**
     * Checks whether a do statement contains a continue statement that continues it (JLS 14.22).
     */
    private boolean containsContinue(DoStmt doStmt) {
        return doStmt.findFirst(
                        ContinueStmt.class,
                        continueStmt ->
                                getContinueTarget(continueStmt) == doStmt && transfersControl(continueStmt, doStmt))
                .isPresent();
    }

    /**
     * A break or continue statement in a try block or a catch clause transfers control to its target only if the finally
     * clause can complete normally (JLS 14.15, 14.16).
     */
    private boolean transfersControl(Statement jump, Statement target) {
        return target.findAll(TryStmt.class, jump::isDescendantOf).stream()
                .flatMap(tryStmt -> tryStmt.getFinallyBlock().stream())
                .allMatch(finallyBlock -> jump.isDescendantOf(finallyBlock) || finallyBlock.accept(this, null));
    }

    /**
     * The target of a break statement is the enclosing labeled statement with its label. Without a label it is the
     * innermost enclosing switch, while, do, or for statement (JLS 14.15).
     */
    private static Statement getBreakTarget(BreakStmt breakStmt) {
        Statement target = breakStmt
                .findAncestor(
                        ancestor -> breakStmt.getLabel().isPresent()
                                ? hasLabel(ancestor, breakStmt.getLabel().get())
                                : ancestor.isSwitchStmt() || ancestor instanceof NodeWithBody,
                        Statement.class)
                .orElse(null);
        return target != null && crossesBoundary(breakStmt, target) ? null : target;
    }

    /**
     * The target of a continue statement is the enclosing while, do, or for statement with its label. Without a label it
     * is the innermost enclosing one (JLS 14.16).
     */
    private static Statement getContinueTarget(ContinueStmt continueStmt) {
        Statement target = continueStmt
                .findAncestor(
                        ancestor -> ancestor instanceof NodeWithBody
                                && (!continueStmt.getLabel().isPresent()
                                        || hasLabel(
                                                demandParentNode(ancestor),
                                                continueStmt.getLabel().get())),
                        Statement.class)
                .orElse(null);
        return target != null && crossesBoundary(continueStmt, target) ? null : target;
    }

    /**
     * A break or continue cannot leave a lambda body or a method, constructor or initializer of a local or anonymous
     * class (JLS 14.15, 14.16), so it cannot target a statement outside of it.
     */
    private static boolean crossesBoundary(Node node, Node target) {
        Optional<Node> parent = node.getParentNode();
        while (parent.isPresent() && parent.get() != target) {
            Node current = parent.get();
            if (current instanceof LambdaExpr || current instanceof BodyDeclaration) {
                return true;
            }
            parent = current.getParentNode();
        }
        return false;
    }

    private static boolean hasLabel(Node node, SimpleName label) {
        return node instanceof LabeledStmt labeledStmt
                && labeledStmt.getLabel().getIdentifier().equals(label.getIdentifier());
    }

    /**
     * From https://docs.oracle.com/javase/specs/jls/se21/html/jls-14.html#jls-14.11.2
     *   An enhanced switch statement is one where either
     *   (i) the type of the selector expression is not char, byte, short, int, Character, Byte, Short, Integer, String,
     *       or an enum type, or
     *   (ii) there is a case pattern or null literal associated with the switch block.
     *
     * Since this relies on resolving the type of the selector expression, it might not be possible to determine whether
     * a given switch statement is enhanced or not.
     */
    private boolean isEnhanced(SwitchStmt stmt) {
        for (SwitchEntry entry : stmt.getEntries()) {
            if (entry.getLabels().stream()
                    .anyMatch(label -> label.isNullLiteralExpr() || label.isComponentPatternExpr())) {
                return true;
            }
        }

        try {
            ResolvedType selectorType = stmt.getSelector().calculateResolvedType();

            if (selectorType.isPrimitive()) {
                return false;
            }

            for (String nonEnhancedTypeName : nonEnhancedSwitchTypes) {
                if (nonEnhancedTypeName.equals(selectorType.describe())) {
                    return false;
                }
            }

            if (selectorType.isReferenceType()) {
                ResolvedReferenceType selectorRefType = selectorType.asReferenceType();

                if (selectorRefType.getTypeDeclaration().isPresent()
                        && selectorRefType.getTypeDeclaration().get().isEnum()) {
                    return false;
                }
            }
        } catch (UnsolvedSymbolException e) {
            return undetermined;
        }

        return true;
    }
}
