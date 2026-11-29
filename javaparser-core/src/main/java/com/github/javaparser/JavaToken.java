/* This file is part of jmltoolkit project - https://github.com/jmltoolkit
 * jmltk is licensed under the Lesser GNU General Public License Version 2 and Apache License
 * SPDX-License-Identifier: LGPL-3.0-or-later Apache-2.0
 */
package com.github.javaparser;

import com.github.javaparser.ast.Generated;
import com.github.javaparser.utils.LineSeparator;

import java.util.List;
import java.util.Optional;

import static com.github.javaparser.utils.CodeGenerationUtils.f;
import static com.github.javaparser.utils.Utils.assertNotNull;

/**
 * A token from a parsed source file.
 * (Awkwardly named "Java"Token since JavaCC already generates an internal class Token.)
 * It is a node in a double linked list called token list.
 */
public class JavaToken {

    public static final JavaToken INVALID = new JavaToken();

    private Range range;

    private int kind;

    private String text;

    private JavaToken previousToken = null;

    private JavaToken nextToken = null;

    private JavaToken() {
        this(null, 0, "INVALID", null, null);
    }

    public JavaToken(int kind, String text) {
        this(null, kind, text, null, null);
    }

    JavaToken(Token token, List<JavaToken> tokens) {
        // You could be puzzled by the following lines
        //
        // The reason why these lines are necessary is the fact that Java is ambiguous. There are cases where the
        // sequence of characters ">>>" and ">>" should be recognized as the single tokens ">>>" and ">>". In other
        // cases however we want to split those characters in single GT tokens (">").
        //
        // For example, in expressions ">>" and ">>>" are valid, while when defining types we could have this:
        //
        // List<List<Set<String>>>>
        //
        // You can see that the sequence ">>>>" should be interpreted as four consecutive ">" tokens closing a type
        // parameter list.
        //
        // The JavaCC handle this case by first recognizing always the longest token, and then depending on the context
        // putting back the unused chars in the stream. However in those cases the token provided is invalid: it has an
        // image corresponding to the text originally recognized, without considering that after some characters could
        // have been put back into the stream.
        //
        // So in the case of:
        //
        // List<List<Set<String>>>>
        // ___   -> recognized as ">>>", then ">>" put back in the stream but Token(type=GT, image=">>>") passed to this
        // class
        // ___  -> recognized as ">>>", then ">>" put back in the stream but Token(type=GT, image=">>>") passed to this
        // class
        // __  -> recognized as ">>", then ">" put back in the stream but Token(type=GT, image=">>") passed to this
        // class
        // _  -> Token(type=GT, image=">") good!
        //
        // So given the image could be wrong but the type is correct, we look at the type of the token and we fix
        // the image. Everybody is happy and we can keep this horrible thing as our little secret.
        Range range = Range.range(token.beginLine, token.beginColumn, token.endLine, token.endColumn);
        String text = token.image;
        if (token.kind == GeneratedJavaParserConstants.GT) {
            range = Range.range(token.beginLine, token.beginColumn, token.endLine, token.beginColumn);
            text = ">";
        } else if (token.kind == GeneratedJavaParserConstants.RSIGNEDSHIFT) {
            range = Range.range(token.beginLine, token.beginColumn, token.endLine, token.beginColumn + 1);
            text = ">>";
        }
        this.range = range;
        this.kind = token.kind;
        this.text = text;
        if (!tokens.isEmpty()) {
            final JavaToken previousToken = tokens.get(tokens.size() - 1);
            this.previousToken = previousToken;
            previousToken.nextToken = this;
        } else {
            previousToken = null;
        }
    }

    /**
     * Create a token of a certain kind.
     */
    public JavaToken(int kind) {
        String content = GeneratedJavaParserConstants.tokenImage[kind];
        if (content.startsWith("\"")) {
            content = content.substring(1, content.length() - 1);
        }
        if (TokenTypes.isEndOfLineToken(kind)) {
            content = LineSeparator.SYSTEM.asRawString();
        } else if (TokenTypes.isWhitespace(kind)) {
            content = " ";
        }
        this.kind = kind;
        this.text = content;
    }

    public JavaToken(Range range, int kind, String text, JavaToken previousToken, JavaToken nextToken) {
        assertNotNull(text);
        this.range = range;
        this.kind = kind;
        this.text = text;
        this.previousToken = previousToken;
        this.nextToken = nextToken;
    }

    public Optional<Range> getRange() {
        return Optional.ofNullable(range);
    }

    /*
     * Returns true if the token has a range
     */
    public boolean hasRange() {
        return getRange().isPresent();
    }

    public int getKind() {
        return kind;
    }

    void setKind(int kind) {
        this.kind = kind;
    }

    public String getText() {
        return text;
    }

    public Optional<JavaToken> getNextToken() {
        return Optional.ofNullable(nextToken);
    }

    public Optional<JavaToken> getPreviousToken() {
        return Optional.ofNullable(previousToken);
    }

    public void setRange(Range range) {
        this.range = range;
    }

    public void setText(String text) {
        this.text = text;
    }

    public String asString() {
        return text;
    }

