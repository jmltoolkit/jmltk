/* This file is part of jmltoolkit project - https://github.com/jmltoolkit
 * jmltk is licensed under the Lesser GNU General Public License Version 2 and Apache License
 * SPDX-License-Identifier: LGPL-3.0-or-later Apache-2.0
 */
package com.github.javaparser.jml;

import com.github.javaparser.*;
import com.github.javaparser.ast.*;
import com.github.javaparser.ast.body.BodyDeclaration;
import com.github.javaparser.ast.body.MethodDeclaration;
import com.github.javaparser.ast.body.TypeDeclaration;
import com.github.javaparser.ast.body.VariableDeclarator;
import com.github.javaparser.ast.comments.CommentsCollection;
import com.github.javaparser.ast.expr.AnnotationExpr;
import com.github.javaparser.ast.expr.LambdaExpr;
import com.github.javaparser.ast.expr.NameExpr;
import com.github.javaparser.ast.expr.SimpleName;
import com.github.javaparser.ast.jml.ArbitraryNodeContainer;
import com.github.javaparser.ast.jml.NodeWithContracts;
import com.github.javaparser.ast.jml.NodeWithJmlTags;
import com.github.javaparser.ast.jml.body.JmlClassLevelDeclaration;
import com.github.javaparser.ast.jml.body.JmlDatatypeDeclaration;
import com.github.javaparser.ast.jml.body.JmlFieldDeclaration;
import com.github.javaparser.ast.jml.body.JmlMethodDeclaration;
import com.github.javaparser.ast.jml.clauses.JmlContract;
import com.github.javaparser.ast.jml.doc.*;
import com.github.javaparser.ast.jml.expr.JmlQuantifiedVariable;
import com.github.javaparser.ast.jml.stmt.JmlBeginStmt;
import com.github.javaparser.ast.jml.stmt.JmlEndStmt;
import com.github.javaparser.ast.jml.stmt.JmlRefiningStmt;
import com.github.javaparser.ast.jml.stmt.JmlStatement;
import com.github.javaparser.ast.nodeTypes.NodeWithAnnotations;
import com.github.javaparser.ast.nodeTypes.NodeWithModifiers;
import com.github.javaparser.ast.stmt.BlockStmt;
import com.github.javaparser.ast.stmt.Statement;
import com.github.javaparser.ast.validator.ProblemReporter;
import com.github.javaparser.ast.visitor.CloneVisitor;
import com.github.javaparser.ast.visitor.ModifierVisitor;
import com.github.javaparser.ast.visitor.Visitable;
import com.github.javaparser.jml.datatype.JmlDatatypeValidator;
import org.jspecify.annotations.Nullable;

import java.util.*;
import java.util.stream.Collectors;
import java.util.stream.IntStream;

/**
 * Here happens the JML magic. This post-processor consumes {@link JmlDoc}
 * and transfer them into proper AST nodes, which are attached to the corresponding node.
 * <p>
 * You can configure the {@link JmlProcessor} via the {@link ParserConfiguration} given in the {@link JavaParser}.
 * <p>
 * The {@link JmlProcessor} is re-run for every given key set.
 * <p>
 * Warnings are produced, if {@code isKeepJmlDocs} is false, and not all {@link JmlDocContainer} are removed.
 * This should considered as a programing failure in the JML attacher algorithm.
 *
 * @author Alexander Weigl
 * @version 1 (11/20/21)
 * @see ParserConfiguration#isKeepJmlDocs()
 * @see ParserConfiguration#isProcessJml()
 * @see ParserConfiguration#getJmlKeys()
 */
public class JmlProcessor extends Processor {

