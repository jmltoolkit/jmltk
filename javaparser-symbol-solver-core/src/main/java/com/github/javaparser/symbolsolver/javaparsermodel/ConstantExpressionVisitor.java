/* This file is part of jmltoolkit project - https://github.com/jmltoolkit
 * jmltk is licensed under the Lesser GNU General Public License Version 2 and Apache License
 * SPDX-License-Identifier: LGPL-3.0-or-later Apache-2.0
 */
package com.github.javaparser.symbolsolver.javaparsermodel;

import com.github.javaparser.ast.Node;
import com.github.javaparser.ast.body.BodyDeclaration;
import com.github.javaparser.ast.body.FieldDeclaration;
import com.github.javaparser.ast.body.VariableDeclarator;
import com.github.javaparser.ast.expr.*;
import com.github.javaparser.ast.nodeTypes.NodeWithSimpleName;
import com.github.javaparser.ast.nodeTypes.NodeWithVariables;
import com.github.javaparser.ast.nodeTypes.modifiers.NodeWithFinalModifier;
import com.github.javaparser.ast.visitor.GenericVisitorWithDefaults;
import com.github.javaparser.resolution.TypeSolver;
import com.github.javaparser.resolution.UnsolvedSymbolException;
import com.github.javaparser.resolution.declarations.ResolvedFieldDeclaration;
import com.github.javaparser.resolution.declarations.ResolvedValueDeclaration;
import com.github.javaparser.resolution.types.ResolvedPrimitiveType;
import com.github.javaparser.resolution.types.ResolvedType;
import com.github.javaparser.symbolsolver.javassistmodel.JavassistFieldDeclaration;
import com.github.javaparser.symbolsolver.reflectionmodel.ReflectionFieldDeclaration;

import java.util.IdentityHashMap;
import java.util.Map;

import static com.github.javaparser.resolution.Navigator.demandParentNode;

/**
 * Determines the value of a constant expression (JLS 15.29). The value is a {@code String} or an instance of the wrapper
 * class of the type of the expression. It is {@code null} if the expression is not a constant expression, and
 * {@link #UNKNOWN} if this cannot be determined.
 */
class ConstantExpressionVisitor extends GenericVisitorWithDefaults<Object, Void> {

    /** The value of a name or a type that cannot be resolved and of a field whose initializer is missing. */
    static final Object UNKNOWN = new Object();

    private final JavaParserFacade facade;

    /** The values of the variables in the visited expression. */
    private final Map<VariableDeclarator, Object> values = new IdentityHashMap<>();

    ConstantExpressionVisitor(TypeSolver typeSolver) {
        facade = JavaParserFacade.get(typeSolver);
    }

    @Override
    public Object visit(BooleanLiteralExpr literal, Void unused) {
        return literal.getValue();
    }

    @Override
    public Object visit(CharLiteralExpr literal, Void unused) {
        return literal.asChar();
    }

    @Override
    public Object visit(StringLiteralExpr literal, Void unused) {
        return literal.asString();
    }

    @Override
    public Object visit(TextBlockLiteralExpr literal, Void unused) {
        return literal.asString();
    }

    @Override
    public Object visit(IntegerLiteralExpr literal, Void unused) {
        return literal.asNumber().intValue();
    }

    @Override
    public Object visit(LongLiteralExpr literal, Void unused) {
        return literal.asNumber().longValue();
    }

    @Override
    public Object visit(DoubleLiteralExpr literal, Void unused) {
        String value = literal.getValue().replace("_", "");
        return value.toLowerCase(java.util.Locale.ROOT).endsWith("f")
                ? (Object) Float.valueOf(value)
                : (Object) Double.valueOf(value);
    }

    @Override
    public Object visit(EnclosedExpr expr, Void unused) {
        return expr.getInner().accept(this, unused);
    }

    @Override
    public Object visit(CastExpr expr, Void unused) {
        Object value = expr.getExpression().accept(this, unused);
        if (value == null || expr.getType().isIntersectionType()) {
            return null;
        }
        try {
            return cast(value, facade.convertToUsage(expr.getType()));
        } catch (UnsolvedSymbolException e) {
            return UNKNOWN;
        }
    }

