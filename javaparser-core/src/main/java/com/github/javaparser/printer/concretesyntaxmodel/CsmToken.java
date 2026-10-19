/* This file is part of jmltoolkit project - https://github.com/jmltoolkit
 * jmltk is licensed under the Lesser GNU General Public License Version 2 and Apache License
 * SPDX-License-Identifier: LGPL-3.0-or-later Apache-2.0
 */
package com.github.javaparser.printer.concretesyntaxmodel;

import com.github.javaparser.GeneratedJavaParserConstants;
import com.github.javaparser.TokenTypes;
import com.github.javaparser.ast.Node;
import com.github.javaparser.printer.SourcePrinter;
import com.github.javaparser.printer.lexicalpreservation.TextElement;
import com.github.javaparser.printer.lexicalpreservation.TokenTextElement;
import com.github.javaparser.utils.LineSeparator;

import static com.github.javaparser.TokenTypes.isEndOfLineToken;
import static com.github.javaparser.TokenTypes.isWhitespaceButNotEndOfLine;

public class CsmToken implements CsmElement {

    private final int tokenType;

    private String content;

    public int getTokenType() {
        return tokenType;
    }

    public String getContent() {
        return content;
    }

    public CsmToken(int tokenType) {
        this.tokenType = tokenType;
        this.content = GeneratedJavaParserConstants.tokenImage[tokenType];
        if (content.startsWith("\"")) {
            content = content.substring(1, content.length() - 1);
        }
        // Replace "raw" values with escaped textual counterparts (e.g. newlines {@code \r\n})
        // and "placeholder" values ({@code <SPACE>}) with their textual counterparts
        if (isEndOfLineToken(tokenType)) {
            // Use the unescaped version
            content = LineSeparator.lookupEscaped(this.content).get().asRawString();
        } else if (isWhitespaceButNotEndOfLine(tokenType)) {
            content = " ";
        }
    }

    public CsmToken(int tokenType, String content) {
        this.tokenType = tokenType;
        this.content = content;
    }

    @Override
    public void prettyPrint(Node node, SourcePrinter printer) {
        if (isEndOfLineToken(tokenType)) {
            printer.println();
        } else {
            printer.print(getContent());
        }
    }

    @Override
    public String toString() {
        return String.format("%s(property:%s)", this.getClass().getSimpleName(), content);
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (o == null || getClass() != o.getClass()) return false;
        CsmToken csmToken = (CsmToken) o;
        if (tokenType != csmToken.tokenType) return false;
        if (content != null ? !content.equals(csmToken.content) : csmToken.content != null) return false;
        return true;
    }

    @Override
    public int hashCode() {
        int result = tokenType;
        result = 31 * result + (content != null ? content.hashCode() : 0);
        return result;
    }

    public boolean isWhiteSpace() {
        return TokenTypes.isWhitespace(tokenType);
    }

    public boolean isWhiteSpaceNotEol() {
        return isWhiteSpace() && !isNewLine();
    }

    public boolean isNewLine() {
        return TokenTypes.isEndOfLineToken(tokenType);
    }

    /*
     * Verifies if the content of the {@code CsmElement} is the same as the provided {@code TextElement}.
     * An end of line corresponds to any end of line: the CSM uses the system line separator by default, which may
     * differ from the one of the source code (e.g. "\r\n" on Windows for a source written with "\n"). Comparing their
     * contents would make the correspondence depend on the operating system.
     */
    @Override
    public boolean isCorrespondingElement(TextElement textElement) {
        if (!(textElement instanceof TokenTextElement)) {
            return false;
        }
        TokenTextElement tokenTextElement = (TokenTextElement) textElement;
        if (isNewLine()) {
            return tokenTextElement.isNewline();
        }
        return tokenTextElement.getTokenKind() == getTokenType()
                && tokenTextElement.getText().equals(getContent());
    }
}
