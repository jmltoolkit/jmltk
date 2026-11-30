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
        FAT_ARROW(15),
        JML_ASSERT(16),
        ASSERT_REDUNDANTLY(17),
        ASSIGNABLE(18),
        ASSIGNABLE_FREE(19),
        ASSIGNABLE_REDUNDANTLY(20),
        ASSUME(21),
        ASSUME_REDUNDANTLY(22),
        AXIOM(23),
        DATATYPE(24),
        LEMMA(25),
        BEHAVIOR(26),
        BEHAVIOUR(27),
        BIGINT(28),
        BIGINT_MATH(29),
        BREAKS(30),
        BREAKS_REDUNDANTLY(31),
        BREAK_BEHAVIOR(32),
        BREAK_BEHAVIOUR(33),
        CALLABLE(34),
        CALLABLE_REDUNDANTLY(35),
        CAPTURES(36),
        CAPTURES_REDUNDANTLY(37),
        CHOOSE(38),
        CHOOSE_IF(39),
        CODE(40),
        CODE_BIGINT_MATH(41),
        CODE_JAVA_MATH(42),
        CODE_SAFE_MATH(43),
        IMMUTABLE(44),
        CONSTRAINT(45),
        CONSTRAINT_REDUNDANTLY(46),
        CONSTRUCTOR(47),
        CONTINUES(48),
        CONTINUES_REDUNDANTLY(49),
        CONTINUE_BEHAVIOR(50),
        CONTINUE_BEHAVIOUR(51),
        DECLASSIFIES(52),
        DECREASES(53),
        DECREASES_REDUNDANTLY(54),
        DECREASING(55),
        DECREASING_REDUNDANTLY(56),
        DETERMINES(57),
        LOOP_DETERMINES(58),
        SEPARATES(59),
        LOOP_SEPARATES(60),
        NEW_OBJECTS(61),
        BY(62),
        DIVERGES(63),
        DIVERGES_REDUNDANTLY(64),
        DURATION(65),
        DURATION_REDUNDANTLY(66),
        ENSURES(67),
        ENSURES_REDUNDANTLY(68),
        ENSURES_FREE(69),
        REQUIRES_FREE(70),
        EQUIVALENCE(71),
        IMPLICATION(72),
        IMPLICATION_BACKWARD(73),
        ERASES(74),
        EXAMPLE(75),
        EXCEPTIONAL_BEHAVIOR(76),
        EXCEPTIONAL_BEHAVIOUR(77),
        EXCEPTIONAL_EXAMPLE(78),
        EXISTS(79),
        EXSURES(80),
        EXSURES_REDUNDANTLY(81),
        EXTRACT(82),
        FIELD(83),
        FORALLQ(84),
        LET(85),
        MATCH(86),
        FORALL(87),
        FOR_EXAMPLE(88),
        PEER(89),
        REP(90),
        READ_ONLY(91),
        BEGIN(92),
        END(93),
        HELPER(94),
        HENCE_BY(95),
        HENCE_BY_REDUNDANTLY(96),
        IMPLIES_THAT(97),
        IN(98),
        INITIALIZER(99),
        INITIALLY(100),
        INSTANCE(101),
        TWO_STATE(102),
        NO_STATE(103),
        NON_NULL_BY_DEFAULT(104),
        INVARIANT_REDUNDANTLY(105),
        IN_REDUNDANTLY(106),
        JAVA_MATH(107),
        LBLNEG(108),
        LBLPOS(109),
        LBL(110),
        LOOP_CONTRACT(111),
        LOOP_INVARIANT(112),
        LOOP_INVARIANT_FREE(113),
        LOOP_INVARIANT_REDUNDANTLY(114),
        MAINTAINING(115),
        MAINTAINING_REDUNDANTLY(116),
        MAPS(117),
        MAPS_REDUNDANTLY(118),
        MAX(119),
        MEASURED_BY(120),
        ESC_MEASURED_BY(121),
        MEASURED_BY_REDUNDANTLY(122),
        METHOD(123),
        MIN(124),
        MODEL_PROGRAM(125),
        MODIFIABLE(126),
        MODIFIABLE_REDUNDANTLY(127),
        LOOP_MODIFIES(128),
        MODIFIES(129),
        MODIFIES_REDUNDANTLY(130),
        MONITORED(131),
        MONITORS_FOR(132),
        NESTED_CONTRACT_END(133),
        NESTED_CONTRACT_START(134),
        NONNULLELEMENTS(135),
        NON_NULL(136),
        NORMAL_BEHAVIOR(137),
        NORMAL_BEHAVIOUR(138),
        FEASIBLE_BEHAVIOR(139),
        FEASIBLE_BEHAVIOUR(140),
        NORMAL_EXAMPLE(141),
        NOWARN(142),
        NOWARN_OP(143),
        NULLABLE(144),
        NULLABLE_BY_DEFAULT(145),
        NUM_OF(146),
        OLD(147),
        OR(148),
        POST(149),
        POST_REDUNDANTLY(150),
        PRE_ESC(151),
        PRE(152),
        PRE_REDUNDANTLY(153),
        PRODUCT(154),
        PURE(155),
        READABLE(156),
        REFINING(157),
        REPRESENTS(158),
        REPRESENTS_REDUNDANTLY(159),
        REQUIRES_REDUNDANTLY(160),
        RESULT(161),
        RETURNS(162),
        RETURNS_REDUNDANTLY(163),
        RETURN_BEHAVIOR(164),
        BACKARROW(165),
        RETURN_BEHAVIOUR(166),
        SAFE_MATH(167),
        SET(168),
        SIGNALS(169),
        SIGNALS_ONLY(170),
        SIGNALS_ONLY_REDUNDANTLY(171),
        SIGNALS_REDUNDANTLY(172),
        SPEC_BIGINT_MATH(173),
        SPEC_JAVA_MATH(174),
        SPEC_PACKAGE(175),
        SPEC_PRIVATE(176),
        SPEC_PROTECTED(177),
        SPEC_PUBLIC(178),
        SPEC_SAFE_MATH(179),
        STATIC_INITIALIZER(180),
        STRICTLY_PURE(181),
        SUBTYPE(182),
        SUCH_THAT(183),
        FROM_GOAL(184),
        SUM(185),
        TYPE(186),
        UNINITIALIZED(187),
        UNKNOWN_OP(188),
        UNKNOWN_OP_EQ(189),
        UNREACHABLE(190),
        WARN(191),
        WARN_OP(192),
        WHEN_REDUNDANTLY(193),
        WORKING_SPACE_ESC(194),
        WORKING_SPACE(195),
        WORKING_SPACE_REDUNDANTLY(196),
        WRITABLE(197),
        JML_LINE_COMMENT(198),
        SINGLE_LINE_COMMENT(199),
        JML_ENTER_MULTILINE_COMMENT(200),
        ENTER_JAVADOC_COMMENT(201),
        ENTER_JML_BLOCK_COMMENT(202),
        ENTER_MULTILINE_COMMENT(203),
        JML_BLOCK_COMMENT(204),
        JAVADOC_COMMENT(205),
        MULTI_LINE_COMMENT(206),
        JML_MULTI_LINE_COMMENT(207),
        COMMENT_CONTENT(208),
        ASSERT(209),
        ABSTRACT(210),
        BOOLEAN(211),
        BREAK(212),
        BYTE(213),
        CASE(214),
        CATCH(215),
        CHAR(216),
        CLASS(217),
        CONST(218),
        CONTINUE(219),
        _DEFAULT(220),
        DO(221),
        DOUBLE(222),
        ELSE(223),
        ENUM(224),
        EXTENDS(225),
        FALSE(226),
        FINAL(227),
        FINALLY(228),
        FLOAT(229),
        FOR(230),
        GOTO(231),
        IF(232),
        IMPLEMENTS(233),
        IMPORT(234),
        INSTANCEOF(235),
        INT(236),
        INTERFACE(237),
        LONG(238),
        NATIVE(239),
        NEW(240),
        NON_SEALED(241),
        NULL(242),
        PACKAGE(243),
        PERMITS(244),
        PRIVATE(245),
        PROTECTED(246),
        PUBLIC(247),
        RECORD(248),
        RETURN(249),
        SEALED(250),
        SHORT(251),
        STATIC(252),
        STRICTFP(253),
        SUPER(254),
        SWITCH(255),
        SYNCHRONIZED(256),
        THIS(257),
        THROW(258),
        THROWS(259),
        TRANSIENT(260),
        TRUE(261),
        TRY(262),
        VOID(263),
        VOLATILE(264),
        WHILE(265),
        YIELD(266),
        REQUIRES(267),
        TO(268),
        WITH(269),
        OPEN(270),
        OPENS(271),
        USES(272),
        MODULE(273),
        EXPORTS(274),
        PROVIDES(275),
        TRANSITIVE(276),
        WHEN(277),
        MODEL(278),
        GHOST(279),
        SOURCE(280),
        TRANSACTIONBEGIN(281),
        TRANSACTIONCOMMIT(282),
        TRANSACTIONFINISH(283),
        TRANSACTIONABORT(284),
        RETURNTYPE(285),
        LOOPSCOPE(286),
        METHODFRAME(287),
        EXEC(288),
        CONTINUETYPE(289),
        CCATCH(290),
        CCAT(291),
        BREAKTYPE(292),
        TYPEOF(293),
        SETSV(294),
        CATCHALL(295),
        COMMIT(296),
        FINISH(297),
        ABORT(298),
        RESULTARROW(299),
        LONG_LITERAL(300),
        INTEGER_LITERAL(301),
        DECIMAL_LITERAL(302),
        HEX_LITERAL(303),
        OCTAL_LITERAL(304),
        BINARY_LITERAL(305),
        FLOATING_POINT_LITERAL(306),
        DECIMAL_FLOATING_POINT_LITERAL(307),
        DECIMAL_EXPONENT(308),
        HEXADECIMAL_FLOATING_POINT_LITERAL(309),
        HEXADECIMAL_EXPONENT(310),
        HEX_DIGITS(311),
        UNICODE_ESCAPE(312),
        CHARACTER_LITERAL(313),
        STRING_LITERAL(314),
        ENTER_TEXT_BLOCK(315),
        TEXT_BLOCK_LITERAL(316),
        TEXT_BLOCK_CONTENT(317),
        IDENTIFIER(318),
        JML_IDENTIFIER(319),
        SVIDENTIFIER(320),
        KEYIDENTIFIER(321),
        NON_UNDERSCORE_LETTER(322),
        PART_LETTER(323),
        LPAREN(324),
        RPAREN(325),
        LBRACE(326),
        RBRACE(327),
        LBRACKET(328),
        RBRACKET(329),
        SEMICOLON(330),
        COMMA(331),
        DOTDOT(332),
        ELLIPSIS(333),
        DOT(334),
        AT(335),
        DOUBLECOLON(336),
        ASSIGN(337),
        LT(338),
        BANG(339),
        TILDE(340),
        HOOK(341),
        COLON(342),
        ARROW(343),
        EQ(344),
        GE(345),
        LE(346),
        NE(347),
        SC_AND(348),
        SC_OR(349),
        INCR(350),
        DECR(351),
        PLUS(352),
        MINUS(353),
        STAR(354),
        SLASH(355),
        BIT_AND(356),
        BIT_OR(357),
        XOR(358),
        REM(359),
        LSHIFT(360),
        SHARP(361),
        PLUSASSIGN(362),
        MINUSASSIGN(363),
        STARASSIGN(364),
        SLASHASSIGN(365),
        ANDASSIGN(366),
        ORASSIGN(367),
        XORASSIGN(368),
        REMASSIGN(369),
        LSHIFTASSIGN(370),
        RSIGNEDSHIFTASSIGN(371),
        RUNSIGNEDSHIFTASSIGN(372),
        RUNSIGNEDSHIFT(373),
        RSIGNEDSHIFT(374),
        GT(375),
        CTRL_Z(376),
        UNNAMED_PLACEHOLDER(377);

        private final int kind;

        Kind(int kind) {
            this.kind = kind;
        }

        public static Kind valueOf(int kind) {
            switch (kind) {
                case 377:
                    return UNNAMED_PLACEHOLDER;
                case 376:
                    return CTRL_Z;
                case 375:
                    return GT;
                case 374:
                    return RSIGNEDSHIFT;
                case 373:
                    return RUNSIGNEDSHIFT;
                case 372:
                    return RUNSIGNEDSHIFTASSIGN;
                case 371:
                    return RSIGNEDSHIFTASSIGN;
                case 370:
                    return LSHIFTASSIGN;
                case 369:
                    return REMASSIGN;
                case 368:
                    return XORASSIGN;
                case 367:
                    return ORASSIGN;
                case 366:
                    return ANDASSIGN;
                case 365:
                    return SLASHASSIGN;
                case 364:
                    return STARASSIGN;
                case 363:
                    return MINUSASSIGN;
                case 362:
                    return PLUSASSIGN;
                case 361:
                    return SHARP;
                case 360:
                    return LSHIFT;
                case 359:
                    return REM;
                case 358:
                    return XOR;
                case 357:
                    return BIT_OR;
                case 356:
                    return BIT_AND;
                case 355:
                    return SLASH;
                case 354:
                    return STAR;
                case 353:
                    return MINUS;
                case 352:
                    return PLUS;
                case 351:
                    return DECR;
                case 350:
                    return INCR;
                case 349:
                    return SC_OR;
                case 348:
                    return SC_AND;
                case 347:
                    return NE;
                case 346:
                    return LE;
                case 345:
                    return GE;
                case 344:
                    return EQ;
                case 343:
                    return ARROW;
                case 342:
                    return COLON;
                case 341:
                    return HOOK;
                case 340:
                    return TILDE;
                case 339:
                    return BANG;
                case 338:
                    return LT;
                case 337:
                    return ASSIGN;
                case 336:
                    return DOUBLECOLON;
                case 335:
                    return AT;
                case 334:
                    return DOT;
                case 333:
                    return ELLIPSIS;
                case 332:
                    return DOTDOT;
                case 331:
                    return COMMA;
                case 330:
                    return SEMICOLON;
                case 329:
                    return RBRACKET;
                case 328:
                    return LBRACKET;
                case 327:
                    return RBRACE;
                case 326:
                    return LBRACE;
                case 325:
                    return RPAREN;
                case 324:
                    return LPAREN;
                case 323:
                    return PART_LETTER;
                case 322:
                    return NON_UNDERSCORE_LETTER;
                case 321:
                    return KEYIDENTIFIER;
                case 320:
                    return SVIDENTIFIER;
                case 319:
                    return JML_IDENTIFIER;
                case 318:
                    return IDENTIFIER;
                case 317:
                    return TEXT_BLOCK_CONTENT;
                case 316:
                    return TEXT_BLOCK_LITERAL;
                case 315:
                    return ENTER_TEXT_BLOCK;
                case 314:
                    return STRING_LITERAL;
                case 313:
                    return CHARACTER_LITERAL;
                case 312:
                    return UNICODE_ESCAPE;
                case 311:
                    return HEX_DIGITS;
                case 310:
                    return HEXADECIMAL_EXPONENT;
                case 309:
                    return HEXADECIMAL_FLOATING_POINT_LITERAL;
                case 308:
                    return DECIMAL_EXPONENT;
                case 307:
                    return DECIMAL_FLOATING_POINT_LITERAL;
                case 306:
                    return FLOATING_POINT_LITERAL;
                case 305:
                    return BINARY_LITERAL;
                case 304:
                    return OCTAL_LITERAL;
                case 303:
                    return HEX_LITERAL;
                case 302:
                    return DECIMAL_LITERAL;
                case 301:
                    return INTEGER_LITERAL;
                case 300:
                    return LONG_LITERAL;
                case 299:
                    return RESULTARROW;
                case 298:
                    return ABORT;
                case 297:
                    return FINISH;
                case 296:
                    return COMMIT;
                case 295:
                    return CATCHALL;
                case 294:
                    return SETSV;
                case 293:
                    return TYPEOF;
                case 292:
                    return BREAKTYPE;
                case 291:
                    return CCAT;
                case 290:
                    return CCATCH;
                case 289:
                    return CONTINUETYPE;
                case 288:
                    return EXEC;
                case 287:
                    return METHODFRAME;
                case 286:
                    return LOOPSCOPE;
                case 285:
                    return RETURNTYPE;
                case 284:
                    return TRANSACTIONABORT;
                case 283:
                    return TRANSACTIONFINISH;
                case 282:
                    return TRANSACTIONCOMMIT;
                case 281:
                    return TRANSACTIONBEGIN;
                case 280:
                    return SOURCE;
                case 279:
                    return GHOST;
                case 278:
                    return MODEL;
                case 277:
                    return WHEN;
                case 276:
                    return TRANSITIVE;
                case 275:
                    return PROVIDES;
                case 274:
                    return EXPORTS;
                case 273:
                    return MODULE;
                case 272:
                    return USES;
                case 271:
                    return OPENS;
                case 270:
                    return OPEN;
                case 269:
                    return WITH;
                case 268:
                    return TO;
                case 267:
                    return REQUIRES;
                case 266:
                    return YIELD;
                case 265:
                    return WHILE;
                case 264:
                    return VOLATILE;
                case 263:
                    return VOID;
                case 262:
                    return TRY;
                case 261:
                    return TRUE;
                case 260:
                    return TRANSIENT;
                case 259:
                    return THROWS;
                case 258:
                    return THROW;
                case 257:
                    return THIS;
                case 256:
                    return SYNCHRONIZED;
                case 255:
                    return SWITCH;
                case 254:
                    return SUPER;
                case 253:
                    return STRICTFP;
                case 252:
                    return STATIC;
                case 251:
                    return SHORT;
                case 250:
                    return SEALED;
                case 249:
                    return RETURN;
                case 248:
                    return RECORD;
                case 247:
                    return PUBLIC;
                case 246:
                    return PROTECTED;
                case 245:
                    return PRIVATE;
                case 244:
                    return PERMITS;
                case 243:
                    return PACKAGE;
                case 242:
                    return NULL;
                case 241:
                    return NON_SEALED;
                case 240:
                    return NEW;
                case 239:
                    return NATIVE;
                case 238:
                    return LONG;
                case 237:
                    return INTERFACE;
                case 236:
                    return INT;
                case 235:
                    return INSTANCEOF;
                case 234:
                    return IMPORT;
                case 233:
                    return IMPLEMENTS;
                case 232:
                    return IF;
                case 231:
                    return GOTO;
                case 230:
                    return FOR;
                case 229:
                    return FLOAT;
                case 228:
                    return FINALLY;
                case 227:
                    return FINAL;
                case 226:
                    return FALSE;
                case 225:
                    return EXTENDS;
                case 224:
                    return ENUM;
                case 223:
                    return ELSE;
                case 222:
                    return DOUBLE;
                case 221:
                    return DO;
                case 220:
                    return _DEFAULT;
                case 219:
                    return CONTINUE;
                case 218:
                    return CONST;
                case 217:
                    return CLASS;
                case 216:
                    return CHAR;
                case 215:
                    return CATCH;
                case 214:
                    return CASE;
                case 213:
                    return BYTE;
                case 212:
                    return BREAK;
                case 211:
                    return BOOLEAN;
                case 210:
                    return ABSTRACT;
                case 209:
                    return ASSERT;
                case 208:
                    return COMMENT_CONTENT;
                case 207:
                    return JML_MULTI_LINE_COMMENT;
                case 206:
                    return MULTI_LINE_COMMENT;
                case 205:
                    return JAVADOC_COMMENT;
                case 204:
                    return JML_BLOCK_COMMENT;
                case 203:
                    return ENTER_MULTILINE_COMMENT;
                case 202:
                    return ENTER_JML_BLOCK_COMMENT;
                case 201:
                    return ENTER_JAVADOC_COMMENT;
                case 200:
                    return JML_ENTER_MULTILINE_COMMENT;
                case 199:
                    return SINGLE_LINE_COMMENT;
                case 198:
                    return JML_LINE_COMMENT;
                case 197:
                    return WRITABLE;
                case 196:
                    return WORKING_SPACE_REDUNDANTLY;
                case 195:
                    return WORKING_SPACE;
                case 194:
                    return WORKING_SPACE_ESC;
                case 193:
                    return WHEN_REDUNDANTLY;
                case 192:
                    return WARN_OP;
                case 191:
                    return WARN;
                case 190:
                    return UNREACHABLE;
                case 189:
                    return UNKNOWN_OP_EQ;
                case 188:
                    return UNKNOWN_OP;
                case 187:
                    return UNINITIALIZED;
                case 186:
                    return TYPE;
                case 185:
                    return SUM;
                case 184:
                    return FROM_GOAL;
                case 183:
                    return SUCH_THAT;
                case 182:
                    return SUBTYPE;
                case 181:
                    return STRICTLY_PURE;
                case 180:
                    return STATIC_INITIALIZER;
                case 179:
                    return SPEC_SAFE_MATH;
                case 178:
                    return SPEC_PUBLIC;
                case 177:
                    return SPEC_PROTECTED;
                case 176:
                    return SPEC_PRIVATE;
                case 175:
                    return SPEC_PACKAGE;
                case 174:
                    return SPEC_JAVA_MATH;
                case 173:
                    return SPEC_BIGINT_MATH;
                case 172:
                    return SIGNALS_REDUNDANTLY;
                case 171:
                    return SIGNALS_ONLY_REDUNDANTLY;
                case 170:
                    return SIGNALS_ONLY;
                case 169:
                    return SIGNALS;
                case 168:
                    return SET;
                case 167:
                    return SAFE_MATH;
                case 166:
                    return RETURN_BEHAVIOUR;
                case 165:
                    return BACKARROW;
                case 164:
                    return RETURN_BEHAVIOR;
                case 163:
                    return RETURNS_REDUNDANTLY;
                case 162:
                    return RETURNS;
                case 161:
                    return RESULT;
                case 160:
                    return REQUIRES_REDUNDANTLY;
                case 159:
                    return REPRESENTS_REDUNDANTLY;
                case 158:
                    return REPRESENTS;
                case 157:
                    return REFINING;
                case 156:
                    return READABLE;
                case 155:
                    return PURE;
                case 154:
                    return PRODUCT;
                case 153:
                    return PRE_REDUNDANTLY;
                case 152:
                    return PRE;
                case 151:
                    return PRE_ESC;
                case 150:
                    return POST_REDUNDANTLY;
                case 149:
                    return POST;
                case 148:
                    return OR;
                case 147:
                    return OLD;
                case 146:
                    return NUM_OF;
                case 145:
                    return NULLABLE_BY_DEFAULT;
                case 144:
                    return NULLABLE;
                case 143:
                    return NOWARN_OP;
                case 142:
                    return NOWARN;
                case 141:
                    return NORMAL_EXAMPLE;
                case 140:
                    return FEASIBLE_BEHAVIOUR;
                case 139:
                    return FEASIBLE_BEHAVIOR;
                case 138:
                    return NORMAL_BEHAVIOUR;
                case 137:
                    return NORMAL_BEHAVIOR;
                case 136:
                    return NON_NULL;
                case 135:
                    return NONNULLELEMENTS;
                case 134:
                    return NESTED_CONTRACT_START;
                case 133:
                    return NESTED_CONTRACT_END;
                case 132:
                    return MONITORS_FOR;
                case 131:
                    return MONITORED;
                case 130:
                    return MODIFIES_REDUNDANTLY;
                case 129:
                    return MODIFIES;
                case 128:
                    return LOOP_MODIFIES;
                case 127:
                    return MODIFIABLE_REDUNDANTLY;
                case 126:
                    return MODIFIABLE;
                case 125:
                    return MODEL_PROGRAM;
                case 124:
                    return MIN;
                case 123:
                    return METHOD;
                case 122:
                    return MEASURED_BY_REDUNDANTLY;
                case 121:
                    return ESC_MEASURED_BY;
                case 120:
                    return MEASURED_BY;
                case 119:
                    return MAX;
                case 118:
                    return MAPS_REDUNDANTLY;
                case 117:
                    return MAPS;
                case 116:
                    return MAINTAINING_REDUNDANTLY;
                case 115:
                    return MAINTAINING;
                case 114:
                    return LOOP_INVARIANT_REDUNDANTLY;
                case 113:
                    return LOOP_INVARIANT_FREE;
                case 112:
                    return LOOP_INVARIANT;
                case 111:
                    return LOOP_CONTRACT;
                case 110:
                    return LBL;
                case 109:
                    return LBLPOS;
                case 108:
                    return LBLNEG;
                case 107:
                    return JAVA_MATH;
                case 106:
                    return IN_REDUNDANTLY;
                case 105:
                    return INVARIANT_REDUNDANTLY;
                case 104:
                    return NON_NULL_BY_DEFAULT;
                case 103:
                    return NO_STATE;
                case 102:
                    return TWO_STATE;
                case 101:
                    return INSTANCE;
                case 100:
                    return INITIALLY;
                case 99:
                    return INITIALIZER;
                case 98:
                    return IN;
                case 97:
                    return IMPLIES_THAT;
                case 96:
                    return HENCE_BY_REDUNDANTLY;
                case 95:
                    return HENCE_BY;
                case 94:
                    return HELPER;
                case 93:
                    return END;
                case 92:
                    return BEGIN;
                case 91:
                    return READ_ONLY;
                case 90:
                    return REP;
                case 89:
                    return PEER;
                case 88:
                    return FOR_EXAMPLE;
                case 87:
                    return FORALL;
                case 86:
                    return MATCH;
                case 85:
                    return LET;
                case 84:
                    return FORALLQ;
                case 83:
                    return FIELD;
                case 82:
                    return EXTRACT;
                case 81:
                    return EXSURES_REDUNDANTLY;
                case 80:
                    return EXSURES;
                case 79:
                    return EXISTS;
                case 78:
                    return EXCEPTIONAL_EXAMPLE;
                case 77:
                    return EXCEPTIONAL_BEHAVIOUR;
                case 76:
                    return EXCEPTIONAL_BEHAVIOR;
                case 75:
                    return EXAMPLE;
                case 74:
                    return ERASES;
                case 73:
                    return IMPLICATION_BACKWARD;
                case 72:
                    return IMPLICATION;
                case 71:
                    return EQUIVALENCE;
                case 70:
                    return REQUIRES_FREE;
                case 69:
                    return ENSURES_FREE;
                case 68:
                    return ENSURES_REDUNDANTLY;
                case 67:
                    return ENSURES;
                case 66:
                    return DURATION_REDUNDANTLY;
                case 65:
                    return DURATION;
                case 64:
                    return DIVERGES_REDUNDANTLY;
                case 63:
                    return DIVERGES;
                case 62:
                    return BY;
                case 61:
                    return NEW_OBJECTS;
                case 60:
                    return LOOP_SEPARATES;
                case 59:
                    return SEPARATES;
                case 58:
                    return LOOP_DETERMINES;
                case 57:
                    return DETERMINES;
                case 56:
                    return DECREASING_REDUNDANTLY;
                case 55:
                    return DECREASING;
                case 54:
                    return DECREASES_REDUNDANTLY;
                case 53:
                    return DECREASES;
                case 52:
                    return DECLASSIFIES;
                case 51:
                    return CONTINUE_BEHAVIOUR;
                case 50:
                    return CONTINUE_BEHAVIOR;
                case 49:
                    return CONTINUES_REDUNDANTLY;
                case 48:
                    return CONTINUES;
                case 47:
                    return CONSTRUCTOR;
                case 46:
                    return CONSTRAINT_REDUNDANTLY;
                case 45:
                    return CONSTRAINT;
                case 44:
                    return IMMUTABLE;
                case 43:
                    return CODE_SAFE_MATH;
                case 42:
                    return CODE_JAVA_MATH;
                case 41:
                    return CODE_BIGINT_MATH;
                case 40:
                    return CODE;
                case 39:
                    return CHOOSE_IF;
                case 38:
                    return CHOOSE;
                case 37:
                    return CAPTURES_REDUNDANTLY;
                case 36:
                    return CAPTURES;
                case 35:
                    return CALLABLE_REDUNDANTLY;
                case 34:
                    return CALLABLE;
                case 33:
                    return BREAK_BEHAVIOUR;
                case 32:
                    return BREAK_BEHAVIOR;
                case 31:
                    return BREAKS_REDUNDANTLY;
                case 30:
                    return BREAKS;
                case 29:
                    return BIGINT_MATH;
                case 28:
                    return BIGINT;
                case 27:
                    return BEHAVIOUR;
                case 26:
                    return BEHAVIOR;
                case 25:
                    return LEMMA;
                case 24:
                    return DATATYPE;
                case 23:
                    return AXIOM;
                case 22:
                    return ASSUME_REDUNDANTLY;
                case 21:
                    return ASSUME;
                case 20:
                    return ASSIGNABLE_REDUNDANTLY;
                case 19:
                    return ASSIGNABLE_FREE;
                case 18:
                    return ASSIGNABLE;
                case 17:
                    return ASSERT_REDUNDANTLY;
                case 16:
                    return JML_ASSERT;
                case 15:
                    return FAT_ARROW;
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