    @Override
    public void postProcess(ParseResult<? extends Node> result, ParserConfiguration configuration) {
        if (configuration.isProcessJml()) {
            final Optional<? extends Node> r = result.getResult();
            final Optional<CommentsCollection> comments = result.getCommentsCollection();
            ArrayList<Node> processedJmlDoc = new ArrayList<>(4096 * 10);
            if (r.isPresent() && comments.isPresent()) {
                for (List<String> activeKeys : configuration.getJmlKeys()) {
                    final JmlReplaceVisitor v =
                            new JmlReplaceVisitor(configuration, new TreeSet<>(activeKeys), result.getProblems());
                    r.get().accept(v, null);
                    // System.out.format("cap: %d, size: %d, add: %d", 0, processedJmlDoc.size(),
                    // v.processedJmlDoc.size());
                    processedJmlDoc.addAll(v.processedJmlDoc);
                }
            }
            if (!configuration.isKeepJmlDocs()) {
                for (Node jmlDocContainer : processedJmlDoc) {
                    jmlDocContainer.remove();
                }
                // JmlDocHardRemover remover = new JmlDocHardRemover();
                // remover.postProcess(result, configuration);
                JmlWarnRemaingJmlDoc warn = new JmlWarnRemaingJmlDoc();
                warn.postProcess(result, configuration);
            }
            if (r.isPresent() && r.get() instanceof CompilationUnit cu) {
                JmlDatatypeValidator.validate(cu, new ProblemReporter(result.getProblems()::add));
            }
        }
    }

    private static class JmlReplaceVisitor extends ModifierVisitor<Void> {

        final ProblemReporter reporter;

        final JmlDocSanitizer sanitizer;

        final JavaParser javaParser;

        private final List<Problem> problems;

        private final List<Node> processedJmlDoc = new ArrayList<>(4096);

        private final NodeList<SimpleName> enabledKeys = new NodeList<>();

        private JmlReplaceVisitor(ParserConfiguration config, Set<String> activeKeys, List<Problem> problems) {
            this.problems = problems;
            this.reporter = new ProblemReporter(this.problems::add);
            javaParser = new JavaParser(config);
            sanitizer = new JmlDocSanitizer(activeKeys);
            for (String k : activeKeys) {
                enabledKeys.add(new SimpleName(k));
            }
        }

        @Nullable
        private ArbitraryNodeContainer parseJmlMethodLevel(NodeList<JmlDoc> jmlDocs) {
            final String content = sanitizer.asString(jmlDocs);
            if (content.trim().isEmpty()) {
                return new ArbitraryNodeContainer(new NodeList<>());
            }
            ParseResult<ArbitraryNodeContainer> r = javaParser.parseJmlMethodLevel(content);
            problems.addAll(r.getProblems());
            return r.getResult().orElse(null);
        }

        private void setJmlTags(ArbitraryNodeContainer result) {
            if (result != null) {
                for (Node child : result.getChildren()) {
                    if (child instanceof NodeWithJmlTags) {
                        ((NodeWithJmlTags) child)
                                .setJmlTags((NodeList<SimpleName>) enabledKeys.accept(new CloneVisitor(), null));
                    }
                }
            }
        }

        @Nullable
        private ArbitraryNodeContainer parseJmlClasslevel(NodeList<JmlDoc> jmlDocs) {
            ParseResult<ArbitraryNodeContainer> r = javaParser.parseJmlClassLevel(sanitizer.asString(jmlDocs));
            problems.addAll(r.getProblems());
            return r.getResult().orElse(null);
        }

        @Nullable
        private ArbitraryNodeContainer parseJmlTypeLevel(NodeList<JmlDoc> jmlDocs) {
            ParseResult<ArbitraryNodeContainer> r = javaParser.parseJmlTypeLevel(sanitizer.asString(jmlDocs));
            problems.addAll(r.getProblems());
            return r.getResult().orElse(null);
        }

        @Nullable
        private ArbitraryNodeContainer parseJmlModifierLevel(NodeList<JmlDoc> jmlDocs) {
            ParseResult<ArbitraryNodeContainer> r = javaParser.parseJmlModifierLevel(sanitizer.asString(jmlDocs));
            problems.addAll(r.getProblems());
            return r.getResult().orElse(null);
        }