    /**
     * {@code +a} has the value of {@code 1 * a}, {@code -a} of {@code -1 * a}, {@code ~a} of {@code -1 ^ a}, and
     * {@code !a} of {@code true ^ a}.
     */
    @Override
    public Object visit(UnaryExpr expr, Void unused) {
        Object operand = expr.getExpression().accept(this, unused);
        return switch (expr.getOperator()) {
            case PLUS -> compute(BinaryExpr.Operator.MULTIPLY, 1, operand);
            case MINUS -> compute(BinaryExpr.Operator.MULTIPLY, -1, operand);
            case BITWISE_COMPLEMENT -> compute(BinaryExpr.Operator.XOR, -1, operand);
            case LOGICAL_COMPLEMENT -> compute(BinaryExpr.Operator.XOR, true, operand);
            default -> null;
        };
    }

    @Override
    public Object visit(BinaryExpr expr, Void unused) {
        return compute(
                expr.getOperator(),
                expr.getLeft().accept(this, unused),
                expr.getRight().accept(this, unused));
    }

    @Override
    public Object visit(ConditionalExpr expr, Void unused) {
        Object condition = expr.getCondition().accept(this, unused);
        Object thenValue = expr.getThenExpr().accept(this, unused);
        Object elseValue = expr.getElseExpr().accept(this, unused);
        if (condition == null || thenValue == null || elseValue == null) {
            return null;
        }
        if (condition == UNKNOWN || thenValue == UNKNOWN || elseValue == UNKNOWN) {
            return UNKNOWN;
        }
        Object value = condition.equals(true) ? thenValue : elseValue;
        if (thenValue.getClass() == elseValue.getClass()) {
            return value;
        }
        return isNumeric(thenValue) && isNumeric(elseValue)
                ? cast(value, typeOfConditional(thenValue, elseValue))
                : null;
    }

    @Override
    public Object visit(NameExpr name, Void unused) {
        try {
            return valueOf(facade.solve(name).getCorrespondingDeclaration());
        } catch (UnsolvedSymbolException e) {
            return UNKNOWN;
        }
    }

    /** A qualified name is a constant expression only if its qualifier denotes a type. */
    @Override
    public Object visit(FieldAccessExpr expr, Void unused) {
        try {
            return facade.typeDenotedBy(expr.getScope()).isPresent()
                    ? valueOf(facade.solve(expr).getCorrespondingDeclaration())
                    : null;
        } catch (UnsolvedSymbolException e) {
            return UNKNOWN;
        }
    }

    /** Returns the value of a constant variable (JLS 4.12.4). */
    private Object valueOf(ResolvedValueDeclaration variable) {
        Node declaration = variable.toAst().orElse(null);
        if (declaration == null) {
            return variable.isField() ? valueInClassFile(variable.asField()) : null;
        }
        if (declaration instanceof NodeWithVariables<?> variables
                && declaration instanceof NodeWithFinalModifier<?> modifiers
                && modifiers.isFinal()) {
            return valueOf(variables.getVariables().stream()
                    .filter(declarator -> declarator.getNameAsString().equals(variable.getName()))
                    .findFirst()
                    .get());
        }
        return null;
    }

    /**
     * The class file of the declaring type contains the values of its constant variables (JVMS 4.7.2). The declaration of
     * an inherited field can be a wrapper. The declaring type returns the declaration of the class file.
     */
    private static Object valueInClassFile(ResolvedFieldDeclaration field) {
        ResolvedFieldDeclaration declared =
                field.declaringType().asReferenceType().getField(field.getName());
        Object value = null;
        if (declared instanceof JavassistFieldDeclaration javassistField) {
            value = javassistField.getConstantValue();
        } else if (declared instanceof ReflectionFieldDeclaration reflectionField) {
            value = reflectionField.getConstantValue();
        }
        if (value == null) {
            return null;
        }
        return value instanceof Integer && declared.getType() == ResolvedPrimitiveType.BOOLEAN
                ? value.equals(1)
                : cast(value, declared.getType());
    }

