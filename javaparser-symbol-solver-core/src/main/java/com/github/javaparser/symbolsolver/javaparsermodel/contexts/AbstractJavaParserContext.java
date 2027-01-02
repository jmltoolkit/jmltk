/* This file is part of jmltoolkit project - https://github.com/jmltoolkit
 * jmltk is licensed under the Lesser GNU General Public License Version 2 and Apache License
 * SPDX-License-Identifier: LGPL-3.0-or-later Apache-2.0
 */
package com.github.javaparser.symbolsolver.javaparsermodel.contexts;

import com.github.javaparser.ast.AccessSpecifier;
import com.github.javaparser.ast.CompilationUnit;
import com.github.javaparser.ast.Node;
import com.github.javaparser.ast.PackageDeclaration;
import com.github.javaparser.ast.body.BodyDeclaration;
import com.github.javaparser.ast.body.Parameter;
import com.github.javaparser.ast.body.TypeDeclaration;
import com.github.javaparser.ast.body.VariableDeclarator;
import com.github.javaparser.ast.expr.*;
import com.github.javaparser.ast.nodeTypes.NodeWithOptionalScope;
import com.github.javaparser.ast.stmt.IfStmt;
import com.github.javaparser.ast.type.Type;
import com.github.javaparser.resolution.*;
import com.github.javaparser.resolution.declarations.HasAccessSpecifier;
import com.github.javaparser.resolution.declarations.ResolvedMethodDeclaration;
import com.github.javaparser.resolution.declarations.ResolvedReferenceTypeDeclaration;
import com.github.javaparser.resolution.declarations.ResolvedTypeDeclaration;
import com.github.javaparser.resolution.declarations.ResolvedValueDeclaration;
import com.github.javaparser.resolution.model.SymbolReference;
import com.github.javaparser.resolution.model.Value;
import com.github.javaparser.resolution.types.ResolvedReferenceType;
import com.github.javaparser.resolution.types.ResolvedType;
import com.github.javaparser.symbolsolver.core.resolution.TypeVariableResolutionCapability;
import com.github.javaparser.symbolsolver.javaparsermodel.JavaParserFacade;
import com.github.javaparser.symbolsolver.javaparsermodel.JavaParserFactory;
import com.github.javaparser.symbolsolver.javaparsermodel.PatternVariableVisitor;
import com.github.javaparser.symbolsolver.javaparsermodel.declarations.JavaParserSymbolDeclaration;

import java.util.*;
import java.util.stream.Collectors;

import static com.github.javaparser.ast.expr.MatchAllPatternExpr.UNNAMED_PLACEHOLDER;
import static com.github.javaparser.resolution.Navigator.demandParentNode;
import static java.util.Collections.singletonList;

/**
 * @author Federico Tomassetti
 */
public abstract class AbstractJavaParserContext<N extends Node> implements Context {

    protected N wrappedNode;
    protected TypeSolver typeSolver;

    ///
    /// Static methods
    ///

    public static SymbolReference<ResolvedValueDeclaration> solveWith(SymbolDeclarator symbolDeclarator, String name) {
        for (ResolvedValueDeclaration decl : symbolDeclarator.getSymbolDeclarations()) {
            if (decl.getName().equals(name)) {
                return SymbolReference.solved(decl);
            }
        }
        return SymbolReference.unsolved();
    }

    ///
    /// Constructors
    ///

    public AbstractJavaParserContext(N wrappedNode, TypeSolver typeSolver) {
        if (wrappedNode == null) {
            throw new NullPointerException();
        }
        this.wrappedNode = wrappedNode;
        this.typeSolver = typeSolver;
    }

    ///
    /// Public methods
    ///

    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (o == null || getClass() != o.getClass()) return false;

        AbstractJavaParserContext<?> that = (AbstractJavaParserContext<?>) o;