        @Nullable
        private ArbitraryNodeContainer parseJmlLambdaContract(NodeList<JmlDoc> jmlDocs) {
            ParseResult<ArbitraryNodeContainer> r = javaParser.parseJmlContracts(sanitizer.asString(jmlDocs));
            problems.addAll(r.getProblems());
            return r.getResult().orElse(null);
        }

        @Override
        public JmlDocDeclaration visit(JmlDocDeclaration n, Void arg) {
            processedJmlDoc.add(n);
            ArbitraryNodeContainer t = parseJmlClasslevel(n.getJmlComments());
            if (t != null) {
                setJmlTags(t);
                TypeDeclaration<?> parent =
                        (TypeDeclaration<?>) n.getParentNode().get();
                NodeList<BodyDeclaration<?>> members = parent.getMembers();
                int pos = IntStream.range(0, members.size())
                        .filter(i -> members.get(i) == n)
                        .findFirst()
                        .orElse(-1);
                assert pos >= 0;
                BodyDeclaration<?> next = pos + 1 < members.size() ? members.get(pos + 1) : null;
                int insertPos = pos;
                // A JmlDocDeclaration may group several comments (e.g. an invariant followed by
                // a modifier-only doc). Track the declaration produced by each JmlDoc separately
                // so a later doc's modifiers/contracts are not attached to the declaration of an
                // earlier doc (issue #167).
                List<Range> docRanges = new ArrayList<>();
                for (JmlDoc doc : n.getJmlComments()) {
                    docRanges.add(doc.getRange().orElse(null));
                }
                Map<Integer, BodyDeclaration<?>> producedByDoc = new HashMap<>();
                for (Node child : t.getChildren()) {
                    if (child instanceof BodyDeclaration<?> declaration) {
                        members.add(insertPos++, declaration);
                        producedByDoc.putIfAbsent(docIndexFor(child, docRanges), declaration);
                    }
                }
                for (Node child : t.getChildren()) {
                    if (child instanceof BodyDeclaration<?>) {
                        continue;
                    }
                    BodyDeclaration<?> produced = producedByDoc.get(docIndexFor(child, docRanges));
                    if (child instanceof Modifier modifier) {
                        BodyDeclaration<?> target = produced instanceof NodeWithModifiers<?> ? produced : next;
                        if (target instanceof NodeWithModifiers<?> nodeWithModifiers) {
                            nodeWithModifiers.getModifiers().add(modifier);
                        } else {
                            reporter.report(child, "JML modifier does not refer to any construct.");
                        }
                    } else if (child instanceof JmlContract contract) {
                        BodyDeclaration<?> target = produced instanceof NodeWithContracts<?> ? produced : next;
                        if (target instanceof NodeWithContracts<?> nodeWithContracts) {
                            nodeWithContracts.addContract(contract);
                        } else {
                            reporter.report(child, "JML contract without a method found.");
                        }
                    } else {
                        reporter.report(
                                child,
                                "JML construct " + child.getClass().getSimpleName()
                                        + " not supported at this position.");
                    }
                }
            }
            return n;
        }

        /**
         * Maps a parsed child back to the {@link JmlDoc} comment it came from. The sanitizer
         * keeps the original source positions, so a child's begin position lies inside its
         * comment's range. Returns {@code -1} when no range is available; all such children
         * then share one bucket, preserving the previous behaviour.
         */
        private static int docIndexFor(Node node, List<Range> docRanges) {
            Optional<Range> nodeRange = node.getRange();
            if (nodeRange.isEmpty()) {
                return -1;
            }
            Position begin = nodeRange.get().begin;
            for (int i = 0; i < docRanges.size(); i++) {
                Range docRange = docRanges.get(i);
                if (docRange != null && docRange.contains(begin)) {
                    return i;
                }
            }
            return -1;
        }

