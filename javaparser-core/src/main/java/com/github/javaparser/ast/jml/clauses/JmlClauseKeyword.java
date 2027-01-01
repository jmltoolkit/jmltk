/* This file is part of jmltoolkit project - https://github.com/jmltoolkit
 * jmltk is licensed under the Lesser GNU General Public License Version 2 and Apache License
 * SPDX-License-Identifier: LGPL-3.0-or-later Apache-2.0
 */
package com.github.javaparser.ast.jml.clauses;

import com.github.javaparser.GeneratedJavaParserConstants;
import com.github.javaparser.JavaToken;
import com.github.javaparser.ast.jml.JmlKeyword;

/**
 * Enumeration of the keywords that may introduce a JML clause, such as {@code requires},
 * {@code ensures}, {@code assignable}, {@code signals}, {@code signals_only}, {@code callable},
 * {@code diverges}, {@code invariant} and the loop contracts.
 *
 * @author Alexander Weigl
 * @version 1 (20.09.26)
 */
public enum JmlClauseKeyword implements JmlKeyword {
    ENSURES(GeneratedJavaParserConstants.ENSURES),
    ENSURES_FREE(GeneratedJavaParserConstants.ENSURES_FREE),
    ENSURES_REDUNDANTLY(GeneratedJavaParserConstants.ENSURES_REDUNDANTLY),
    REQUIRES(GeneratedJavaParserConstants.REQUIRES),
    REQUIRES_FREE(GeneratedJavaParserConstants.REQUIRES_FREE),
    REQUIRES_REDUNDANTLY(GeneratedJavaParserConstants.REQUIRES_REDUNDANTLY),
    DECREASES(GeneratedJavaParserConstants.DECREASES),
    MODIFIES(GeneratedJavaParserConstants.MODIFIES),
    MODIFIABLE(GeneratedJavaParserConstants.MODIFIABLE),
    ASSIGNABLE(GeneratedJavaParserConstants.ASSIGNABLE),
    ASSIGNABLE_FREE(GeneratedJavaParserConstants.ASSIGNABLE_FREE),
    ACCESSIBLE(GeneratedJavaParserConstants.ACCESSIBLE),
    PRE(GeneratedJavaParserConstants.PRE),
    POST(GeneratedJavaParserConstants.POST),
    PRE_REDUNDANTLY(GeneratedJavaParserConstants.PRE_REDUNDANTLY),
    POST_REDUNDANTLY(GeneratedJavaParserConstants.POST_REDUNDANTLY),
    MAINTAINING(GeneratedJavaParserConstants.MAINTAINING),
    MAINTAINING_REDUNDANTLY(GeneratedJavaParserConstants.MAINTAINING_REDUNDANTLY),
    DECREASING(GeneratedJavaParserConstants.DECREASING),
    DECREASING_REDUNDANTLY(GeneratedJavaParserConstants.DECREASING_REDUNDANTLY),
    DECREASES_REDUNDANTLY(GeneratedJavaParserConstants.DECREASES_REDUNDANTLY),
    LOOP_INVARIANT(GeneratedJavaParserConstants.LOOP_INVARIANT),
    LOOP_INVARIANT_FREE(GeneratedJavaParserConstants.LOOP_INVARIANT_FREE),
    LOOP_INVARIANT_REDUNDANTLY(GeneratedJavaParserConstants.LOOP_INVARIANT_REDUNDANTLY),
    MEASURED_BY(GeneratedJavaParserConstants.MEASURED_BY),
    RETURNS(GeneratedJavaParserConstants.RETURNS),
    RETURNS_REDUNDANTLY(GeneratedJavaParserConstants.RETURNS_REDUNDANTLY),
    BREAKS(GeneratedJavaParserConstants.BREAKS),
    BREAKS_REDUNDANTLY(GeneratedJavaParserConstants.BREAKS_REDUNDANTLY),
    CONTINUES(GeneratedJavaParserConstants.CONTINUES),
    CONTINUES_REDUNDANTLY(GeneratedJavaParserConstants.CONTINUES_REDUNDANTLY),
    OLD(GeneratedJavaParserConstants.OLD),
    FORALL(GeneratedJavaParserConstants.FORALL),
    SIGNALS(GeneratedJavaParserConstants.SIGNALS),
    SIGNALS_REDUNDANTLY(GeneratedJavaParserConstants.SIGNALS_REDUNDANTLY),
    SIGNALS_ONLY(GeneratedJavaParserConstants.SIGNALS_ONLY),
    WHEN(GeneratedJavaParserConstants.WHEN),
    WORKING_SPACE(GeneratedJavaParserConstants.WORKING_SPACE),
    WORKING_SPACE_REDUNDANTLY(GeneratedJavaParserConstants.WORKING_SPACE_REDUNDANTLY),
    CAPTURES(GeneratedJavaParserConstants.CAPTURES),
    CAPTURES_REDUNDANTLY(GeneratedJavaParserConstants.CAPTURES_REDUNDANTLY),
    INITIALLY(GeneratedJavaParserConstants.INITIALLY),
    INVARIANT_REDUNDANTLY(GeneratedJavaParserConstants.INVARIANT_REDUNDANTLY),
    INVARIANT(GeneratedJavaParserConstants.INVARIANT),
    ASSIGNABLE_REDUNDANTLY(GeneratedJavaParserConstants.ASSIGNABLE_REDUNDANTLY),
    MODIFIABLE_REDUNDANTLY(GeneratedJavaParserConstants.MODIFIABLE_REDUNDANTLY),
    MODIFIES_REDUNDANTLY(GeneratedJavaParserConstants.MODIFIES_REDUNDANTLY),
    CALLABLE(GeneratedJavaParserConstants.CALLABLE),
    CALLABLE_REDUNDANTLY(GeneratedJavaParserConstants.CALLABLE_REDUNDANTLY),
    DIVERGES(GeneratedJavaParserConstants.DIVERGES),
    DIVERGES_REDUNDANTLY(GeneratedJavaParserConstants.DIVERGES_REDUNDANTLY),
    DURATION(GeneratedJavaParserConstants.DURATION),
    DURATION_REDUNDANTLY(GeneratedJavaParserConstants.DURATION_REDUNDANTLY),
    // Information Flow
    DETERMINES(GeneratedJavaParserConstants.DETERMINES),
    LOOP_DETERMINES(GeneratedJavaParserConstants.LOOP_DETERMINES),
    SEPARATES(GeneratedJavaParserConstants.SEPARATES),
    LOOP_SEPARATES(GeneratedJavaParserConstants.LOOP_SEPARATES),
    NONE(-1);

    public final String jmlSymbol;

    private final int tokenType;

    JmlClauseKeyword(int tokenType) {
        this.tokenType = tokenType;
        jmlSymbol = name().toLowerCase(java.util.Locale.ROOT);
    }

    JmlClauseKeyword(String jmlSymbol, int tokenType) {
        this.jmlSymbol = jmlSymbol;
        this.tokenType = tokenType;
    }

    @Override
    public String jmlSymbol() {
        return jmlSymbol;
    }

    public int getTokenType() {
        return tokenType;
    }

    public static JmlClauseKeyword getKindByToken(JavaToken token) {
        for (JmlClauseKeyword it : JmlClauseKeyword.values()) {
            if (it.jmlSymbol.equals(token.getText())) {
                return it;
            }
        }
        throw new IllegalArgumentException("Could not find clause kind for: " + token.getText());
    }
}
