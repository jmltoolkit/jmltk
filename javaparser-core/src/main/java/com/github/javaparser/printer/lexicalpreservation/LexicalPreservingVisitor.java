/* This file is part of jmltoolkit project - https://github.com/jmltoolkit
 * jmltk is licensed under the Lesser GNU General Public License Version 2 and Apache License
 * SPDX-License-Identifier: LGPL-3.0-or-later Apache-2.0
 */
package com.github.javaparser.printer.lexicalpreservation;

import static com.github.javaparser.GeneratedJavaParserConstants.MINUS;
import static com.github.javaparser.GeneratedJavaParserConstants.PLUS;

import java.io.StringWriter;

public class LexicalPreservingVisitor {

    private StringWriter writer;

    private TokenTextElement previous;

    public LexicalPreservingVisitor() {
        this(new StringWriter());
    }

    public LexicalPreservingVisitor(StringWriter writer) {
        this.writer = writer;
    }

    public void visit(ChildTextElement child) {
        child.accept(this);
    }

    public void visit(TokenTextElement token) {
        String text = token.getText();
        if (previous != null
                && ((previous.isToken(PLUS) && text.startsWith("+"))
                        || (previous.isToken(MINUS) && text.startsWith("-")))) {
            // Preserve token boundaries introduced by AST edits, not individual characters.
            writer.append(' ');
        }
        writer.append(text);
        if (!text.isEmpty()) {
            previous = token;
        }
    }

    @Override
    public String toString() {
        return writer.toString();
    }
}