        @Override
        public Visitable visit(JmlDocType n, Void arg) {
            processedJmlDoc.add(n);
            ArbitraryNodeContainer t = parseJmlTypeLevel(n.getJmlComments());
            if (t != null) {
                setJmlTags(t);
                CompilationUnit parent = (CompilationUnit) n.getParentNode().get();
                NodeList<TypeDeclaration<?>> members = parent.getTypes();
                int pos = members.indexOf(n);
                assert pos >= 0;
                // Modifiers parsed from a type-level JML comment (e.g. math-mode pragmas like
                // `/*@ spec_bigint_math @*/`) apply to the following type declaration.
                TypeDeclaration<?> next = pos + 1 < members.size() ? members.get(pos + 1) : null;
                members.remove(pos);
                for (Node child : t.getChildren()) {
                    if (child instanceof ImportDeclaration) {
                        parent.addImport((ImportDeclaration) child);
                    } else if (child instanceof TypeDeclaration<?>) {
                        // A type-level JML doc may declare model types, e.g. `model class VVV {}`.
                        members.add(pos++, (TypeDeclaration<?>) child);
                    } else if (child instanceof Modifier) {
                        if (next != null) {
                            next.getModifiers().add((Modifier) child);
                        } else {
                            reporter.report(child, "JML modifier does not refer to any construct.");
                        }
                    } else if (child instanceof JmlDatatypeDeclaration) {
                        if (next != null) {
                            next.getMembers().add((JmlDatatypeDeclaration) child);
                        } else {
                            reporter.report(child, "JML datatype requires a following type declaration.");
                        }
                    } else {
                        reporter.report(child, "Not JML construct supported");
                    }
                }
            }
            return n;
        }

        @Override
        public Visitable visit(JmlQuantifiedVariable n, Void arg) {
            n.getInitializer()
                    .ifPresent(init -> reporter.report(
                            n, "A quantified binding with an iterable domain must not have an initializer."));
            n.getIterable().ifPresent(iterable -> {
                String boundName = n.getName().asString();
                for (NameExpr nameExpr : iterable.findAll(NameExpr.class)) {
                    if (nameExpr.getName().asString().equals(boundName)) {
                        reporter.report(
                                iterable, "The iterable domain must not reference the bound variable '%s'.", boundName);
                        break;
                    }
                }
            });
            return super.visit(n, arg);
        }

        @Override
        public BlockStmt visit(BlockStmt n, Void arg) {
            n.getContracts().accept(this, arg);
            for (int pos = 0; pos < n.getStatements().size(); pos++) {
                Statement s = n.getStatement(pos);
                if (s.isJmlDocStmt()) {
                    // TODO merge
                    pos = handleJmlStatementLevel(n, (JmlDocStmt) s, pos);
                    // assert !s.getParentNode().isPresent();
                } else {
                    s.accept(this, arg);
                }
            }
            handleRefiningBlocks(n.getStatements());
            n.getComment().ifPresent(l -> l.accept(this, arg));
            return n;
        }

        /**
         * Groups {@code //@ refining <contract> //@ begin ... //@ end} into a single
         * {@link JmlRefiningStmt} that carries the contract and the enclosed statements.
         */
        private void handleRefiningBlocks(NodeList<Statement> statements) {
            int i = 0;
            while (i < statements.size()) {
                Statement s = statements.get(i);
                if (s instanceof JmlRefiningStmt refining) {
                    if (refining.getStatements().isNonEmpty()) {
                        i++;
                        continue;
                    }
                    if (i + 1 >= statements.size() || !(statements.get(i + 1) instanceof JmlBeginStmt)) {
                        reporter.report(s, "A refining contract must be followed by a 'begin' marker.");
                        i++;
                        continue;
                    }
                    int depth = 0;
                    int end = -1;
                    for (int k = i + 1; k < statements.size(); k++) {
                        if (statements.get(k) instanceof JmlBeginStmt) {
                            depth++;
                        } else if (statements.get(k) instanceof JmlEndStmt) {
                            depth--;
                            if (depth == 0) {
                                end = k;
                                break;
                            }
                        }
                    }
                    if (end < 0) {
                        reporter.report(s, "Missing 'end' marker for this refining block.");
                        i++;
                        continue;
                    }
                    NodeList<Statement> body = new NodeList<>();
                    for (int k = i + 2; k < end; k++) {
                        body.add(statements.get(k));
                    }
                    for (int k = end; k >= i + 1; k--) {
                        statements.remove(k);
                    }
                    refining.setStatements(body);
                    handleRefiningBlocks(refining.getStatements());
                    i++;
                } else if (s instanceof JmlBeginStmt) {
                    reporter.report(s, "'begin' marker without a preceding refining contract.");
                    i++;
                } else if (s instanceof JmlEndStmt) {
                    reporter.report(s, "'end' marker without a matching 'begin' marker.");
                    i++;
                } else {
                    i++;
                }
            }
        }

