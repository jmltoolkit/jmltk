/* This file is part of jmltoolkit project - https://github.com/jmltoolkit
 * jmltk is licensed under the Lesser GNU General Public License Version 2 and Apache License
 * SPDX-License-Identifier: LGPL-3.0-or-later Apache-2.0
 */
package io.github.jmltoolkit.vcg

import com.github.javaparser.JavaParser
import com.github.javaparser.ParserConfiguration
import com.github.javaparser.ast.CompilationUnit
import com.github.javaparser.ast.body.ClassOrInterfaceDeclaration
import com.github.javaparser.ast.body.TypeDeclaration
import com.github.javaparser.ast.expr.BinaryExpr
import com.github.javaparser.ast.expr.BooleanLiteralExpr
import com.github.javaparser.ast.expr.Expression
import com.github.javaparser.ast.expr.SimpleName
import com.github.javaparser.ast.jml.body.JmlBodyClauseKeyword
import com.github.javaparser.ast.jml.body.JmlClassExprDeclaration
import com.github.javaparser.ast.jml.expr.JmlLabelExpr

/**
 * The `\invariant_for(..)` code transformation: the statically-visible class
 * invariants of a type are gathered, and folded into a single large expression
 * in which every invariant clause is wrapped in a `\lblpos` label carrying the
 * clause's identity.
 *
 *   `(\lblpos inv_1 e1 && \lblpos inv_2 e2 && ...)`
 *
 * The labels keep the individual clauses addressable after the fold; the engine
 * later disappears them while translating (the label of a failed conjunct will
 * identify the clause that was violated).
 *
 * Statically-visible invariants are those declared on the type itself and on its
 * superclasses / superinterfaces; the concrete type's clauses come first, the
 * ancestors' afterwards (declaration order within each type). Only the plain
 * `invariant` clause kind is collected — `invariant_redundantly` duplicates a
 * proof obligation and `invariant_free` is not checked, so both are ignored.
 */
object InvariantFold {

    /** One invariant clause as declared on an owner type. */
    data class Invariant(val label: String, val expression: Expression)

    /**
     * Collects the statically-visible invariants of [type]. Clones the clause
     * expressions so the synthesized fold never steals AST nodes from the source
     * compilation unit. With [staticOnly] only `static invariant` clauses are
     * collected — the fold of `\static_invariant_for(T.class)` must not contain
     * instance invariants (they read `this`, which a static method has no
     * declaration for).
     */
    @JvmStatic
    fun invariantsOf(type: TypeDeclaration<*>, staticOnly: Boolean = false): List<Invariant> {
        val out = ArrayList<Invariant>()
        collect(type, out, LinkedHashSet(), staticOnly)
        return out
    }

    private fun collect(
        type: TypeDeclaration<*>,
        out: MutableList<Invariant>,
        seen: MutableSet<String>,
        staticOnly: Boolean,
    ) {
        val id = try {
            type.resolve().qualifiedName
        } catch (e: Exception) {
            type.nameAsString + "@" + (type.range.orElse(null)?.toString() ?: System.identityHashCode(type))
        }
        if (!seen.add(id)) return
        var n = 1
        for (m in type.members) {
            if (m !is JmlClassExprDeclaration || m.kind.value != JmlBodyClauseKeyword.INVARIANT) continue
            if (staticOnly && !m.hasModifier(com.github.javaparser.ast.Modifier.DefaultKeyword.STATIC)) continue
            val label = m.name.orElse(null)?.asString() ?: "inv_${type.nameAsString}_$n"
            n++
            out.add(Invariant(label, m.invariant.clone()))
        }
        // statically-visible ancestors: resolve through the symbol solver so
        // superclasses/interfaces in other compilation units are included too
        val cls = type as? ClassOrInterfaceDeclaration ?: return
        for (t in cls.extendedTypes + cls.implementedTypes) {
            val decl = try {
                t.resolve().asReferenceType().typeDeclaration.orElse(null)
            } catch (e: Exception) {
                null
            } ?: continue
            val rawAnc = try {
                decl.toAst().orElse(null) as? TypeDeclaration<*>
            } catch (e: Exception) {
                null
            }
            val anc = rawAnc?.let { withJmlMembers(it, decl.qualifiedName) }
            if (anc != null) {
                collect(anc, out, seen, staticOnly)
                continue
            }
            // fallback for resolvers without an AST view: scan the same CU
            val qn = try {
                decl.qualifiedName
            } catch (e: Exception) {
                null
            } ?: continue
            val cu = cls.findAncestor(CompilationUnit::class.java).orElse(null) ?: continue
            val fallback = cu.findAll(ClassOrInterfaceDeclaration::class.java).firstOrNull {
                try {
                    it.resolve().qualifiedName == qn
                } catch (e: Exception) {
                    false
                }
            } ?: continue
            collect(fallback, out, seen, staticOnly)
        }
    }

    /** A type AST parsed by a symbol-solver type solver may come from a parser
     *  configuration without JML processing (comments stripped). Reparse its source
     *  file with JML enabled when the AST has no JML members, so cross-file
     *  ancestors contribute their invariants too. */
    private fun withJmlMembers(type: TypeDeclaration<*>, qualifiedName: String): TypeDeclaration<*> {
        if (type.members.any { it is JmlClassExprDeclaration }) return type
        val cu = type.findAncestor(CompilationUnit::class.java).orElse(null) ?: return type
        val path = cu.storage.orElse(null)?.path ?: return type
        return try {
            val parser = JavaParser(
                ParserConfiguration()
                    .setProcessJml(true)
                    .setLanguageLevel(ParserConfiguration.LanguageLevel.JAVA_21)
            )
            val reparsed = parser.parse(path).result.orElse(null) ?: return type
            reparsed.findAll(TypeDeclaration::class.java).firstOrNull { t ->
                try {
                    t.resolve().qualifiedName == qualifiedName
                } catch (e: Exception) {
                    t.nameAsString == type.nameAsString
                }
            } ?: type
        } catch (e: Exception) {
            type
        }
    }

    /**
     * Folds [invariants] into one large conjunction of `\lblpos`-labeled clauses.
     * An empty list folds to `true`.
     */
    @JvmStatic
    fun fold(invariants: List<Invariant>): Expression {
        if (invariants.isEmpty()) return BooleanLiteralExpr(true)
        var acc: Expression? = null
        for (inv in invariants) {
            val labeled = JmlLabelExpr(JmlLabelExpr.Kind.POSITIVE, SimpleName(inv.label), inv.expression)
            acc = if (acc == null) labeled else BinaryExpr(acc, labeled, BinaryExpr.Operator.AND)
        }
        return acc!!
    }
}