    /**
     * @return the token range that goes from the beginning to the end of the token list this token is a part of.
     */
    public TokenRange toTokenRange() {
        return new TokenRange(findFirstToken(), findLastToken());
    }

    @Override
    public String toString() {
        String text = getText()
                .replace("\n", "\\n")
                .replace("\r", "\\r")
                .replace("\r\n", "\\r\\n")
                .replace("\t", "\\t");
        return f(
                "\"%s\"   <%s>   %s",
                text, getKind(), getRange().map(Range::toString).orElse("(?)-(?)"));
    }

    /**
     * Used by the parser while constructing nodes. No tokens should be invalid when the parser is done.
     */
    public boolean valid() {
        return !invalid();
    }

    /**
     * Used by the parser while constructing nodes. No tokens should be invalid when the parser is done.
     */
    public boolean invalid() {
        return this == INVALID;
    }

    public enum Category {
        WHITESPACE_NO_EOL,
        EOL,
        COMMENT,
        IDENTIFIER,
        KEYWORD,
        LITERAL,
        SEPARATOR,
        OPERATOR;

        public boolean isWhitespaceOrComment() {
            return isWhitespace() || this == COMMENT;
        }

        public boolean isWhitespace() {
            return this == WHITESPACE_NO_EOL || this == EOL;
        }

        public boolean isEndOfLine() {
            return this == EOL;
        }

        public boolean isComment() {
            return this == COMMENT;
        }

        public boolean isWhitespaceButNotEndOfLine() {
            return this == WHITESPACE_NO_EOL;
        }

        public boolean isIdentifier() {
            return this == IDENTIFIER;
        }

        public boolean isKeyword() {
            return this == KEYWORD;
        }

        public boolean isLiteral() {
            return this == LITERAL;
        }

        public boolean isSeparator() {
            return this == SEPARATOR;
        }

        public boolean isOperator() {
            return this == OPERATOR;
        }
    }