        return wrappedNode != null ? wrappedNode.equals(that.wrappedNode) : that.wrappedNode == null;
    }

    @Override
    public int hashCode() {
        return wrappedNode == null ? 0 : wrappedNode.hashCode();
    }

    @Override
    public final Optional<Context> getParent() {
        Node notMethodNode = wrappedNode.getParentNode().orElse(null);
        // To avoid loops JP must ensure that the scope of the parent context
        // is not the same as the current node.
        // For most part, this can be achieved that the scope of the nodes is different,
        // but in some cases, we may have loops of length > 1. This is the case for expressions
        // that have something like a "receiver" - field accesses, method calls and the
        // non-static inner class variant of constructor calls. We handle these by just
        // skipping all method calls, field accesses, and all constructor calls. Only a member
        // of an anonymous class has the constructor call as its parent context, because the
        // scope of the members is the class body (JLS 6.3).
        while (notMethodNode instanceof MethodCallExpr
                || notMethodNode instanceof FieldAccessExpr
                || (notMethodNode instanceof ObjectCreationExpr && !(wrappedNode instanceof BodyDeclaration))
                || (notMethodNode != null
                        && notMethodNode.hasScope()
                        && getScope(notMethodNode).equals(wrappedNode))) {
            notMethodNode = notMethodNode.getParentNode().orElse(null);
        }
        if (notMethodNode == null) {
            return Optional.empty();
        }
        Context parentContext = JavaParserFactory.getContext(notMethodNode, typeSolver);
        return Optional.of(parentContext);
    }

    // before to call this method verify the node has a scope
    protected Node getScope(Node node) {
        return (Node) ((NodeWithOptionalScope) node).getScope().get();
    }

    @Override
    public SymbolReference<? extends ResolvedValueDeclaration> solveSymbolInParentContext(String name) {
        Optional<Context> optionalParentContext = getParent();
        if (!optionalParentContext.isPresent()) {
            return SymbolReference.unsolved();
        }
        AbstractJavaParserContext<?> parentContext = (AbstractJavaParserContext<?>) optionalParentContext.get();
        return parentContext.solveSymbolExposedToChild(name, parentContext.childWith(wrappedNode));
    }

    /**
     * Solves a type name that occurs in the wrapped node. In a type declaration the name occurs in the body.
     */
    @Override
    public SymbolReference<ResolvedTypeDeclaration> solveType(String name, List<ResolvedType> typeArguments) {
        return solveTypeExposedToChild(name, typeArguments, wrappedNode, wrappedNode);
    }

    @Override
    public SymbolReference<ResolvedTypeDeclaration> solveTypeInParentContext(
            String name, List<ResolvedType> typeArguments) {
        return solveTypeInParentContext(name, typeArguments, wrappedNode);
    }

    /**
     * Solves a type name that occurs in the given node in the parent context.
     */
    protected SymbolReference<ResolvedTypeDeclaration> solveTypeInParentContext(
            String name, List<ResolvedType> typeArguments, Node node) {
        Optional<Context> optionalParentContext = getParent();
        if (!optionalParentContext.isPresent()) {
            return SymbolReference.unsolved();
        }
        AbstractJavaParserContext<?> parentContext = (AbstractJavaParserContext<?>) optionalParentContext.get();
        return parentContext.solveTypeExposedToChild(name, typeArguments, parentContext.childWith(wrappedNode), node);
    }

    /**
     * Returns the child of the wrapped node that is the given node or contains it.
     */
    private Node childWith(Node node) {
        Node child = node;
        while (demandParentNode(child) != wrappedNode) {
            child = demandParentNode(child);
        }
        return child;
    }

    /**
     * Solves a type name that occurs in the given child of the wrapped node. The first identifier of the name denotes
     * the type that the wrapped node declares, or the type that an enclosing node declares (JLS 6.4.1).
     *
     * @param name the type name to solve
     * @param typeArguments the expected type arguments, or null
     * @param child the child of the wrapped node in which the name occurs, or the wrapped node itself
     * @param node the node in which the name occurs
     * @return the type that the name denotes
     * @throws UnsolvedSymbolException if the name is ambiguous
     */
    protected SymbolReference<ResolvedTypeDeclaration> solveTypeExposedToChild(
            String name, List<ResolvedType> typeArguments, Node child, Node node) {
        // the scope of a member type is the body of its class, the scope of a type parameter excludes the modifiers
        Optional<? extends ResolvedTypeDeclaration> type =
                child instanceof AnnotationExpr ? Optional.empty() : typeExposedToChild(firstIdentifier(name), child);
        return type.isPresent()
                ? solveMemberTypes(type.get(), name, typeArguments, node)
                : solveTypeInParentContext(name, typeArguments, node);
    }

    /**
     * Returns the type with the given simple name that the wrapped node declares, if its scope includes the given child
     * of the wrapped node (JLS 6.3).
     *
     * @param name the simple name of the type
     * @param child the child of the wrapped node in which the name occurs, or the wrapped node itself
     * @throws UnsolvedSymbolException if the wrapped node declares several types with this name
     */
    protected Optional<? extends ResolvedTypeDeclaration> typeExposedToChild(String name, Node child) {
        return Optional.empty();
    }

    private static String firstIdentifier(String name) {
        int dot = name.indexOf('.');
        return dot < 0 ? name : name.substring(0, dot);
    }

    /**
     * Solves a type name that occurs in the given node and whose first identifier denotes the given type. Every other
     * identifier denotes a member type of the type before it (JLS 6.5.5.2).
     */
    private SymbolReference<ResolvedTypeDeclaration> solveMemberTypes(
            ResolvedTypeDeclaration type, String name, List<ResolvedType> typeArguments, Node node) {
        ResolvedTypeDeclaration solved = type;
        for (int dot = name.indexOf('.'); dot >= 0; dot = name.indexOf('.', dot + 1)) {
            // a type variable has no member types
            Optional<ResolvedReferenceTypeDeclaration> member = solved.isTypeParameter()
                    ? Optional.empty()
                    : memberTypeDenotedBy(firstIdentifier(name.substring(dot + 1)), solved.asReferenceType(), node);
            if (!member.isPresent()) {
                return SymbolReference.unsolved();
            }
            solved = member.get();
        }
        return typeArguments == null || typeArguments.size() == numberOfTypeParameters(solved)
                ? SymbolReference.solved(solved)
                : SymbolReference.unsolved();
    }

    /**
     * Returns the member type that a name in the given node denotes behind the name of a type. If the type has several
     * member types with this name, the name denotes the only accessible one (JLS 6.5.5.2).
     *
     * @throws UnsolvedSymbolException if several member types with this name are accessible
     */
    protected Optional<ResolvedReferenceTypeDeclaration> memberTypeDenotedBy(
            String name, ResolvedReferenceTypeDeclaration type, Node node) {
        List<ResolvedReferenceTypeDeclaration> types = type.getMemberTypes(name);
        return types.size() == 1
                ? Optional.of(types.get(0))
                : uniqueType(
                        name,
                        types.stream()
                                .filter(member -> isAccessible(
                                        ((HasAccessSpecifier) member).accessSpecifier(),
                                        member.containerType().get(),
                                        node))
                                .collect(Collectors.toList()));
    }

    /**
     * Returns the type that a name denotes if the given types have this name and none of them shadows another.
     *
     * @throws UnsolvedSymbolException if these are several types, because the name is ambiguous (JLS 6.5.5)
     */
    protected static Optional<ResolvedReferenceTypeDeclaration> uniqueType(
            String name, List<ResolvedReferenceTypeDeclaration> types) {
        if (types.size() > 1) {
            List<String> qualifiedNames = types.stream()
                    .map(ResolvedTypeDeclaration::getQualifiedName)
                    .distinct()
                    .collect(Collectors.toList());
            if (qualifiedNames.size() > 1) {
                throw new UnsolvedSymbolException(name, "the scope of " + String.join(" and ", qualifiedNames));
            }
        }
        return types.stream().findFirst();
    }

    /**
     * Returns whether a declaration with the given access is accessible in a node outside the top-level type that contains
     * the declaration (JLS 6.6.1, 6.6.2.1).
     *
     * @param access the access of the declaration
     * @param type the type that declares the member, or the declared top-level type
     * @param node the node in which the name of the declaration occurs
     */
    protected boolean isAccessible(AccessSpecifier access, ResolvedTypeDeclaration type, Node node) {
        return access == AccessSpecifier.PUBLIC
                || access != AccessSpecifier.PRIVATE && type.getPackageName().equals(packageNameOf(node))
                || access == AccessSpecifier.PROTECTED && isInBodyOfSubclass(node, type.asReferenceType());
    }

    /**
     * Returns the name of the package of the compilation unit that contains the given node.
     */
    protected static String packageNameOf(Node node) {
        return node.findCompilationUnit()
                .flatMap(CompilationUnit::getPackageDeclaration)
                .map(PackageDeclaration::getNameAsString)
                .orElse("");
    }

    private boolean isInBodyOfSubclass(Node node, ResolvedReferenceTypeDeclaration type) {
        Node child = node;
        for (Node parent = node; parent != null; parent = parent.getParentNode().orElse(null)) {
            boolean isInBody = parent instanceof TypeDeclaration<?> declaration
                    ? JavaParserTypeDeclarationAdapter.isInBody(child, declaration)
                    : parent instanceof ObjectCreationExpr && child instanceof BodyDeclaration;
            if (isInBody && type.isAssignableBy(JavaParserFacade.get(typeSolver).getTypeDeclaration(parent))) {
                return true;
            }
            child = parent;
        }
        return false;
    }

    private static int numberOfTypeParameters(ResolvedTypeDeclaration type) {
        return type.isTypeParameter()
                ? 0
                : type.asReferenceType().getTypeParameters().size();
    }

    /**
     * Solves a name that occurs in the given child of the wrapped node. A local variable or a pattern variable declared
     * in the wrapped node is a candidate only if its scope includes the child (JLS 6.3).
     *
     * @param name the name to solve
     * @param child the child of the wrapped node in which the name occurs
     * @return the declaration that the name denotes
     */
    protected SymbolReference<? extends ResolvedValueDeclaration> solveSymbolExposedToChild(String name, Node child) {
        if (child instanceof AnnotationExpr || child instanceof Type || child instanceof Parameter) {
            // the scope of a member or a parameter is the body of its class or method, not the annotations, types and
            // parameters in front of the body
            return solveSymbolInParentContext(name);
        }
        for (VariableDeclarator variable : localVariablesExposedToChild(child)) {
            if (variable.getNameAsString().equals(name)) {
                return SymbolReference.solved(JavaParserSymbolDeclaration.localVar(variable, typeSolver));
            }
        }
        Optional<TypePatternExpr> pattern = typePatternExprExposedToChild(name, child);
        if (pattern.isPresent()) {
            return SymbolReference.solved(JavaParserSymbolDeclaration.patternVar(pattern.get(), typeSolver));
        }
        return solveSymbol(name);
    }

    /**
     * {@inheritDoc}
     *
     * @throws UnsolvedSymbolException if an if statement in front of the child declares the pattern variable and it
     *     cannot be determined whether the if statement introduces it (JLS 6.3.2.2)
     */
    @Override
    public Optional<TypePatternExpr> typePatternExprExposedToChild(String name, Node child) {
        Optional<TypePatternExpr> pattern = Context.super.typePatternExprExposedToChild(name, child);
        Optional<IfStmt> ifStmt = pattern.flatMap(typePattern -> typePattern.findAncestor(IfStmt.class))
                .filter(statement -> !statement.isAncestorOf(child));
        if (ifStmt.isPresent()
                && new IfStatementContext(ifStmt.get(), typeSolver)
                        .getIntroducedTypePatterns(false)
                        .isEmpty()) {
            throw new UnsolvedSymbolException(
                    name,
                    "a statement behind if (" + ifStmt.get().getCondition()
                            + ") with an unknown loop condition or switch selector");
        }
        return pattern;
    }

    ///
    /// Protected methods
    ///

    protected Optional<Value> solveWithAsValue(SymbolDeclarator symbolDeclarator, String name) {
        return symbolDeclarator.getSymbolDeclarations().stream()
                .filter(d -> d.getName().equals(name))
                .map(Value::from)
                .findFirst();
    }

    /**
     * The declarations of the types a call or an access on {@code optScope} looks its members up in, without the
     * type arguments that {@link #findReceiverTypes(Optional)} keeps.
     */
    protected Collection<ResolvedReferenceTypeDeclaration> findTypeDeclarations(Optional<Expression> optScope) {
        return toTypeDeclarations(findReceiverTypes(optScope));
    }

    /**
     * The declarations of {@code receiverTypes}, e.g. as returned by {@link #findReceiverTypes(Optional)}.
     */
    protected static Collection<ResolvedReferenceTypeDeclaration> toTypeDeclarations(
            Collection<ResolvedReferenceType> receiverTypes) {
        // TODO: Figure out if it is appropriate to remove the orElseThrow() -- if so, how...
        return receiverTypes.stream()
                .map(receiverType -> receiverType
                        .getTypeDeclaration()
                        .orElseThrow(() -> new RuntimeException("TypeDeclaration unexpectedly empty.")))
                .collect(Collectors.toList());
    }

    /**
     * The types a call or an access on {@code optScope} looks its members up in, with the type arguments they
     * carry: several for a type variable bounded by an intersection, and {@code Object} in addition to interfaces
     * when there is a scope.
     * <p>
     * The type of the scope is reduced as by {@link JavaParserFacade#findReceiverTypes(ResolvedType)}: the bound
     * of a wildcard, of a type variable or of a lambda parameter constraint, {@code Object} for an array, an
     * unbounded wildcard or an unbounded type variable, the common ancestor of a union type, and the enclosing type
     * when there is no scope. Unlike a type declaration, the result keeps the type arguments, e.g.
     * {@code Box<String>} for a scope of type {@code ? extends Box<String>}, so that overload resolution can take
     * them into account.
     * <p>
     * With a scope, when the receivers are only interfaces, {@code Object} is added, of which only the public
     * instance methods are members (JLS §9.2): see
     * {@link JavaParserFacade#isMemberOfReceivers(ResolvedMethodDeclaration, Collection)}. As there,
     * {@code ? super X} is leniently reduced to {@code X} rather than to the upper bound that capture conversion
     * gives it (JLS §5.1.10).
     * <p>
     * The result is empty when the scope is a qualified name that denotes a type rather than an expression.
     * <p>
     * Limitation: only method calls use these type arguments so far. Method references still look their methods
     * up on the declarations of the receivers ({@link #toTypeDeclarations(Collection)}), so that {@code box::set}
     * remains ambiguous between {@code set(T)} and {@code set(U)} on a {@code Box<A, B>}, even when only one of
     * them suits the target functional interface.
     */
    protected Collection<ResolvedReferenceType> findReceiverTypes(Optional<Expression> optScope) {
        if (optScope.isPresent()) {
            Expression scope = optScope.get();

            ResolvedType typeOfScope;
            try {
                typeOfScope = JavaParserFacade.get(typeSolver).getType(scope);
            } catch (Exception e) {
                throw new UnsolvedSymbolException(scope.toString(), wrappedNode.toString(), e);
            }
            return JavaParserFacade.get(typeSolver).findReceiverTypes(typeOfScope);
        }

        ResolvedType typeOfScope = JavaParserFacade.get(typeSolver).getTypeOfThisIn(wrappedNode);

        return singletonList(typeOfScope.asReferenceType());
    }

    /**
     * Returns the declaration of a reference type, and for a type variable the declarations of its bounds. A type
     * variable has the members of its bounds (JLS 4.4). A bound can be a type variable.
     */
    private static Collection<ResolvedReferenceTypeDeclaration> findTypeDeclarations(ResolvedType type) {
        if (type.isTypeVariable()) {
            return type.asTypeParameter().getBounds().stream()
                    .flatMap(bound -> findTypeDeclarations(bound.getType()).stream())
                    .collect(Collectors.toList());
        }
        // TODO: Figure out if it is appropriate to remove the orElseThrow() -- if so, how...
        return singletonList(type.asReferenceType()
                .getTypeDeclaration()
                .orElseThrow(() -> new RuntimeException("TypeDeclaration unexpectedly empty.")));
    }

    /**
     * Similar to solveMethod but we return a MethodUsage.
     * A MethodUsage corresponds to a MethodDeclaration plus the resolved type variables.
     */
    @Override
    public Optional<MethodUsage> solveMethodAsUsage(
            String name, List<ResolvedType> argumentsTypes, ResolvedReferenceTypeDeclaration invocationContext) {
        SymbolReference<ResolvedMethodDeclaration> methodSolved =
                solveMethod(name, argumentsTypes, false, invocationContext);
        if (methodSolved.isSolved()) {
            ResolvedMethodDeclaration methodDeclaration = methodSolved.getCorrespondingDeclaration();
            if (!(methodDeclaration instanceof TypeVariableResolutionCapability)) {
                throw new UnsupportedOperationException(String.format(
                        "Resolved method declarations must implement %s.",
                        TypeVariableResolutionCapability.class.getName()));
            }

            MethodUsage methodUsage =
                    ((TypeVariableResolutionCapability) methodDeclaration).resolveTypeVariables(this, argumentsTypes);
            return Optional.of(methodUsage);
        }
        return Optional.empty();
    }

    @Override
    public N getWrappedNode() {
        return wrappedNode;
    }

    /**
     * When looking for a variable declaration in a pattern expression, there are 2 cases:
     *   1. The pattern expression is a type pattern expression (e.g. {@code Foo f}), in which case we can just compare
     *      the name of the variable we're trying to resolve with the name declared in the pattern.
     *   2. The pattern expression is a record pattern expression (e.g. {@code Foo (Bar b, Baz (...) )}), in which case
     *      we need to traverse the "pattern tree" to find all type pattern expressions, so that we can compare names
     *      for all of these.
     *
     * In both cases, we only really care about the type pattern expressions, so this method simply does a traversal
     * of the pattern tree to find all type pattern expressions contained in it.
     *
     * @param patternExpr the root of the pattern tree to traverse
     * @return all type pattern expressions discovered in the tree
     */
    public List<TypePatternExpr> typePatternExprsDiscoveredInPattern(ComponentPatternExpr patternExpr) {
        List<TypePatternExpr> discoveredTypePatterns = new ArrayList<>();
        Queue<ComponentPatternExpr> patternsToCheck = new ArrayDeque<>();
        patternsToCheck.add(patternExpr);

        while (!patternsToCheck.isEmpty()) {
            ComponentPatternExpr patternToCheck = patternsToCheck.remove();

            if (patternToCheck.isTypePatternExpr()) {
                if (!patternToCheck.asTypePatternExpr().getNameAsString().equals(UNNAMED_PLACEHOLDER)) {
                    discoveredTypePatterns.add(patternToCheck.asTypePatternExpr());
                }
            } else if (patternToCheck.isRecordPatternExpr()) {
                patternsToCheck.addAll(patternToCheck.asRecordPatternExpr().getPatternList());
            } else if (!patternToCheck.isMatchAllPatternExpr()) {
                throw new UnsupportedOperationException(String.format(
                        "Discovering type pattern expressions in %s not supported",
                        patternExpr.getClass().getName()));
            }
        }

        return discoveredTypePatterns;
    }

    @Override
    public List<TypePatternExpr> typePatternExprsExposedFromChildren() {
        PatternVariableVisitor variableVisitor = new PatternVariableVisitor();
        return wrappedNode.accept(variableVisitor, null).getVariablesIntroducedIfTrue();
    }

    @Override
    public List<TypePatternExpr> negatedTypePatternExprsExposedFromChildren() {
        PatternVariableVisitor variableVisitor = new PatternVariableVisitor();
        return wrappedNode.accept(variableVisitor, null).getVariablesIntroducedIfFalse();
    }
}
