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
        PREDICATE(25),
        LEMMA(26),
        BEHAVIOR(27),
        BEHAVIOUR(28),
        BIGINT(29),
        BIGINT_MATH(30),
        BREAKS(31),
        BREAKS_REDUNDANTLY(32),
        BREAK_BEHAVIOR(33),
        BREAK_BEHAVIOUR(34),
        CALLABLE(35),
        CALLABLE_REDUNDANTLY(36),
        CAPTURES(37),
        CAPTURES_REDUNDANTLY(38),
        CHOOSE(39),
        CHOOSE_IF(40),
        CODE(41),
        CODE_BIGINT_MATH(42),
        CODE_JAVA_MATH(43),
        CODE_SAFE_MATH(44),
        IMMUTABLE(45),
        CONSTRAINT(46),
        CONSTRAINT_REDUNDANTLY(47),
        CONSTRUCTOR(48),
        CONTINUES(49),
        CONTINUES_REDUNDANTLY(50),
        CONTINUE_BEHAVIOR(51),
        CONTINUE_BEHAVIOUR(52),
        DECLASSIFIES(53),
        DECREASES(54),
        DECREASES_REDUNDANTLY(55),
        DECREASING(56),
        DECREASING_REDUNDANTLY(57),
        DETERMINES(58),
        LOOP_DETERMINES(59),
        SEPARATES(60),
        LOOP_SEPARATES(61),
        NEW_OBJECTS(62),
        BY(63),
        DIVERGES(64),
        DIVERGES_REDUNDANTLY(65),
        DURATION(66),
        DURATION_REDUNDANTLY(67),
        ENSURES(68),
        ENSURES_REDUNDANTLY(69),
        ENSURES_FREE(70),
        REQUIRES_FREE(71),
        EQUIVALENCE(72),
        IMPLICATION(73),
        IMPLICATION_BACKWARD(74),
        ERASES(75),
        EXAMPLE(76),
        EXCEPTIONAL_BEHAVIOR(77),
        EXCEPTIONAL_BEHAVIOUR(78),
        EXCEPTIONAL_EXAMPLE(79),
        EXISTS(80),
        EXSURES(81),
        EXSURES_REDUNDANTLY(82),
        EXTRACT(83),
        FIELD(84),
        FORALLQ(85),
        LET(86),
        MATCH(87),
        FORALL(88),
        FOR_EXAMPLE(89),
        PEER(90),
        REP(91),
        READ_ONLY(92),
        BEGIN(93),
        END(94),
        HELPER(95),
        HENCE_BY(96),
        HENCE_BY_REDUNDANTLY(97),
        IMPLIES_THAT(98),
        IN(99),
        INITIALIZER(100),
        INITIALLY(101),
        INSTANCE(102),
        TWO_STATE(103),
        NO_STATE(104),
        NON_NULL_BY_DEFAULT(105),
        INVARIANT_REDUNDANTLY(106),
        IN_REDUNDANTLY(107),
        JAVA_MATH(108),
        LBLNEG(109),
        LBLPOS(110),
        LBL(111),
        LOOP_CONTRACT(112),
        LOOP_INVARIANT(113),
        LOOP_INVARIANT_FREE(114),
        LOOP_INVARIANT_REDUNDANTLY(115),
        MAINTAINING(116),
        MAINTAINING_REDUNDANTLY(117),
        MAPS(118),
        MAPS_REDUNDANTLY(119),
        MAX(120),
        MEASURED_BY(121),
        ESC_MEASURED_BY(122),
        MEASURED_BY_REDUNDANTLY(123),
        METHOD(124),
        MIN(125),
        MODEL_PROGRAM(126),
        MODIFIABLE(127),
        MODIFIABLE_REDUNDANTLY(128),
        LOOP_MODIFIES(129),
        MODIFIES(130),
        MODIFIES_REDUNDANTLY(131),
        MONITORED(132),
        MONITORS_FOR(133),
        NESTED_CONTRACT_END(134),
        NESTED_CONTRACT_START(135),
        NONNULLELEMENTS(136),
        NON_NULL(137),
        NORMAL_BEHAVIOR(138),
        NORMAL_BEHAVIOUR(139),
        FEASIBLE_BEHAVIOR(140),
        FEASIBLE_BEHAVIOUR(141),
        NORMAL_EXAMPLE(142),
        NOWARN(143),
        NOWARN_OP(144),
        NULLABLE(145),
        NULLABLE_BY_DEFAULT(146),
        NUM_OF(147),
        OLD(148),
        OR(149),
        POST(150),
        POST_REDUNDANTLY(151),
        PRE_ESC(152),
        PRE(153),
        PRE_REDUNDANTLY(154),
        PRODUCT(155),
        PURE(156),
        READABLE(157),
        REFINING(158),
        REPRESENTS(159),
        REPRESENTS_REDUNDANTLY(160),
        REQUIRES_REDUNDANTLY(161),
        RESULT(162),
        RETURNS(163),
        RETURNS_REDUNDANTLY(164),
        RETURN_BEHAVIOR(165),
        BACKARROW(166),
        RETURN_BEHAVIOUR(167),
        SAFE_MATH(168),
        SET(169),
        SIGNALS(170),
        SIGNALS_ONLY(171),
        SIGNALS_ONLY_REDUNDANTLY(172),
        SIGNALS_REDUNDANTLY(173),
        SPEC_BIGINT_MATH(174),
        SPEC_JAVA_MATH(175),
        SPEC_PACKAGE(176),
        SPEC_PRIVATE(177),
        SPEC_PROTECTED(178),
        SPEC_PUBLIC(179),
        SPEC_SAFE_MATH(180),
        STATIC_INITIALIZER(181),
        STRICTLY_PURE(182),
        SUBTYPE(183),
        SUCH_THAT(184),
        FROM_GOAL(185),
        SUM(186),
        TYPE(187),
        UNINITIALIZED(188),
        UNKNOWN_OP(189),
        UNKNOWN_OP_EQ(190),
        UNREACHABLE(191),
        WARN(192),
        WARN_OP(193),
        WHEN_REDUNDANTLY(194),
        WORKING_SPACE_ESC(195),
        WORKING_SPACE(196),
        WORKING_SPACE_REDUNDANTLY(197),
        WRITABLE(198),
        JML_LINE_COMMENT(199),
        SINGLE_LINE_COMMENT(200),
        JML_ENTER_MULTILINE_COMMENT(201),
        ENTER_JAVADOC_COMMENT(202),
        ENTER_JML_BLOCK_COMMENT(203),
        ENTER_MULTILINE_COMMENT(204),
        JML_BLOCK_COMMENT(205),
        JAVADOC_COMMENT(206),
        MULTI_LINE_COMMENT(207),
        JML_MULTI_LINE_COMMENT(208),
        COMMENT_CONTENT(209),
        ASSERT(210),
        ABSTRACT(211),
        BOOLEAN(212),
        BREAK(213),
        BYTE(214),
        CASE(215),
        CATCH(216),
        CHAR(217),
        CLASS(218),
        CONST(219),
        CONTINUE(220),
        _DEFAULT(221),
        DO(222),
        DOUBLE(223),
        ELSE(224),
        ENUM(225),
        EXTENDS(226),
        FALSE(227),
        FINAL(228),
        FINALLY(229),
        FLOAT(230),
        FOR(231),
        GOTO(232),
        IF(233),
        IMPLEMENTS(234),
        IMPORT(235),
        INSTANCEOF(236),
        INT(237),
        INTERFACE(238),
        LONG(239),
        NATIVE(240),
        NEW(241),
        NON_SEALED(242),
        NULL(243),
        PACKAGE(244),
        PERMITS(245),
        PRIVATE(246),
        PROTECTED(247),
        PUBLIC(248),
        RECORD(249),
        RETURN(250),
        SEALED(251),
        SHORT(252),
        STATIC(253),
        STRICTFP(254),
        SUPER(255),
        SWITCH(256),
        SYNCHRONIZED(257),
        THIS(258),
        THROW(259),
        THROWS(260),
        TRANSIENT(261),
        TRUE(262),
        TRY(263),
        VOID(264),
        VOLATILE(265),
        WHILE(266),
        YIELD(267),
        REQUIRES(268),
        TO(269),
        WITH(270),
        OPEN(271),
        OPENS(272),
        USES(273),
        MODULE(274),
        EXPORTS(275),
        PROVIDES(276),
        TRANSITIVE(277),
        WHEN(278),
        MODEL(279),
        GHOST(280),
        SOURCE(281),
        TRANSACTIONBEGIN(282),
        TRANSACTIONCOMMIT(283),
        TRANSACTIONFINISH(284),
        TRANSACTIONABORT(285),
        RETURNTYPE(286),
        LOOPSCOPE(287),
        METHODFRAME(288),
        EXEC(289),
        CONTINUETYPE(290),
        CCATCH(291),
        CCAT(292),
        BREAKTYPE(293),
        TYPEOF(294),
        SETSV(295),
        CATCHALL(296),
        COMMIT(297),
        FINISH(298),
        ABORT(299),
        RESULTARROW(300),
        LONG_LITERAL(301),
        INTEGER_LITERAL(302),
        DECIMAL_LITERAL(303),
        HEX_LITERAL(304),
        OCTAL_LITERAL(305),
        BINARY_LITERAL(306),
        FLOATING_POINT_LITERAL(307),
        DECIMAL_FLOATING_POINT_LITERAL(308),
        DECIMAL_EXPONENT(309),
        HEXADECIMAL_FLOATING_POINT_LITERAL(310),
        HEXADECIMAL_EXPONENT(311),
        HEX_DIGITS(312),
        UNICODE_ESCAPE(313),
        CHARACTER_LITERAL(314),
        STRING_LITERAL(315),
        ENTER_TEXT_BLOCK(316),
        TEXT_BLOCK_LITERAL(317),
        TEXT_BLOCK_CONTENT(318),
        IDENTIFIER(319),
        JML_IDENTIFIER(320),
        SVIDENTIFIER(321),
        KEYIDENTIFIER(322),
        NON_UNDERSCORE_LETTER(323),
        PART_LETTER(324),
        LPAREN(325),
        RPAREN(326),
        LBRACE(327),
        RBRACE(328),
        LBRACKET(329),
        RBRACKET(330),
        SEMICOLON(331),
        COMMA(332),
        DOTDOT(333),
        ELLIPSIS(334),
        DOT(335),
        AT(336),
        DOUBLECOLON(337),
        ASSIGN(338),
        LT(339),
        BANG(340),
        TILDE(341),
        HOOK(342),
        COLON(343),
        ARROW(344),
        EQ(345),
        GE(346),
        LE(347),
        NE(348),
        SC_AND(349),
        SC_OR(350),
        INCR(351),
        DECR(352),
        PLUS(353),
        MINUS(354),
        STAR(355),
        SLASH(356),
        BIT_AND(357),
        BIT_OR(358),
        XOR(359),
        REM(360),
        LSHIFT(361),
        SHARP(362),
        PLUSASSIGN(363),
        MINUSASSIGN(364),
        STARASSIGN(365),
        SLASHASSIGN(366),
        ANDASSIGN(367),
        ORASSIGN(368),
        XORASSIGN(369),
        REMASSIGN(370),
        LSHIFTASSIGN(371),
        RSIGNEDSHIFTASSIGN(372),
        RUNSIGNEDSHIFTASSIGN(373),
        RUNSIGNEDSHIFT(374),
        RSIGNEDSHIFT(375),
        GT(376),
        CTRL_Z(377),
        UNNAMED_PLACEHOLDER(378);

        private final int kind;

        Kind(int kind) {
            this.kind = kind;
        }

        public static Kind valueOf(int kind) {
            switch (kind) {
                case 378:
                    return UNNAMED_PLACEHOLDER;
                case 377:
                    return CTRL_Z;
                case 376:
                    return GT;
                case 375:
                    return RSIGNEDSHIFT;
                case 374:
                    return RUNSIGNEDSHIFT;
                case 373:
                    return RUNSIGNEDSHIFTASSIGN;
                case 372:
                    return RSIGNEDSHIFTASSIGN;
                case 371:
                    return LSHIFTASSIGN;
                case 370:
                    return REMASSIGN;
                case 369:
                    return XORASSIGN;
                case 368:
                    return ORASSIGN;
                case 367:
                    return ANDASSIGN;
                case 366:
                    return SLASHASSIGN;
                case 365:
                    return STARASSIGN;
                case 364:
                    return MINUSASSIGN;
                case 363:
                    return PLUSASSIGN;
                case 362:
                    return SHARP;
                case 361:
                    return LSHIFT;
                case 360:
                    return REM;
                case 359:
                    return XOR;
                case 358:
                    return BIT_OR;
                case 357:
                    return BIT_AND;
                case 356:
                    return SLASH;
                case 355:
                    return STAR;
                case 354:
                    return MINUS;
                case 353:
                    return PLUS;
                case 352:
                    return DECR;
                case 351:
                    return INCR;
                case 350:
                    return SC_OR;
                case 349:
                    return SC_AND;
                case 348:
                    return NE;
                case 347:
                    return LE;
                case 346:
                    return GE;
                case 345:
                    return EQ;
                case 344:
                    return ARROW;
                case 343:
                    return COLON;
                case 342:
                    return HOOK;
                case 341:
                    return TILDE;
                case 340:
                    return BANG;
                case 339:
                    return LT;
                case 338:
                    return ASSIGN;
                case 337:
                    return DOUBLECOLON;
                case 336:
                    return AT;
                case 335:
                    return DOT;
                case 334:
                    return ELLIPSIS;
                case 333:
                    return DOTDOT;
                case 332:
                    return COMMA;
                case 331:
                    return SEMICOLON;
                case 330:
                    return RBRACKET;
                case 329:
                    return LBRACKET;
                case 328:
                    return RBRACE;
                case 327:
                    return LBRACE;
                case 326:
                    return RPAREN;
                case 325:
                    return LPAREN;
                case 324:
                    return PART_LETTER;
                case 323:
                    return NON_UNDERSCORE_LETTER;
                case 322:
                    return KEYIDENTIFIER;
                case 321:
                    return SVIDENTIFIER;
                case 320:
                    return JML_IDENTIFIER;
                case 319:
                    return IDENTIFIER;
                case 318:
                    return TEXT_BLOCK_CONTENT;
                case 317:
                    return TEXT_BLOCK_LITERAL;
                case 316:
                    return ENTER_TEXT_BLOCK;
                case 315:
                    return STRING_LITERAL;
                case 314:
                    return CHARACTER_LITERAL;
                case 313:
                    return UNICODE_ESCAPE;
                case 312:
                    return HEX_DIGITS;
                case 311:
                    return HEXADECIMAL_EXPONENT;
                case 310:
                    return HEXADECIMAL_FLOATING_POINT_LITERAL;
                case 309:
                    return DECIMAL_EXPONENT;
                case 308:
                    return DECIMAL_FLOATING_POINT_LITERAL;
                case 307:
                    return FLOATING_POINT_LITERAL;
                case 306:
                    return BINARY_LITERAL;
                case 305:
                    return OCTAL_LITERAL;
                case 304:
                    return HEX_LITERAL;
                case 303:
                    return DECIMAL_LITERAL;
                case 302:
                    return INTEGER_LITERAL;
                case 301:
                    return LONG_LITERAL;
                case 300:
                    return RESULTARROW;
                case 299:
                    return ABORT;
                case 298:
                    return FINISH;
                case 297:
                    return COMMIT;
                case 296:
                    return CATCHALL;
                case 295:
                    return SETSV;
                case 294:
                    return TYPEOF;
                case 293:
                    return BREAKTYPE;
                case 292:
                    return CCAT;
                case 291:
                    return CCATCH;
                case 290:
                    return CONTINUETYPE;
                case 289:
                    return EXEC;
                case 288:
                    return METHODFRAME;
                case 287:
                    return LOOPSCOPE;
                case 286:
                    return RETURNTYPE;
                case 285:
                    return TRANSACTIONABORT;
                case 284:
                    return TRANSACTIONFINISH;
                case 283:
                    return TRANSACTIONCOMMIT;
                case 282:
                    return TRANSACTIONBEGIN;
                case 281:
                    return SOURCE;
                case 280:
                    return GHOST;
                case 279:
                    return MODEL;
                case 278:
                    return WHEN;
                case 277:
                    return TRANSITIVE;
                case 276:
                    return PROVIDES;
                case 275:
                    return EXPORTS;
                case 274:
                    return MODULE;
                case 273:
                    return USES;
                case 272:
                    return OPENS;
                case 271:
                    return OPEN;
                case 270:
                    return WITH;
                case 269:
                    return TO;
                case 268:
                    return REQUIRES;
                case 267:
                    return YIELD;
                case 266:
                    return WHILE;
                case 265:
                    return VOLATILE;
                case 264:
                    return VOID;
                case 263:
                    return TRY;
                case 262:
                    return TRUE;
                case 261:
                    return TRANSIENT;
                case 260:
                    return THROWS;
                case 259:
                    return THROW;
                case 258:
                    return THIS;
                case 257:
                    return SYNCHRONIZED;
                case 256:
                    return SWITCH;
                case 255:
                    return SUPER;
                case 254:
                    return STRICTFP;
                case 253:
                    return STATIC;
                case 252:
                    return SHORT;
                case 251:
                    return SEALED;
                case 250:
                    return RETURN;
                case 249:
                    return RECORD;
                case 248:
                    return PUBLIC;
                case 247:
                    return PROTECTED;
                case 246:
                    return PRIVATE;
                case 245:
                    return PERMITS;
                case 244:
                    return PACKAGE;
                case 243:
                    return NULL;
                case 242:
                    return NON_SEALED;
                case 241:
                    return NEW;
                case 240:
                    return NATIVE;
                case 239:
                    return LONG;
                case 238:
                    return INTERFACE;
                case 237:
                    return INT;
                case 236:
                    return INSTANCEOF;
                case 235:
                    return IMPORT;
                case 234:
                    return IMPLEMENTS;
                case 233:
                    return IF;
                case 232:
                    return GOTO;
                case 231:
                    return FOR;
                case 230:
                    return FLOAT;
                case 229:
                    return FINALLY;
                case 228:
                    return FINAL;
                case 227:
                    return FALSE;
                case 226:
                    return EXTENDS;
                case 225:
                    return ENUM;
                case 224:
                    return ELSE;
                case 223:
                    return DOUBLE;
                case 222:
                    return DO;
                case 221:
                    return _DEFAULT;
                case 220:
                    return CONTINUE;
                case 219:
                    return CONST;
                case 218:
                    return CLASS;
                case 217:
                    return CHAR;
                case 216:
                    return CATCH;
                case 215:
                    return CASE;
                case 214:
                    return BYTE;
                case 213:
                    return BREAK;
                case 212:
                    return BOOLEAN;
                case 211:
                    return ABSTRACT;
                case 210:
                    return ASSERT;
                case 209:
                    return COMMENT_CONTENT;
                case 208:
                    return JML_MULTI_LINE_COMMENT;
                case 207:
                    return MULTI_LINE_COMMENT;
                case 206:
                    return JAVADOC_COMMENT;
                case 205:
                    return JML_BLOCK_COMMENT;
                case 204:
                    return ENTER_MULTILINE_COMMENT;
                case 203:
                    return ENTER_JML_BLOCK_COMMENT;
                case 202:
                    return ENTER_JAVADOC_COMMENT;
                case 201:
                    return JML_ENTER_MULTILINE_COMMENT;
                case 200:
                    return SINGLE_LINE_COMMENT;
                case 199:
                    return JML_LINE_COMMENT;
                case 198:
                    return WRITABLE;
                case 197:
                    return WORKING_SPACE_REDUNDANTLY;
                case 196:
                    return WORKING_SPACE;
                case 195:
                    return WORKING_SPACE_ESC;
                case 194:
                    return WHEN_REDUNDANTLY;
                case 193:
                    return WARN_OP;
                case 192:
                    return WARN;
                case 191:
                    return UNREACHABLE;
                case 190:
                    return UNKNOWN_OP_EQ;
                case 189:
                    return UNKNOWN_OP;
                case 188:
                    return UNINITIALIZED;
                case 187:
                    return TYPE;
                case 186:
                    return SUM;
                case 185:
                    return FROM_GOAL;
                case 184:
                    return SUCH_THAT;
                case 183:
                    return SUBTYPE;
                case 182:
                    return STRICTLY_PURE;
                case 181:
                    return STATIC_INITIALIZER;
                case 180:
                    return SPEC_SAFE_MATH;
                case 179:
                    return SPEC_PUBLIC;
                case 178:
                    return SPEC_PROTECTED;
                case 177:
                    return SPEC_PRIVATE;
                case 176:
                    return SPEC_PACKAGE;
                case 175:
                    return SPEC_JAVA_MATH;
                case 174:
                    return SPEC_BIGINT_MATH;
                case 173:
                    return SIGNALS_REDUNDANTLY;
                case 172:
                    return SIGNALS_ONLY_REDUNDANTLY;
                case 171:
                    return SIGNALS_ONLY;
                case 170:
                    return SIGNALS;
                case 169:
                    return SET;
                case 168:
                    return SAFE_MATH;
                case 167:
                    return RETURN_BEHAVIOUR;
                case 166:
                    return BACKARROW;
                case 165:
                    return RETURN_BEHAVIOR;
                case 164:
                    return RETURNS_REDUNDANTLY;
                case 163:
                    return RETURNS;
                case 162:
                    return RESULT;
                case 161:
                    return REQUIRES_REDUNDANTLY;
                case 160:
                    return REPRESENTS_REDUNDANTLY;
                case 159:
                    return REPRESENTS;
                case 158:
                    return REFINING;
                case 157:
                    return READABLE;
                case 156:
                    return PURE;
                case 155:
                    return PRODUCT;
                case 154:
                    return PRE_REDUNDANTLY;
                case 153:
                    return PRE;
                case 152:
                    return PRE_ESC;
                case 151:
                    return POST_REDUNDANTLY;
                case 150:
                    return POST;
                case 149:
                    return OR;
                case 148:
                    return OLD;
                case 147:
                    return NUM_OF;
                case 146:
                    return NULLABLE_BY_DEFAULT;
                case 145:
                    return NULLABLE;
                case 144:
                    return NOWARN_OP;
                case 143:
                    return NOWARN;
                case 142:
                    return NORMAL_EXAMPLE;
                case 141:
                    return FEASIBLE_BEHAVIOUR;
                case 140:
                    return FEASIBLE_BEHAVIOR;
                case 139:
                    return NORMAL_BEHAVIOUR;
                case 138:
                    return NORMAL_BEHAVIOR;
                case 137:
                    return NON_NULL;
                case 136:
                    return NONNULLELEMENTS;
                case 135:
                    return NESTED_CONTRACT_START;
                case 134:
                    return NESTED_CONTRACT_END;
                case 133:
                    return MONITORS_FOR;
                case 132:
                    return MONITORED;
                case 131:
                    return MODIFIES_REDUNDANTLY;
                case 130:
                    return MODIFIES;
                case 129:
                    return LOOP_MODIFIES;
                case 128:
                    return MODIFIABLE_REDUNDANTLY;
                case 127:
                    return MODIFIABLE;
                case 126:
                    return MODEL_PROGRAM;
                case 125:
                    return MIN;
                case 124:
                    return METHOD;
                case 123:
                    return MEASURED_BY_REDUNDANTLY;
                case 122:
                    return ESC_MEASURED_BY;
                case 121:
                    return MEASURED_BY;
                case 120:
                    return MAX;
                case 119:
                    return MAPS_REDUNDANTLY;
                case 118:
                    return MAPS;
                case 117:
                    return MAINTAINING_REDUNDANTLY;
                case 116:
                    return MAINTAINING;
                case 115:
                    return LOOP_INVARIANT_REDUNDANTLY;
                case 114:
                    return LOOP_INVARIANT_FREE;
                case 113:
                    return LOOP_INVARIANT;
                case 112:
                    return LOOP_CONTRACT;
                case 111:
                    return LBL;
                case 110:
                    return LBLPOS;
                case 109:
                    return LBLNEG;
                case 108:
                    return JAVA_MATH;
                case 107:
                    return IN_REDUNDANTLY;
                case 106:
                    return INVARIANT_REDUNDANTLY;
                case 105:
                    return NON_NULL_BY_DEFAULT;
                case 104:
                    return NO_STATE;
                case 103:
                    return TWO_STATE;
                case 102:
                    return INSTANCE;
                case 101:
                    return INITIALLY;
                case 100:
                    return INITIALIZER;
                case 99:
                    return IN;
                case 98:
                    return IMPLIES_THAT;
                case 97:
                    return HENCE_BY_REDUNDANTLY;
                case 96:
                    return HENCE_BY;
                case 95:
                    return HELPER;
                case 94:
                    return END;
                case 93:
                    return BEGIN;
                case 92:
                    return READ_ONLY;
                case 91:
                    return REP;
                case 90:
                    return PEER;
                case 89:
                    return FOR_EXAMPLE;
                case 88:
                    return FORALL;
                case 87:
                    return MATCH;
                case 86:
                    return LET;
                case 85:
                    return FORALLQ;
                case 84:
                    return FIELD;
                case 83:
                    return EXTRACT;
                case 82:
                    return EXSURES_REDUNDANTLY;
                case 81:
                    return EXSURES;
                case 80:
                    return EXISTS;
                case 79:
                    return EXCEPTIONAL_EXAMPLE;
                case 78:
                    return EXCEPTIONAL_BEHAVIOUR;
                case 77:
                    return EXCEPTIONAL_BEHAVIOR;
                case 76:
                    return EXAMPLE;
                case 75:
                    return ERASES;
                case 74:
                    return IMPLICATION_BACKWARD;
                case 73:
                    return IMPLICATION;
                case 72:
                    return EQUIVALENCE;
                case 71:
                    return REQUIRES_FREE;
                case 70:
                    return ENSURES_FREE;
                case 69:
                    return ENSURES_REDUNDANTLY;
                case 68:
                    return ENSURES;
                case 67:
                    return DURATION_REDUNDANTLY;
                case 66:
                    return DURATION;
                case 65:
                    return DIVERGES_REDUNDANTLY;
                case 64:
                    return DIVERGES;
                case 63:
                    return BY;
                case 62:
                    return NEW_OBJECTS;
                case 61:
                    return LOOP_SEPARATES;
                case 60:
                    return SEPARATES;
                case 59:
                    return LOOP_DETERMINES;
                case 58:
                    return DETERMINES;
                case 57:
                    return DECREASING_REDUNDANTLY;
                case 56:
                    return DECREASING;
                case 55:
                    return DECREASES_REDUNDANTLY;
                case 54:
                    return DECREASES;
                case 53:
                    return DECLASSIFIES;
                case 52:
                    return CONTINUE_BEHAVIOUR;
                case 51:
                    return CONTINUE_BEHAVIOR;
                case 50:
                    return CONTINUES_REDUNDANTLY;
                case 49:
                    return CONTINUES;
                case 48:
                    return CONSTRUCTOR;
                case 47:
                    return CONSTRAINT_REDUNDANTLY;
                case 46:
                    return CONSTRAINT;
                case 45:
                    return IMMUTABLE;
                case 44:
                    return CODE_SAFE_MATH;
                case 43:
                    return CODE_JAVA_MATH;
                case 42:
                    return CODE_BIGINT_MATH;
                case 41:
                    return CODE;
                case 40:
                    return CHOOSE_IF;
                case 39:
                    return CHOOSE;
                case 38:
                    return CAPTURES_REDUNDANTLY;
                case 37:
                    return CAPTURES;
                case 36:
                    return CALLABLE_REDUNDANTLY;
                case 35:
                    return CALLABLE;
                case 34:
                    return BREAK_BEHAVIOUR;
                case 33:
                    return BREAK_BEHAVIOR;
                case 32:
                    return BREAKS_REDUNDANTLY;
                case 31:
                    return BREAKS;
                case 30:
                    return BIGINT_MATH;
                case 29:
                    return BIGINT;
                case 28:
                    return BEHAVIOUR;
                case 27:
                    return BEHAVIOR;
                case 26:
                    return LEMMA;
                case 25:
                    return PREDICATE;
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
