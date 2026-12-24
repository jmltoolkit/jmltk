/* This file is part of jmltoolkit project - https://github.com/jmltoolkit
 * jmltk is licensed under the Lesser GNU General Public License Version 2 and Apache License
 * SPDX-License-Identifier: LGPL-3.0-or-later Apache-2.0
 */
package io.github.jmltoolkit.stat

/**
 * Per-operator weights used by [ExpressionComplexity] to compute a deterministic complexity
 * score for a specification expression.
 *
 * The XML reporter constructs this with its defaults, e.g.:
 * ```
 * val costs = ExpressionCosts(plus = 2, call = 3)
 * val score = expression.accept(ExpressionComplexity(), costs)
 * ```
 *
 * @property plus cost of binary `+` (and unary `+`)
 * @property minus cost of binary `-` (and unary `-`)
 * @property times cost of binary `*`
 * @property div cost of binary `/`
 * @property rem cost of binary `%`
 * @property and cost of logical/bitwise `&&` and `&`
 * @property or cost of logical/bitwise `||` and `|`
 * @property xor cost of bitwise `^`
 * @property shift cost of `<<`, `>>` and `>>>`
 * @property comparison cost of relational and equality operators
 * @property implication cost of JML logical connectives such as `==>`
 * @property call cost of a method invocation
 * @property index cost of an array access
 * @property lnot cost of logical complement `!`
 * @property bnot cost of bitwise complement `~`
 * @property unary cost of prefix/postfix increment and decrement
 * @property quantor base cost of a quantified expression
 * @property binderCostsPerVariable cost of each quantified/let variable
 * @property nullLiteral cost of `null`
 * @property charLiteral cost of a char literal
 * @property stringLiteral cost of a string/text-block literal
 * @property booleanLiteral cost of a boolean literal
 * @property integerLiteral cost of an int literal
 * @property longLiteral cost of a long literal
 * @property doubleLiteral cost of a floating-point literal
 * @property name cost of a name or `this` reference
 * @property conditional cost of a ternary conditional
 * @property cast cost of a cast
 * @property assign cost of an assignment
 * @property let cost of a `\let` expression
 * @property instanceof cost of `instanceof`
 * @property fieldAccess cost of a field selection
 * @property objectCreation cost of `new`
 * @property lambda cost of a lambda expression
 * @property switchEntry cost of a switch entry
 * @property match cost of a JML `\match` expression
 * @property typeExpr cost of a JML `\type(...)` expression
 * @property binaryInfix cost of a JML binary infix operator
 * @author Alexander Weigl
 * @version 1 (02.06.22)
 */
data class ExpressionCosts(
    val plus: Int = 1,
    val minus: Int = 1,
    val times: Int = 1,
    val div: Int = 1,
    val rem: Int = 1,
    val and: Int = 1,
    val or: Int = 1,
    val xor: Int = 1,
    val shift: Int = 1,
    val comparison: Int = 1,
    val implication: Int = 1,
    val call: Int = 2,
    val index: Int = 1,
    val lnot: Int = 1,
    val bnot: Int = 1,
    val unary: Int = 1,
    val quantor: Int = 3,
    val binderCostsPerVariable: Int = 1,
    val nullLiteral: Int = 0,
    val charLiteral: Int = 0,
    val stringLiteral: Int = 0,
    val booleanLiteral: Int = 0,
    val integerLiteral: Int = 0,
    val longLiteral: Int = 0,
    val doubleLiteral: Int = 0,
    val name: Int = 0,
    val conditional: Int = 2,
    val cast: Int = 1,
    val assign: Int = 1,
    val let: Int = 1,
    val instanceof: Int = 1,
    val fieldAccess: Int = 1,
    val objectCreation: Int = 1,
    val lambda: Int = 1,
    val switchEntry: Int = 1,
    val match: Int = 1,
    val typeExpr: Int = 1,
    val binaryInfix: Int = 1,
) {
    /** Backwards-compatible name for [plus]. */
    val sum: Int get() = plus

    /** Backwards-compatible name for [div]. */
    val divide: Int get() = div

    /** Backwards-compatible name for [times]. */
    val mult: Int get() = times

    /** Backwards-compatible name for [rem]. */
    val mod: Int get() = rem

    /** Backwards-compatible name for [and]. */
    val land: Int get() = and

    /** Backwards-compatible name for [or]. */
    val lor: Int get() = or

    /** Backwards-compatible name for [and]. */
    val band: Int get() = and

    /** Backwards-compatible name for [or]. */
    val bor: Int get() = or

    /** Backwards-compatible name for [call]. */
    val methodCall: Int get() = call
}