    @Generated("com.github.javaparser.generator.core.other.TokenKindGenerator")
    public enum Kind {
        EOF(0),
        SPACE(1),
        WINDOWS_EOL(2),
        UNIX_EOL(3),
        OLD_MAC_EOL(4),
        INVARIANT(5),
        INVARIANT_FREE(6),
        ABRUPT_BEHAVIOR(7),
        ABRUPT_BEHAVIOUR(8),
        MODEL_BEHAVIOR(9),
        MODEL_BEHAVIOUR(10),
        ACCESSIBLE(11),
        ACCESSIBLE_REDUNDANTLY(12),
        ALSO(13),
        ANTIVALENCE(14),
        JML_ASSERT(15),
        ASSERT_REDUNDANTLY(16),
        ASSIGNABLE(17),
        ASSIGNABLE_FREE(18),
        ASSIGNABLE_REDUNDANTLY(19),
        ASSUME(20),
        ASSUME_REDUNDANTLY(21),
        AXIOM(22),
        PREDICATE(23),
        LEMMA(24),
        BEHAVIOR(25),
        BEHAVIOUR(26),
        BIGINT(27),
        BIGINT_MATH(28),
        BREAKS(29),
        BREAKS_REDUNDANTLY(30),
        BREAK_BEHAVIOR(31),
        BREAK_BEHAVIOUR(32),
        CALLABLE(33),
        CALLABLE_REDUNDANTLY(34),
        CAPTURES(35),
        CAPTURES_REDUNDANTLY(36),
        CHOOSE(37),
        CHOOSE_IF(38),
        CODE(39),
        CODE_BIGINT_MATH(40),
        CODE_JAVA_MATH(41),
        CODE_SAFE_MATH(42),
        IMMUTABLE(43),
        CONSTRAINT(44),
        CONSTRAINT_REDUNDANTLY(45),
        CONSTRUCTOR(46),
        CONTINUES(47),
        CONTINUES_REDUNDANTLY(48),
        CONTINUE_BEHAVIOR(49),
        CONTINUE_BEHAVIOUR(50),
        DECLASSIFIES(51),
        DECREASES(52),
        DECREASES_REDUNDANTLY(53),
        DECREASING(54),
        DECREASING_REDUNDANTLY(55),
        DETERMINES(56),
        LOOP_DETERMINES(57),
        SEPARATES(58),
        LOOP_SEPARATES(59),
        NEW_OBJECTS(60),
        BY(61),
        DIVERGES(62),
        DIVERGES_REDUNDANTLY(63),
        DURATION(64),
        DURATION_REDUNDANTLY(65),
        ENSURES(66),
        ENSURES_REDUNDANTLY(67),
        ENSURES_FREE(68),
        REQUIRES_FREE(69),
        EQUIVALENCE(70),
        IMPLICATION(71),
        IMPLICATION_BACKWARD(72),
        ERASES(73),
        EXAMPLE(74),
        EXCEPTIONAL_BEHAVIOR(75),
        EXCEPTIONAL_BEHAVIOUR(76),
        EXCEPTIONAL_EXAMPLE(77),
        EXISTS(78),
        EXSURES(79),
        EXSURES_REDUNDANTLY(80),
        EXTRACT(81),
        FIELD(82),
        FORALLQ(83),
        LET(84),
        FORALL(85),
        FOR_EXAMPLE(86),
        PEER(87),
        REP(88),
        READ_ONLY(89),
        BEGIN(90),
        END(91),
        HELPER(92),
        HENCE_BY(93),
        HENCE_BY_REDUNDANTLY(94),
        IMPLIES_THAT(95),
        IN(96),
        INITIALIZER(97),
        INITIALLY(98),
        INSTANCE(99),
        TWO_STATE(100),
        NO_STATE(101),
        NON_NULL_BY_DEFAULT(102),
        INVARIANT_REDUNDANTLY(103),
        IN_REDUNDANTLY(104),
        JAVA_MATH(105),
        LBLNEG(106),
        LBLPOS(107),
        LBL(108),
        LOOP_CONTRACT(109),
        LOOP_INVARIANT(110),
        LOOP_INVARIANT_FREE(111),
        LOOP_INVARIANT_REDUNDANTLY(112),
        MAINTAINING(113),
        MAINTAINING_REDUNDANTLY(114),
        MAPS(115),
        MAPS_REDUNDANTLY(116),
        MAX(117),
        MEASURED_BY(118),
        ESC_MEASURED_BY(119),
        MEASURED_BY_REDUNDANTLY(120),
        METHOD(121),
        MIN(122),
        MODEL_PROGRAM(123),
        MODIFIABLE(124),
        MODIFIABLE_REDUNDANTLY(125),
        LOOP_MODIFIES(126),
        MODIFIES(127),
        MODIFIES_REDUNDANTLY(128),
        MONITORED(129),
        MONITORS_FOR(130),
        NESTED_CONTRACT_END(131),
        NESTED_CONTRACT_START(132),
        NONNULLELEMENTS(133),
        NON_NULL(134),
        NORMAL_BEHAVIOR(135),
        NORMAL_BEHAVIOUR(136),
        FEASIBLE_BEHAVIOR(137),
        FEASIBLE_BEHAVIOUR(138),
        NORMAL_EXAMPLE(139),
        NOWARN(140),
        NOWARN_OP(141),
        NULLABLE(142),
        NULLABLE_BY_DEFAULT(143),
        NUM_OF(144),
        OLD(145),
        OR(146),
        POST(147),
        POST_REDUNDANTLY(148),
        PRE_ESC(149),
        PRE(150),
        PRE_REDUNDANTLY(151),
        PRODUCT(152),
        PURE(153),
        READABLE(154),
        REFINING(155),
        REPRESENTS(156),
        REPRESENTS_REDUNDANTLY(157),
        REQUIRES_REDUNDANTLY(158),
        RESULT(159),
        RETURNS(160),
        RETURNS_REDUNDANTLY(161),
        RETURN_BEHAVIOR(162),
        BACKARROW(163),
        RETURN_BEHAVIOUR(164),
        SAFE_MATH(165),
        SET(166),
        SIGNALS(167),
        SIGNALS_ONLY(168),
        SIGNALS_ONLY_REDUNDANTLY(169),
        SIGNALS_REDUNDANTLY(170),
        SPEC_BIGINT_MATH(171),
        SPEC_JAVA_MATH(172),
        SPEC_PACKAGE(173),
        SPEC_PRIVATE(174),
        SPEC_PROTECTED(175),
        SPEC_PUBLIC(176),
        SPEC_SAFE_MATH(177),
        STATIC_INITIALIZER(178),
        STRICTLY_PURE(179),
        SUBTYPE(180),
        SUCH_THAT(181),
        FROM_GOAL(182),
        SUM(183),
        TYPE(184),
        UNINITIALIZED(185),
        UNKNOWN_OP(186),
        UNKNOWN_OP_EQ(187),
        UNREACHABLE(188),
        WARN(189),
        WARN_OP(190),
        WHEN_REDUNDANTLY(191),
        WORKING_SPACE_ESC(192),
        WORKING_SPACE(193),
        WORKING_SPACE_REDUNDANTLY(194),
        WRITABLE(195),
        JML_LINE_COMMENT(196),
        SINGLE_LINE_COMMENT(197),
        JML_ENTER_MULTILINE_COMMENT(198),
        ENTER_JAVADOC_COMMENT(199),
        ENTER_JML_BLOCK_COMMENT(200),
        ENTER_MULTILINE_COMMENT(201),
        JML_BLOCK_COMMENT(202),
        JAVADOC_COMMENT(203),
        MULTI_LINE_COMMENT(204),
        JML_MULTI_LINE_COMMENT(205),
        COMMENT_CONTENT(206),
        ASSERT(207),
        ABSTRACT(208),
        BOOLEAN(209),
        BREAK(210),
        BYTE(211),
        CASE(212),
        CATCH(213),
        CHAR(214),
        CLASS(215),
        CONST(216),
        CONTINUE(217),
        _DEFAULT(218),
        DO(219),
        DOUBLE(220),
        ELSE(221),
        ENUM(222),
        EXTENDS(223),
        FALSE(224),
        FINAL(225),
        FINALLY(226),
        FLOAT(227),
        FOR(228),
        GOTO(229),
        IF(230),
        IMPLEMENTS(231),
        IMPORT(232),
        INSTANCEOF(233),
        INT(234),
        INTERFACE(235),
        LONG(236),
        NATIVE(237),
        NEW(238),
        NON_SEALED(239),
        NULL(240),
        PACKAGE(241),
        PERMITS(242),
        PRIVATE(243),
        PROTECTED(244),
        PUBLIC(245),
        RECORD(246),
        RETURN(247),
        SEALED(248),
        SHORT(249),
        STATIC(250),
        STRICTFP(251),
        SUPER(252),
        SWITCH(253),
        SYNCHRONIZED(254),
        THIS(255),
        THROW(256),
        THROWS(257),
        TRANSIENT(258),
        TRUE(259),
        TRY(260),
        VOID(261),
        VOLATILE(262),
        WHILE(263),
        YIELD(264),
        REQUIRES(265),
        TO(266),
        WITH(267),
        OPEN(268),
        OPENS(269),
        USES(270),
        MODULE(271),
        EXPORTS(272),
        PROVIDES(273),
        TRANSITIVE(274),
        WHEN(275),
        MODEL(276),
        GHOST(277),
        SOURCE(278),
        TRANSACTIONBEGIN(279),
        TRANSACTIONCOMMIT(280),
        TRANSACTIONFINISH(281),
        TRANSACTIONABORT(282),
        RETURNTYPE(283),
        LOOPSCOPE(284),
        METHODFRAME(285),
        EXEC(286),
        CONTINUETYPE(287),
        CCATCH(288),
        CCAT(289),
        BREAKTYPE(290),
        TYPEOF(291),
        SETSV(292),
        CATCHALL(293),
        COMMIT(294),
        FINISH(295),
        ABORT(296),
        RESULTARROW(297),
        LONG_LITERAL(298),
        INTEGER_LITERAL(299),
        DECIMAL_LITERAL(300),
        HEX_LITERAL(301),
        OCTAL_LITERAL(302),
        BINARY_LITERAL(303),
        FLOATING_POINT_LITERAL(304),
        DECIMAL_FLOATING_POINT_LITERAL(305),
        DECIMAL_EXPONENT(306),
        HEXADECIMAL_FLOATING_POINT_LITERAL(307),
        HEXADECIMAL_EXPONENT(308),
        HEX_DIGITS(309),
        UNICODE_ESCAPE(310),
        CHARACTER_LITERAL(311),
        STRING_LITERAL(312),
        ENTER_TEXT_BLOCK(313),
        TEXT_BLOCK_LITERAL(314),
        TEXT_BLOCK_CONTENT(315),
        IDENTIFIER(316),
        JML_IDENTIFIER(317),
        SVIDENTIFIER(318),
        KEYIDENTIFIER(319),
        NON_UNDERSCORE_LETTER(320),
        PART_LETTER(321),
        LPAREN(322),
        RPAREN(323),
        LBRACE(324),
        RBRACE(325),
        LBRACKET(326),
        RBRACKET(327),
        SEMICOLON(328),
        COMMA(329),
        DOTDOT(330),
        ELLIPSIS(331),
        DOT(332),
        AT(333),
        DOUBLECOLON(334),
        ASSIGN(335),
        LT(336),
        BANG(337),
        TILDE(338),
        HOOK(339),
        COLON(340),
        ARROW(341),
        EQ(342),
        GE(343),
        LE(344),
        NE(345),
        SC_AND(346),
        SC_OR(347),
        INCR(348),
        DECR(349),
        PLUS(350),
        MINUS(351),
        STAR(352),
        SLASH(353),
        BIT_AND(354),
        BIT_OR(355),
        XOR(356),
        REM(357),
        LSHIFT(358),
        SHARP(359),
        PLUSASSIGN(360),
        MINUSASSIGN(361),
        STARASSIGN(362),
        SLASHASSIGN(363),
        ANDASSIGN(364),
        ORASSIGN(365),
        XORASSIGN(366),
        REMASSIGN(367),
        LSHIFTASSIGN(368),
        RSIGNEDSHIFTASSIGN(369),
        RUNSIGNEDSHIFTASSIGN(370),
        RUNSIGNEDSHIFT(371),
        RSIGNEDSHIFT(372),
        GT(373),
        CTRL_Z(374),
        UNNAMED_PLACEHOLDER(375);