        private int handleJmlStatementLevel(BlockStmt p, JmlDocStmt n, int pos) {
            processedJmlDoc.add(n);
            final int problemsBefore = problems.size();
            ArbitraryNodeContainer t = parseJmlMethodLevel(n.getJmlComments());
            if (t == null) {
                String s = sanitizer.asString(n.getJmlComments());
                List<Node> classLevelDeclarations = extractMisplacedJmlClassLevelDeclarations(s);
                if (!classLevelDeclarations.isEmpty()) {
                    // The JML comment contains syntactically valid class-level declarations
                    // (model method, model/ghost field, represents clause, invariant, lemma, ...),
                    // which are not allowed inside a method body. The raw method-level parse
                    // errors they triggered are misleading here, so drop them and keep only the
                    // targeted diagnostics.
                    while (problems.size() > problemsBefore) {
                        problems.remove(problems.size() - 1);
                    }
                    for (Node declaration : classLevelDeclarations) {
                        reporter.report(n, jmlClassLevelKind(declaration) + " is not allowed within methods.");
                    }
                } else {
                    reporter.report(n, "Could not handle the JML comment.\n---\n" + s + "\n---\n");
                }
                return pos;
            }
            setJmlTags(t);
            pos = pos + 1;
            // possible the next statement after the given comment
            @Nullable Statement nextStatement = pos < p.getStatements().size() ? p.getStatement(pos) : null;
            // ignore LabeledStatements
            if (nextStatement != null) {
                while (nextStatement.isLabeledStmt())
                    nextStatement = nextStatement.asLabeledStmt().getStatement();
            }
            // Positon to insert new statements
            int insertPosition = pos;
            for (Node child : t.getChildren()) {
                if (child instanceof JmlStatement) {
                    p.getStatements().add(insertPosition++, (JmlStatement) child);
                } else if (child instanceof Modifier) {
                    if (nextStatement == null) {
                        reporter.report(
                                child, "You passed a modifier but there is following " + "statement to carry it.");
                    } else {
                        try {
                            ((NodeWithModifiers<?>) nextStatement)
                                    .getModifiers()
                                    .add((Modifier) child);
                        } catch (ClassCastException e) {
                            reporter.report(
                                    nextStatement,
                                    "You passed a JML modifier but the following "
                                            + "statement is not able to carry modifiers. "
                                            + nextStatement.getMetaModel().getTypeName());
                        }
                    }
                } else if (child instanceof JmlContract) {
                    if (nextStatement == null) {
                        reporter.report(
                                child, "You passed a contract but there is following " + "statement to carry it.");
                    } else {
                        try {
                            ((NodeWithContracts<?>) nextStatement).addContract((JmlContract) child);
                        } catch (ClassCastException e) {
                            reporter.report(
                                    nextStatement,
                                    "You passed a JML contract but the following "
                                            + "statement is not able to carry contract. "
                                            + nextStatement.getMetaModel().getTypeName());
                        }
                    }
                } else {
                    reporter.report(child, "Not JML " + child.getMetaModel().getTypeName() + " construct supported");
                }
            }
            return insertPosition - 1;
        }