    private Object valueOf(VariableDeclarator variable) {
        if (!values.containsKey(variable)) {
            // a variable is not constant if its initializer depends on the variable
            values.put(variable, null);
            Object value = isInitializerMissing(variable)
                    ? UNKNOWN
                    : variable.getInitializer()
                            .map(initializer -> initializer.accept(this, null))
                            .orElse(null);
            // the type of a variable declared with var is the type of its initializer (JLS 14.4.1)
            values.put(
                    variable,
                    value == null || variable.getType().isVarType()
                            ? value
                            : cast(value, facade.convertToUsage(variable.getType())));
        }
        return values.get(variable);
    }

    /**
     * Checks whether the initializer of a final field is missing, as in a .jml file (JML reference manual, 17.2). A
     * constructor or an initializer of a Java class assigns every final field without initializer (JLS 8.3.1.2).
     */
    private static boolean isInitializerMissing(VariableDeclarator variable) {
        Node declaration = demandParentNode(variable);
        return declaration instanceof FieldDeclaration
                && !variable.getInitializer().isPresent()
                && demandParentNode(declaration).findAll(AssignExpr.class).stream()
                        .filter(assignment -> !assignment
                                .findAncestor(BodyDeclaration.class)
                                .get()
                                .isMethodDeclaration())
                        .map(assignment -> withoutParentheses(assignment.getTarget()))
                        .noneMatch(target -> target instanceof NodeWithSimpleName<?> name
                                && name.getNameAsString().equals(variable.getNameAsString()));
    }

    private static Expression withoutParentheses(Expression expr) {
        return expr.isEnclosedExpr() ? withoutParentheses(expr.asEnclosedExpr().getInner()) : expr;
    }

    private static boolean isNumeric(Object value) {
        return value instanceof Number || value instanceof Character;
    }

    private static ResolvedPrimitiveType typeOf(Object value) {
        return ResolvedPrimitiveType.byBoxTypeQName(value.getClass().getName())
                .get()
                .asPrimitive();
    }

    /** Converts a value to a primitive type or to String. The other types are not types of constant expressions. */
    private static Object cast(Object value, ResolvedType type) {
        if (value == UNKNOWN) {
            return type.isPrimitive() || type.describe().equals("java.lang.String") ? value : null;
        }
        if (value instanceof String) {
            return type.describe().equals("java.lang.String") ? value : null;
        }
        if (value instanceof Boolean) {
            return type == ResolvedPrimitiveType.BOOLEAN ? value : null;
        }
        if (value == null || !type.isPrimitive()) {
            return null;
        }
        Number number = value instanceof Character character ? (Number) (int) character : (Number) value;
        return switch (type.asPrimitive()) {
            case BYTE -> number.byteValue();
            case SHORT -> number.shortValue();
            case CHAR -> (char) number.intValue();
            case INT -> number.intValue();
            case LONG -> number.longValue();
            case FLOAT -> number.floatValue();
            case DOUBLE -> number.doubleValue();
            case BOOLEAN -> null;
        };
    }

    /** Returns the type of a conditional expression with operands of different numeric types (JLS 15.25.2). */
    private static ResolvedPrimitiveType typeOfConditional(Object thenValue, Object elseValue) {
        ResolvedPrimitiveType thenType = typeOf(thenValue);
        ResolvedPrimitiveType elseType = typeOf(elseValue);
        if (determinesType(elseType, thenValue)) {
            return elseType;
        }
        return determinesType(thenType, elseValue) ? thenType : thenType.bnp(elseType);
    }

    /**
     * Checks whether an operand of the given type determines the type of the conditional expression: the type is short
     * and the other operand has type byte, or the other operand is an int whose value is representable in the type.
     */
    private static boolean determinesType(ResolvedPrimitiveType type, Object other) {
        return type == ResolvedPrimitiveType.SHORT && other instanceof Byte
                || other instanceof Integer && other.equals(cast(cast(other, type), ResolvedPrimitiveType.INT));
    }