        private final int kind;

        Kind(int kind) {
            this.kind = kind;
        }

        public static Kind valueOf(int kind) {
            switch (kind) {
                case 375:
                    return UNNAMED_PLACEHOLDER;
                case 374:
                    return CTRL_Z;
                case 373:
                    return GT;
                case 372:
                    return RSIGNEDSHIFT;
                case 371:
                    return RUNSIGNEDSHIFT;
                case 370:
                    return RUNSIGNEDSHIFTASSIGN;
                case 369:
                    return RSIGNEDSHIFTASSIGN;
                case 368:
                    return LSHIFTASSIGN;
                case 367:
                    return REMASSIGN;
                case 366:
                    return XORASSIGN;
                case 365:
                    return ORASSIGN;
                case 364:
                    return ANDASSIGN;
                case 363:
                    return SLASHASSIGN;
                case 362:
                    return STARASSIGN;
                case 361:
                    return MINUSASSIGN;
                case 360:
                    return PLUSASSIGN;
                case 359:
                    return SHARP;
                case 358:
                    return LSHIFT;
                case 357:
                    return REM;
                case 356:
                    return XOR;
                case 355:
                    return BIT_OR;
                case 354:
                    return BIT_AND;
                case 353:
                    return SLASH;
                case 352:
                    return STAR;
                case 351:
                    return MINUS;
                case 350:
                    return PLUS;
                case 349:
                    return DECR;
                case 348:
                    return INCR;
                case 347:
                    return SC_OR;
                case 346:
                    return SC_AND;
                case 345:
                    return NE;
                case 344:
                    return LE;
                case 343:
                    return GE;
                case 342:
                    return EQ;
                case 341:
                    return ARROW;
                case 340:
                    return COLON;
                case 339:
                    return HOOK;
                case 338:
                    return TILDE;
                case 337:
                    return BANG;
                case 336:
                    return LT;
                case 335:
                    return ASSIGN;
                case 334:
                    return DOUBLECOLON;
                case 333:
                    return AT;
                case 332:
                    return DOT;
                case 331:
                    return ELLIPSIS;
                case 330:
                    return DOTDOT;
                case 329:
                    return COMMA;
                case 328:
                    return SEMICOLON;
                case 327:
                    return RBRACKET;
                case 326:
                    return LBRACKET;
                case 325:
                    return RBRACE;
                case 324:
                    return LBRACE;
                case 323:
                    return RPAREN;
                case 322:
                    return LPAREN;
                case 321:
                    return PART_LETTER;
                case 320:
                    return NON_UNDERSCORE_LETTER;
                case 319:
                    return KEYIDENTIFIER;
                case 318:
                    return SVIDENTIFIER;
                case 317:
                    return JML_IDENTIFIER;
                case 316:
                    return IDENTIFIER;
                case 315:
                    return TEXT_BLOCK_CONTENT;
                case 314:
                    return TEXT_BLOCK_LITERAL;
                case 313:
                    return ENTER_TEXT_BLOCK;
                case 312:
                    return STRING_LITERAL;
                case 311:
                    return CHARACTER_LITERAL;
                case 310:
                    return UNICODE_ESCAPE;
                case 309:
                    return HEX_DIGITS;
                case 308:
                    return HEXADECIMAL_EXPONENT;
                case 307:
                    return HEXADECIMAL_FLOATING_POINT_LITERAL;
                case 306:
                    return DECIMAL_EXPONENT;
                case 305:
                    return DECIMAL_FLOATING_POINT_LITERAL;
                case 304:
                    return FLOATING_POINT_LITERAL;
                case 303:
                    return BINARY_LITERAL;
                case 302:
                    return OCTAL_LITERAL;
                case 301:
                    return HEX_LITERAL;
                case 300:
                    return DECIMAL_LITERAL;
                case 299:
                    return INTEGER_LITERAL;
                case 298:
                    return LONG_LITERAL;
                case 297:
                    return RESULTARROW;
                case 296:
                    return ABORT;
                case 295:
                    return FINISH;
                case 294:
                    return COMMIT;
                case 293:
                    return CATCHALL;
                case 292:
                    return SETSV;
                case 291:
                    return TYPEOF;
                case 290:
                    return BREAKTYPE;
                case 289:
                    return CCAT;
                case 288:
                    return CCATCH;
                case 287:
                    return CONTINUETYPE;
                case 286:
                    return EXEC;
                case 285:
                    return METHODFRAME;
                case 284:
                    return LOOPSCOPE;
                case 283:
                    return RETURNTYPE;
                case 282:
                    return TRANSACTIONABORT;
                case 281:
                    return TRANSACTIONFINISH;
                case 280:
                    return TRANSACTIONCOMMIT;
                case 279:
                    return TRANSACTIONBEGIN;
                case 278:
                    return SOURCE;
                case 277:
                    return GHOST;
                case 276:
                    return MODEL;
                case 275:
                    return WHEN;
                case 274:
                    return TRANSITIVE;
                case 273:
                    return PROVIDES;
                case 272:
                    return EXPORTS;
                case 271:
                    return MODULE;
                case 270:
                    return USES;
                case 269:
                    return OPENS;
                case 268:
                    return OPEN;
                case 267:
                    return WITH;
                case 266:
                    return TO;
                case 265:
                    return REQUIRES;
                case 264:
                    return YIELD;
                case 263:
                    return WHILE;
                case 262:
                    return VOLATILE;
                case 261:
                    return VOID;
                case 260:
                    return TRY;
                case 259:
                    return TRUE;
                case 258:
                    return TRANSIENT;
                case 257:
                    return THROWS;
                case 256:
                    return THROW;
                case 255:
                    return THIS;
                case 254:
                    return SYNCHRONIZED;
                case 253:
                    return SWITCH;
                case 252:
                    return SUPER;
                case 251:
                    return STRICTFP;
                case 250:
                    return STATIC;
                case 249:
                    return SHORT;
                case 248:
                    return SEALED;
                case 247:
                    return RETURN;
                case 246:
                    return RECORD;
                case 245:
                    return PUBLIC;
                case 244:
                    return PROTECTED;
                case 243:
                    return PRIVATE;
                case 242:
                    return PERMITS;
                case 241:
                    return PACKAGE;
                case 240:
                    return NULL;
                case 239:
                    return NON_SEALED;
                case 238:
                    return NEW;
                case 237:
                    return NATIVE;
                case 236:
                    return LONG;
                case 235:
                    return INTERFACE;
                case 234:
                    return INT;
                case 233:
                    return INSTANCEOF;
                case 232:
                    return IMPORT;
                case 231:
                    return IMPLEMENTS;
                case 230:
                    return IF;
                case 229:
                    return GOTO;
                case 228:
                    return FOR;
                case 227:
                    return FLOAT;
                case 226:
                    return FINALLY;
                case 225:
                    return FINAL;
                case 224:
                    return FALSE;
                case 223:
                    return EXTENDS;
                case 222:
                    return ENUM;
                case 221:
                    return ELSE;
                case 220:
                    return DOUBLE;
                case 219:
                    return DO;
                case 218:
                    return _DEFAULT;
                case 217:
                    return CONTINUE;
                case 216:
                    return CONST;
                case 215:
                    return CLASS;
                case 214:
                    return CHAR;
                case 213:
                    return CATCH;
                case 212:
                    return CASE;
                case 211:
                    return BYTE;
                case 210:
                    return BREAK;
                case 209:
                    return BOOLEAN;
                case 208:
                    return ABSTRACT;
                case 207:
                    return ASSERT;
                case 206:
                    return COMMENT_CONTENT;
                case 205:
                    return JML_MULTI_LINE_COMMENT;
                case 204:
                    return MULTI_LINE_COMMENT;
                case 203:
                    return JAVADOC_COMMENT;
                case 202:
                    return JML_BLOCK_COMMENT;
                case 201:
                    return ENTER_MULTILINE_COMMENT;
                case 200:
                    return ENTER_JML_BLOCK_COMMENT;
                case 199:
                    return ENTER_JAVADOC_COMMENT;
                case 198:
                    return JML_ENTER_MULTILINE_COMMENT;
                case 197:
                    return SINGLE_LINE_COMMENT;
                case 196:
                    return JML_LINE_COMMENT;
                case 195:
                    return WRITABLE;
                case 194:
                    return WORKING_SPACE_REDUNDANTLY;
                case 193:
                    return WORKING_SPACE;
                case 192:
                    return WORKING_SPACE_ESC;
                case 191:
                    return WHEN_REDUNDANTLY;
                case 190:
                    return WARN_OP;
                case 189:
                    return WARN;
                case 188:
                    return UNREACHABLE;
                case 187:
                    return UNKNOWN_OP_EQ;
                case 186:
                    return UNKNOWN_OP;
                case 185:
                    return UNINITIALIZED;
                case 184:
                    return TYPE;
                case 183:
                    return SUM;
                case 182:
                    return FROM_GOAL;
                case 181:
                    return SUCH_THAT;
                case 180:
                    return SUBTYPE;
                case 179:
                    return STRICTLY_PURE;
                case 178:
                    return STATIC_INITIALIZER;
                case 177:
                    return SPEC_SAFE_MATH;
                case 176:
                    return SPEC_PUBLIC;
                case 175:
                    return SPEC_PROTECTED;
                case 174:
                    return SPEC_PRIVATE;
                case 173:
                    return SPEC_PACKAGE;
                case 172:
                    return SPEC_JAVA_MATH;
                case 171:
                    return SPEC_BIGINT_MATH;
                case 170:
                    return SIGNALS_REDUNDANTLY;
                case 169:
                    return SIGNALS_ONLY_REDUNDANTLY;
                case 168:
                    return SIGNALS_ONLY;
                case 167:
                    return SIGNALS;
                case 166:
                    return SET;
                case 165:
                    return SAFE_MATH;
                case 164:
                    return RETURN_BEHAVIOUR;
                case 163:
                    return BACKARROW;
                case 162:
                    return RETURN_BEHAVIOR;
                case 161:
                    return RETURNS_REDUNDANTLY;
                case 160:
                    return RETURNS;
                case 159:
                    return RESULT;
                case 158:
                    return REQUIRES_REDUNDANTLY;
                case 157:
                    return REPRESENTS_REDUNDANTLY;
                case 156:
                    return REPRESENTS;
                case 155:
                    return REFINING;
                case 154:
                    return READABLE;
                case 153:
                    return PURE;
                case 152:
                    return PRODUCT;
                case 151:
                    return PRE_REDUNDANTLY;
                case 150:
                    return PRE;
                case 149:
                    return PRE_ESC;
                case 148:
                    return POST_REDUNDANTLY;
                case 147:
                    return POST;
                case 146:
                    return OR;
                case 145:
                    return OLD;
                case 144:
                    return NUM_OF;
                case 143:
                    return NULLABLE_BY_DEFAULT;
                case 142:
                    return NULLABLE;
                case 141:
                    return NOWARN_OP;
                case 140:
                    return NOWARN;
                case 139:
                    return NORMAL_EXAMPLE;
                case 138:
                    return FEASIBLE_BEHAVIOUR;
                case 137:
                    return FEASIBLE_BEHAVIOR;
                case 136:
                    return NORMAL_BEHAVIOUR;
                case 135:
                    return NORMAL_BEHAVIOR;
                case 134:
                    return NON_NULL;
                case 133:
                    return NONNULLELEMENTS;
                case 132:
                    return NESTED_CONTRACT_START;
                case 131:
                    return NESTED_CONTRACT_END;
                case 130:
                    return MONITORS_FOR;
                case 129:
                    return MONITORED;
                case 128:
                    return MODIFIES_REDUNDANTLY;
                case 127:
                    return MODIFIES;
                case 126:
                    return LOOP_MODIFIES;
                case 125:
                    return MODIFIABLE_REDUNDANTLY;
                case 124:
                    return MODIFIABLE;
                case 123:
                    return MODEL_PROGRAM;
                case 122:
                    return MIN;
                case 121:
                    return METHOD;
                case 120:
                    return MEASURED_BY_REDUNDANTLY;
                case 119:
                    return ESC_MEASURED_BY;
                case 118:
                    return MEASURED_BY;
                case 117:
                    return MAX;
                case 116:
                    return MAPS_REDUNDANTLY;
                case 115:
                    return MAPS;
                case 114:
                    return MAINTAINING_REDUNDANTLY;
                case 113:
                    return MAINTAINING;
                case 112:
                    return LOOP_INVARIANT_REDUNDANTLY;
                case 111:
                    return LOOP_INVARIANT_FREE;
                case 110:
                    return LOOP_INVARIANT;
                case 109:
                    return LOOP_CONTRACT;
                case 108:
                    return LBL;
                case 107:
                    return LBLPOS;
                case 106:
                    return LBLNEG;
                case 105:
                    return JAVA_MATH;
                case 104:
                    return IN_REDUNDANTLY;
                case 103:
                    return INVARIANT_REDUNDANTLY;
                case 102:
                    return NON_NULL_BY_DEFAULT;
                case 101:
                    return NO_STATE;
                case 100:
                    return TWO_STATE;
                case 99:
                    return INSTANCE;
                case 98:
                    return INITIALLY;
                case 97:
                    return INITIALIZER;
                case 96:
                    return IN;
                case 95:
                    return IMPLIES_THAT;
                case 94:
                    return HENCE_BY_REDUNDANTLY;
                case 93:
                    return HENCE_BY;
                case 92:
                    return HELPER;
                case 91:
                    return END;
                case 90:
                    return BEGIN;
                case 89:
                    return READ_ONLY;
                case 88:
                    return REP;
                case 87:
                    return PEER;
                case 86:
                    return FOR_EXAMPLE;
                case 85:
                    return FORALL;
                case 84:
                    return LET;
                case 83:
                    return FORALLQ;
                case 82:
                    return FIELD;
                case 81:
                    return EXTRACT;
                case 80:
                    return EXSURES_REDUNDANTLY;
                case 79:
                    return EXSURES;
                case 78:
                    return EXISTS;
                case 77:
                    return EXCEPTIONAL_EXAMPLE;
                case 76:
                    return EXCEPTIONAL_BEHAVIOUR;
                case 75:
                    return EXCEPTIONAL_BEHAVIOR;
                case 74:
                    return EXAMPLE;
                case 73:
                    return ERASES;
                case 72:
                    return IMPLICATION_BACKWARD;
                case 71:
                    return IMPLICATION;
                case 70:
                    return EQUIVALENCE;
                case 69:
                    return REQUIRES_FREE;
                case 68:
                    return ENSURES_FREE;
                case 67:
                    return ENSURES_REDUNDANTLY;
                case 66:
                    return ENSURES;
                case 65:
                    return DURATION_REDUNDANTLY;
                case 64:
                    return DURATION;
                case 63:
                    return DIVERGES_REDUNDANTLY;
                case 62:
                    return DIVERGES;
                case 61:
                    return BY;
                case 60:
                    return NEW_OBJECTS;
                case 59:
                    return LOOP_SEPARATES;
                case 58:
                    return SEPARATES;
                case 57:
                    return LOOP_DETERMINES;
                case 56:
                    return DETERMINES;
                case 55:
                    return DECREASING_REDUNDANTLY;
                case 54:
                    return DECREASING;
                case 53:
                    return DECREASES_REDUNDANTLY;
                case 52:
                    return DECREASES;
                case 51:
                    return DECLASSIFIES;
                case 50:
                    return CONTINUE_BEHAVIOUR;
                case 49:
                    return CONTINUE_BEHAVIOR;
                case 48:
                    return CONTINUES_REDUNDANTLY;
                case 47:
                    return CONTINUES;
                case 46:
                    return CONSTRUCTOR;
                case 45:
                    return CONSTRAINT_REDUNDANTLY;
                case 44:
                    return CONSTRAINT;
                case 43:
                    return IMMUTABLE;
                case 42:
                    return CODE_SAFE_MATH;
                case 41:
                    return CODE_JAVA_MATH;
                case 40:
                    return CODE_BIGINT_MATH;
                case 39:
                    return CODE;
                case 38:
                    return CHOOSE_IF;
                case 37:
                    return CHOOSE;
                case 36:
                    return CAPTURES_REDUNDANTLY;
                case 35:
                    return CAPTURES;
                case 34:
                    return CALLABLE_REDUNDANTLY;
                case 33:
                    return CALLABLE;
                case 32:
                    return BREAK_BEHAVIOUR;
                case 31:
                    return BREAK_BEHAVIOR;
                case 30:
                    return BREAKS_REDUNDANTLY;
                case 29:
                    return BREAKS;
                case 28:
                    return BIGINT_MATH;
                case 27:
                    return BIGINT;
                case 26:
                    return BEHAVIOUR;
                case 25:
                    return BEHAVIOR;
                case 24:
                    return LEMMA;
                case 23:
                    return PREDICATE;
                case 22:
                    return AXIOM;
                case 21:
                    return ASSUME_REDUNDANTLY;
                case 20:
                    return ASSUME;
                case 19:
                    return ASSIGNABLE_REDUNDANTLY;
                case 18:
                    return ASSIGNABLE_FREE;
                case 17:
                    return ASSIGNABLE;
                case 16:
                    return ASSERT_REDUNDANTLY;
                case 15:
                    return JML_ASSERT;
                case 14:
                    return ANTIVALENCE;
                case 13:
                    return ALSO;
                case 12:
                    return ACCESSIBLE_REDUNDANTLY;
                case 11:
                    return ACCESSIBLE;
                case 10:
                    return MODEL_BEHAVIOUR;
                case 9:
                    return MODEL_BEHAVIOR;
                case 8:
                    return ABRUPT_BEHAVIOUR;
                case 7:
                    return ABRUPT_BEHAVIOR;
                case 6:
                    return INVARIANT_FREE;
                case 5:
                    return INVARIANT;
                case 4:
                    return OLD_MAC_EOL;
                case 3:
                    return UNIX_EOL;
                case 2:
                    return WINDOWS_EOL;
                case 1:
                    return SPACE;
                case 0:
                    return EOF;
                default:
                    throw new IllegalArgumentException(f("Token kind %d is unknown.", kind));
            }
        }

