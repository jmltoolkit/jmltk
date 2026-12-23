/* This file is part of jmltoolkit project - https://github.com/jmltoolkit
 * jmltk is licensed under the Lesser GNU General Public License Version 2 and Apache License
 * SPDX-License-Identifier: LGPL-3.0-or-later Apache-2.0
 */
package com.github.javaparser;

import com.github.javaparser.ast.CompilationUnit;
import com.github.javaparser.ast.Modifier;
import com.github.javaparser.ast.Node;
import com.github.javaparser.ast.comments.Comment;
import com.github.javaparser.ast.comments.LineComment;
import com.github.javaparser.utils.PositionUtils;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Iterator;
import java.util.List;
import java.util.TreeSet;

import static com.github.javaparser.ast.Node.NODE_BY_BEGIN_POSITION;

/**
 * Assigns comments to nodes of the AST.
 *
 * @author Sebastian Kuerten
 * @author Júlio Vilmar Gesser
 */
class CommentsInserter {

    private final ParserConfiguration configuration;

    CommentsInserter(ParserConfiguration configuration) {
        this.configuration = configuration;
    }

    /**
     * Comments are attributed to the thing they comment and are removed from
     * the comments.
     */
    private void insertComments(CompilationUnit cu, TreeSet<Comment> comments) {
        if (comments.isEmpty()) return;
        /* I should sort all the direct children and the comments, if a comment
        is the first thing then it is a comment to the CompilationUnit */
        // FIXME if there is no package it could be also a comment to the following class...
        // so I could use some heuristics in these cases to distinguish the two
        // cases
        List<Node> children = cu.getChildNodes();
        Comment firstComment = comments.iterator().next();
        if (cu.getPackageDeclaration().isPresent()
                && (children.isEmpty()
                        || PositionUtils.areInOrder(
                                firstComment, cu.getPackageDeclaration().get()))) {
            cu.setComment(firstComment);
            comments.remove(firstComment);
        }
    }

    /**
     * This method try to attributes the nodes received to child of the node. It
     * returns the node that were not attributed.
     */
    void insertComments(Node node, TreeSet<Comment> commentsToAttribute) {
        if (commentsToAttribute.isEmpty()) return;
        if (node instanceof CompilationUnit) {
            insertComments((CompilationUnit) node, commentsToAttribute);
        }
        /* the comment can...
        1) be inside one of the children, then the comment should be associated to this child
        2) be outside all children. They could be preceding nothing, a comment or a child.
           If they preceed a child they are assigned to it, otherwise they remain "orphans"
        */
        // Never attribute comments to modifiers.
        List<Node> children = new ArrayList<>();
        for (Node child : node.getChildNodes()) {
            if (!(child instanceof Modifier)) {
                children.add(child);
            }
        }
        boolean ignoreAnnotations = configuration.isIgnoreAnnotationsWhenAttributingComments();
        distributeCommentsToChildren(children, commentsToAttribute, ignoreAnnotations);
        attributeLineCommentsOnSameLine(commentsToAttribute, children);
        /* if a comment is on the line right before a node it should belong
        to that node*/
        if (!commentsToAttribute.isEmpty()) {
            Comment first = commentsToAttribute.first();
            if (commentIsOnNextLine(node, first)) {
                node.setComment(first);
                commentsToAttribute.remove(first);
            }
        }
        /* at this point I create an ordered list of all remaining comments and
        children */
        Comment previousComment = null;
        List<Node> childrenAndComments = new ArrayList<>(children.size() + commentsToAttribute.size());
        // Avoid attributing comments to a meaningless container.
        childrenAndComments.addAll(children);
        childrenAndComments.addAll(commentsToAttribute);
        PositionUtils.sortByBeginPosition(childrenAndComments, ignoreAnnotations);
        for (Node thing : childrenAndComments) {
            if (thing instanceof Comment) {
                previousComment = (Comment) thing;
                if (!previousComment.isOrphan()) {
                    previousComment = null;
                }
            } else {
                if (previousComment != null && !thing.getComment().isPresent()) {
                    if (!configuration.isDoNotAssignCommentsPrecedingEmptyLines()
                            || !thereAreLinesBetween(previousComment, thing)) {
                        thing.setComment(previousComment);
                        commentsToAttribute.remove(previousComment);
                        previousComment = null;
                    }
                }
            }
        }
        // all the remaining are orphan nodes
        for (Comment c : commentsToAttribute) {
            if (c.isOrphan()) {
                node.addOrphanComment(c);
            }
        }
    }