    private static Object compute(BinaryExpr.Operator operator, Object left, Object right) {
        if (left == null || right == null) {
            return null;
        }
        if (left == UNKNOWN || right == UNKNOWN) {
            return UNKNOWN;
        }
        if (left instanceof String || right instanceof String) {
            return switch (operator) {
                case PLUS -> left.toString() + right;
                case EQUALS -> left.equals(right);
                case NOT_EQUALS -> !left.equals(right);
                default -> null;
            };
        }
        if (left instanceof Boolean a && right instanceof Boolean b) {
            return switch (operator) {
                case AND, BINARY_AND -> a && b;
                case OR, BINARY_OR -> a || b;
                case XOR, NOT_EQUALS -> a ^ b;
                case EQUALS -> a.equals(b);
                default -> null;
            };
        }
        if (!isNumeric(left) || !isNumeric(right)) {
            return null;
        }
        return switch (operator) {
            // the type of a shift is the promoted type of the left operand (JLS 15.19)
            case LEFT_SHIFT, SIGNED_RIGHT_SHIFT, UNSIGNED_RIGHT_SHIFT ->
                shift(operator, cast(left, typeOf(left).bnp(ResolvedPrimitiveType.INT)), (long)
                        cast(right, ResolvedPrimitiveType.LONG));
            default -> compute(operator, left, right, typeOf(left).bnp(typeOf(right)));
        };
    }

    private static Object shift(BinaryExpr.Operator operator, Object left, long distance) {
        if (left instanceof Integer value) {
            return switch (operator) {
                case LEFT_SHIFT -> value << distance;
                case SIGNED_RIGHT_SHIFT -> value >> distance;
                default -> value >>> distance;
            };
        }
        if (left instanceof Long value) {
            return switch (operator) {
                case LEFT_SHIFT -> value << distance;
                case SIGNED_RIGHT_SHIFT -> value >> distance;
                default -> value >>> distance;
            };
        }
        return null;
    }

    /**
     * Computes a numeric operation on operands promoted to the given type (JLS 5.6). The operation is computed with type
     * long or double. The conversion of the result to the given type gives the value of the operation in this type.
     */
    private static Object compute(BinaryExpr.Operator operator, Object left, Object right, ResolvedPrimitiveType type) {
        Number a = (Number) cast(left, type);
        Number b = (Number) cast(right, type);
        Object result = type.in(ResolvedPrimitiveType.INT, ResolvedPrimitiveType.LONG)
                ? compute(operator, a.longValue(), b.longValue())
                : compute(operator, a.doubleValue(), b.doubleValue());
        return result instanceof Number ? cast(result, type) : result;
    }

    private static Object compute(BinaryExpr.Operator operator, long a, long b) {
        return switch (operator) {
            case PLUS -> a + b;
            case MINUS -> a - b;
            case MULTIPLY -> a * b;
            // a constant expression does not complete abruptly
            case DIVIDE -> b == 0 ? null : a / b;
            case REMAINDER -> b == 0 ? null : a % b;
            case BINARY_AND -> a & b;
            case BINARY_OR -> a | b;
            case XOR -> a ^ b;
            case LESS -> a < b;
            case LESS_EQUALS -> a <= b;
            case GREATER -> a > b;
            case GREATER_EQUALS -> a >= b;
            case EQUALS -> a == b;
            case NOT_EQUALS -> a != b;
            default -> null;
        };
    }

    private static Object compute(BinaryExpr.Operator operator, double a, double b) {
        return switch (operator) {
            case PLUS -> a + b;
            case MINUS -> a - b;
            case MULTIPLY -> a * b;
            case DIVIDE -> a / b;
            case REMAINDER -> a % b;
            case LESS -> a < b;
            case LESS_EQUALS -> a <= b;
            case GREATER -> a > b;
            case GREATER_EQUALS -> a >= b;
            case EQUALS -> a == b;
            case NOT_EQUALS -> a != b;
            default -> null;
        };
    }
}