        public boolean isPrimitive() {
            return this == BYTE
                    || this == CHAR
                    || this == SHORT
                    || this == INT
                    || this == LONG
                    || this == FLOAT
                    || this == DOUBLE;
        }

        public int getKind() {
            return kind;
        }
    }

    public JavaToken.Category getCategory() {
        return TokenTypes.getCategory(kind);
    }

    /**
     * Inserts newToken into the token list just before this token.
     */
    public void insert(JavaToken newToken) {
        assertNotNull(newToken);
        getPreviousToken().ifPresent(p -> {
            p.nextToken = newToken;
            newToken.previousToken = p;
        });
        previousToken = newToken;
        newToken.nextToken = this;
    }

    /**
     * Inserts newToken into the token list just after this token.
     */
    public void insertAfter(JavaToken newToken) {
        assertNotNull(newToken);
        getNextToken().ifPresent(n -> {
            n.previousToken = newToken;
            newToken.nextToken = n;
        });
        nextToken = newToken;
        newToken.previousToken = this;
    }

    /**
     * Links the tokens around the current token together, making the current token disappear from the list.
     */
    public void deleteToken() {
        final Optional<JavaToken> nextToken = getNextToken();
        final Optional<JavaToken> previousToken = getPreviousToken();
        previousToken.ifPresent(p -> p.nextToken = nextToken.orElse(null));
        nextToken.ifPresent(n -> n.previousToken = previousToken.orElse(null));
    }

    /**
     * Replaces the current token with newToken.
     */
    public void replaceToken(JavaToken newToken) {
        assertNotNull(newToken);
        getPreviousToken().ifPresent(p -> {
            p.nextToken = newToken;
            newToken.previousToken = p;
        });
        getNextToken().ifPresent(n -> {
            n.previousToken = newToken;
            newToken.nextToken = n;
        });
    }

    /**
     * @return the last token in the token list.
     */
    public JavaToken findLastToken() {
        JavaToken current = this;
        while (current.getNextToken().isPresent()) {
            current = current.getNextToken().get();
        }
        return current;
    }

    /**
     * @return the first token in the token list.
     */
    public JavaToken findFirstToken() {
        JavaToken current = this;
        while (current.getPreviousToken().isPresent()) {
            current = current.getPreviousToken().get();
        }
        return current;
    }

    @Override
    public int hashCode() {
        int result = kind;
        result = 31 * result + text.hashCode();
        return result;
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (o == null || getClass() != o.getClass()) return false;
        JavaToken javaToken = (JavaToken) o;
        if (kind != javaToken.kind) return false;
        if (!text.equals(javaToken.text)) return false;
        return true;
    }
}