    private void distributeCommentsToChildren(
            List<Node> children, TreeSet<Comment> commentsToAttribute, boolean ignoreAnnotations) {
        if (children.isEmpty() || commentsToAttribute.isEmpty()) {
            return;
        }
        List<Node> rangedChildren = new ArrayList<>(children.size());
        for (Node child : children) {
            if (child.hasRange()) {
                rangedChildren.add(child);
            }
        }
        if (rangedChildren.isEmpty()) {
            return;
        }
        if (rangedChildren.size() > 1) {
            PositionUtils.sortByBeginPosition(rangedChildren);
        }
        boolean disjoint = true;
        for (int i = 1; i < rangedChildren.size(); i++) {
            Position previousEnd = rangedChildren.get(i - 1).getRange().get().end;
            Position currentBegin = rangedChildren.get(i).getRange().get().begin;
            if (previousEnd.compareTo(currentBegin) >= 0) {
                disjoint = false;
                break;
            }
        }
        if (!disjoint) {
            distributeCommentsToOverlappingChildren(children, commentsToAttribute, ignoreAnnotations);
            return;
        }

        Iterator<Comment> iterator = commentsToAttribute.iterator();
        int nextChild = 0;
        int currentChildIndex = -1;
        TreeSet<Comment> commentsForCurrentChild = null;
        while (iterator.hasNext()) {
            Comment comment = iterator.next();
            if (!comment.hasRange()) {
                continue;
            }
            Position commentBegin = comment.getRange().get().begin;
            while (nextChild < rangedChildren.size()
                    && rangedChildren.get(nextChild).getRange().get().end.compareTo(commentBegin) < 0) {
                nextChild++;
            }
            if (nextChild >= rangedChildren.size()) {
                break;
            }
            Node child = rangedChildren.get(nextChild);
            if (PositionUtils.nodeContains(child, comment, ignoreAnnotations)) {
                if (commentsForCurrentChild == null) {
                    commentsForCurrentChild = new TreeSet<>(NODE_BY_BEGIN_POSITION);
                    currentChildIndex = nextChild;
                } else if (currentChildIndex != nextChild) {
                    insertComments(rangedChildren.get(currentChildIndex), commentsForCurrentChild);
                    commentsForCurrentChild = new TreeSet<>(NODE_BY_BEGIN_POSITION);
                    currentChildIndex = nextChild;
                }
                commentsForCurrentChild.add(comment);
                iterator.remove();
            }
        }
        if (commentsForCurrentChild != null) {
            insertComments(rangedChildren.get(currentChildIndex), commentsForCurrentChild);
        }
    }

    private void distributeCommentsToOverlappingChildren(
            List<Node> children, TreeSet<Comment> commentsToAttribute, boolean ignoreAnnotations) {
        for (Node child : children) {
            // Some child nodes of a compact class declaration may not have a range, so first check that the child
            // in question does have a range.
            if (!child.hasRange()) {
                continue;
            }
            TreeSet<Comment> commentsInsideChild = null;
            for (Iterator<Comment> iterator = commentsToAttribute.iterator(); iterator.hasNext(); ) {
                Comment comment = iterator.next();
                if (comment.hasRange() && PositionUtils.nodeContains(child, comment, ignoreAnnotations)) {
                    if (commentsInsideChild == null) {
                        commentsInsideChild = new TreeSet<>(NODE_BY_BEGIN_POSITION);
                    }
                    commentsInsideChild.add(comment);
                    iterator.remove();
                }
            }
            if (commentsInsideChild != null) {
                insertComments(child, commentsInsideChild);
            }
        }
    }

    private void attributeLineCommentsOnSameLine(TreeSet<Comment> commentsToAttribute, List<Node> children) {
        if (commentsToAttribute.isEmpty() || children.isEmpty()) {
            return;
        }
        /* I can attribute in line comments to elements preceeding them, if
        there is something contained in their line */
        for (Iterator<Comment> iterator = commentsToAttribute.iterator(); iterator.hasNext(); ) {
            Comment comment = iterator.next();
            if (!comment.hasRange() || !comment.isLineComment()) {
                continue;
            }
            int commentLine = comment.getRange().get().begin.line;
            LineComment lineComment = null;
            boolean attributed = false;
            for (Node child : children) {
                if (!child.hasRange()) {
                    continue;
                }
                if (child.getRange().get().end.line == commentLine) {
                    if (lineComment == null) {
                        lineComment = comment.asLineComment();
                    }
                    if (attributeLineCommentToNodeOrChild(child, lineComment)) {
                        attributed = true;
                    }
                }
            }
            if (attributed) {
                iterator.remove();
            }
        }
    }

    private boolean attributeLineCommentToNodeOrChild(Node node, LineComment lineComment) {
        if (!node.hasRange() || !lineComment.hasRange()) {
            return false;
        }
        Range nodeRange = node.getRange().get();
        Range commentRange = lineComment.getRange().get();
        int commentLine = commentRange.begin.line;
        // The node start and end at the same line as the comment,
        // let's give to it the comment
        if (nodeRange.begin.line == commentLine && !node.getComment().isPresent()) {
            if (!(node instanceof Comment)) {
                node.setComment(lineComment);
            }
            return true;
        }
        // try with all the children, sorted by reverse position (so the
        // first one is the nearest to the comment
        List<Node> children = node.getChildNodes();
        if (children.isEmpty()) {
            return false;
        }
        List<Node> sortedChildren = new ArrayList<>(children);
        PositionUtils.sortByBeginPosition(sortedChildren);
        Collections.reverse(sortedChildren);
        for (Node child : sortedChildren) {
            if (!child.hasRange()) {
                continue;
            }
            Range childRange = child.getRange().get();
            if (childRange.begin.line > commentLine || childRange.end.line < commentLine) {
                continue;
            }
            if (attributeLineCommentToNodeOrChild(child, lineComment)) {
                return true;
            }
        }
        return false;
    }

    private boolean thereAreLinesBetween(Node a, Node b) {
        if (!a.hasRange() || !b.hasRange()) {
            return true;
        }
        if (!PositionUtils.areInOrder(a, b)) {
            return thereAreLinesBetween(b, a);
        }
        int endOfA = a.getEnd().get().line;
        return b.getBegin().get().line > endOfA + 1;
    }

    private boolean commentIsOnNextLine(Node a, Comment c) {
        if (!c.hasRange() || !a.hasRange()) return false;
        return c.getRange().get().end.line + 1 == a.getRange().get().begin.line;
    }
}