        /**
         * A JML comment inside a method body may still contain syntactically valid
         * <em>class-level</em> JML declarations (model methods, model/ghost fields,
         * represents clauses, invariants, lemmas, ...). JML does not allow such
         * declarations within methods — model/ghost members are class members. If the
         * comment content parses as class-level declarations only, return them so the
         * caller can report a targeted problem per declaration; return an empty list
         * otherwise.
         */
        private List<Node> extractMisplacedJmlClassLevelDeclarations(String content) {
            ParseResult<ArbitraryNodeContainer> classLevel = javaParser.parseJmlClassLevel(content);
            Optional<ArbitraryNodeContainer> result = classLevel.getResult();
            if (result.isEmpty()) {
                return List.of();
            }
            NodeList<Node> declarations = result.get().getChildren();
            if (declarations.isEmpty()
                    || declarations.stream().anyMatch(ch -> !(ch instanceof JmlClassLevelDeclaration))) {
                return List.of();
            }
            return declarations;
        }

        private static String jmlClassLevelKind(Node declaration) {
            if (declaration instanceof JmlMethodDeclaration method) {
                MethodDeclaration methodDeclaration = method.getMethodDeclaration();
                if (hasJmlModifier(methodDeclaration, Modifier.DefaultKeyword.JML_MODEL)) {
                    return "Model method " + methodDeclaration.getNameAsString();
                }
                if (hasJmlModifier(methodDeclaration, Modifier.DefaultKeyword.JML_GHOST)) {
                    return "Ghost method " + methodDeclaration.getNameAsString();
                }
            }
            if (declaration instanceof JmlFieldDeclaration field
                    && hasJmlModifier(field.getDecl(), Modifier.DefaultKeyword.JML_MODEL)) {
                String names = field.getDecl().getVariables().stream()
                        .map(VariableDeclarator::getNameAsString)
                        .collect(Collectors.joining(", "));
                return "Model field " + names;
            }
            return "Class-level JML declaration " + declaration.getMetaModel().getTypeName();
        }

        private static boolean hasJmlModifier(NodeWithModifiers<?> node, Modifier.DefaultKeyword keyword) {
            return node.getModifiers().stream().anyMatch(mod -> mod.getKeyword() == keyword);
        }

        @Override
        public Visitable visit(Modifier n, Void arg) {
            if (n.getKeyword() instanceof JmlDocModifier) {
                handleModifier(n);
                return null;
            } else {
                return super.visit(n, arg);
            }
        }

        private void handleModifier(Modifier n) {
            JmlDocModifier doc = (JmlDocModifier) n.getKeyword();
            if (n.getParentNode().isPresent()) {
                processedJmlDoc.add(n);
                NodeWithModifiers<?> parent =
                        (NodeWithModifiers<?>) n.getParentNode().get();
                ArbitraryNodeContainer t = parseJmlModifierLevel(doc.getJmlComments());
                if (t == null) return;
                setJmlTags(t);
                for (Node child : t.getChildren()) {
                    if (child instanceof Modifier) {
                        parent.getModifiers().add((Modifier) child);
                    } else if (child instanceof AnnotationExpr) {
                        ((NodeWithAnnotations<?>) parent).addAnnotation((AnnotationExpr) child);
                    } else {
                        reporter.report(child, "JML not supported");
                    }
                }
            }
        }

        @Override
        public Visitable visit(LambdaExpr n, Void arg) {
            var docs = n.getJmlDocs();
            processedJmlDoc.addAll(docs);
            if (docs.isNonEmpty()) {
                var contracts = parseJmlLambdaContract(docs);
                for (var child : contracts.getChildren()) {
                    if (child instanceof JmlContract c) {
                        n.addContract(c);
                    }
                }
            }
            return super.visit(n, arg);
        }
    }
}
