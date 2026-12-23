/* This file is part of jmltoolkit project - https://github.com/jmltoolkit
 * jmltk is licensed under the Lesser GNU General Public License Version 2 and Apache License
 * SPDX-License-Identifier: LGPL-3.0-or-later Apache-2.0
 */
package io.github.jmltoolkit.redux

import com.github.javaparser.StaticJavaParser.parseType
import com.github.javaparser.ast.Modifier
import com.github.javaparser.ast.Modifier.DefaultKeyword.ABSTRACT
import com.github.javaparser.ast.Modifier.DefaultKeyword.FINAL
import com.github.javaparser.ast.Modifier.DefaultKeyword.JML_NON_NULL
import com.github.javaparser.ast.Modifier.DefaultKeyword.PRIVATE
import com.github.javaparser.ast.Modifier.DefaultKeyword.PUBLIC
import com.github.javaparser.ast.Modifier.DefaultKeyword.STATIC
import com.github.javaparser.ast.Node
import com.github.javaparser.ast.NodeList
import com.github.javaparser.ast.body.ClassOrInterfaceDeclaration
import com.github.javaparser.ast.body.CompactConstructorDeclaration
import com.github.javaparser.ast.body.ConstructorDeclaration
import com.github.javaparser.ast.body.Parameter
import com.github.javaparser.ast.body.RecordDeclaration
import com.github.javaparser.ast.comments.Comment
import com.github.javaparser.ast.expr.BinaryExpr
import com.github.javaparser.ast.expr.BinaryExpr.Operator.AND
import com.github.javaparser.ast.expr.BinaryExpr.Operator.EQUALS
import com.github.javaparser.ast.expr.BooleanLiteralExpr
import com.github.javaparser.ast.expr.Expression
import com.github.javaparser.ast.expr.FieldAccessExpr
import com.github.javaparser.ast.expr.MethodCallExpr
import com.github.javaparser.ast.expr.NameExpr
import com.github.javaparser.ast.expr.SimpleName
import com.github.javaparser.ast.expr.StringLiteralExpr
import com.github.javaparser.ast.jml.body.JmlBodyClauseKind
import com.github.javaparser.ast.jml.body.JmlBodyClauseKeyword
import com.github.javaparser.ast.jml.body.JmlClassExprDeclaration
import com.github.javaparser.ast.jml.doc.JmlDocModifier
import com.github.javaparser.ast.jml.expr.JmlQuantifiedExpr
import com.github.javaparser.ast.stmt.BlockStmt
import com.github.javaparser.ast.stmt.LocalClassDeclarationStmt
import com.github.javaparser.ast.stmt.LocalRecordDeclarationStmt
import com.github.javaparser.ast.stmt.ReturnStmt
import com.github.javaparser.ast.type.PrimitiveType
import java.util.ArrayDeque
import java.util.Collections
import java.util.IdentityHashMap
import java.util.Queue

/**
 * Transforms every [RecordDeclaration] in a tree into an equivalent plain Java class.
 *
 * A record `record Point(int x, int y) {}` becomes a `final class Point` with private final
 * fields, accessors, a canonical constructor, `equals`/`hashCode`/`toString`, and (when
 * `addSpecification` is true) JML contracts/invariants. The generated class does not
 * `extend java.lang.Record`, because `javac` rejects explicit extension of that class; the
 * output is intended to compile as ordinary Java. Constructor contracts are not emitted because
 * the core pretty printer currently does not print them; a follow-up core printer change can
 * re-enable them.
 *
 * @param addSpecification generate JML method contracts and class invariants
 * @param addBodies when true (default) generated methods are concrete; when false the class is
 *   declared `abstract` and generated `equals`, `hashCode` and `toString` are abstract (no
 *   method bodies), which keeps the output compilable.
 * @param useInvariantFree emit `invariant_free` clauses when true, otherwise `axiom`
 * @author weigl
 * @see [Java SE 25](https://docs.oracle.com/en/java/javase/25/language/records.html)
 * @since 2026-03-11
 */
class RecordClassBuilder(
    val addSpecification: Boolean = true,
    val addBodies: Boolean = true,
    val useInvariantFree: Boolean = true
) : Transformer {

    private val invariantKind: JmlBodyClauseKeyword =
        if (useInvariantFree) JmlBodyClauseKeyword.INVARIANT_FREE else JmlBodyClauseKeyword.AXIOM

    /**
     * Converts all records reachable from [a] in place and returns the (possibly replaced) root.
     *
     * For example, calling this on a compilation unit containing `record Point(int x) {}` leaves a
     * `ClassOrInterfaceDeclaration` named `Point` where the record was.
     */
    override fun apply(a: Node): Node {
        val queue: Queue<Node> = ArrayDeque()
        val visited: MutableSet<Node> = Collections.newSetFromMap(IdentityHashMap())
        queue.add(a)
        var result: Node = a
        while (queue.isNotEmpty()) {
            val node = queue.poll()
            if (!visited.add(node)) continue
            if (node is RecordDeclaration) {
                val clazz = transform(node)
                val parent = node.parentNode.orElse(null)
                if (parent is LocalRecordDeclarationStmt) {
                    // A local class cannot carry the `static` modifier even though local records are
                    // implicitly static; remove it so the rewritten method still parses/compiles.
                    if (node !== a) {
                        clazz.modifiers.removeAll { it.keyword == STATIC }
                    }
                    if (parent.parentNode.isPresent) {
                        parent.replace(LocalClassDeclarationStmt(clazz))
                    }
                    if (node === a) result = clazz
                    queue.addAll(clazz.childNodes)
                } else if (parent != null && node.replace(clazz)) {
                    if (node === a) result = clazz
                    queue.addAll(clazz.childNodes)
                } else if (parent == null) {
                    if (node === a) result = clazz
                    queue.addAll(clazz.childNodes)
                } else {
                    queue.addAll(node.childNodes)
                }
            } else {
                queue.addAll(node.childNodes)
            }
        }
        return result
    }

    private fun transform(recordDeclaration: RecordDeclaration): ClassOrInterfaceDeclaration {
        val clazz = ClassOrInterfaceDeclaration()
        clazz.setName(recordDeclaration.nameAsString)
        clazz.setModifiers(NodeList(recordDeclaration.modifiers.map { it.clone() }))
        if (clazz.modifiers.none { it.keyword == FINAL }) {
            clazz.addModifier(FINAL)
        }
        if ((recordDeclaration.isNestedType || recordDeclaration.isLocalRecordDeclaration) &&
            clazz.modifiers.none { it.keyword == STATIC }
        ) {
            clazz.addModifier(STATIC)
        }
        if (!addBodies && clazz.modifiers.none { it.keyword == ABSTRACT }) {
            clazz.modifiers.removeAll { it.keyword == FINAL }
            clazz.addModifier(ABSTRACT)
        }
        for (typeParameter in recordDeclaration.typeParameters) {
            clazz.addTypeParameter(typeParameter.clone())
        }
        for (implementedType in recordDeclaration.implementedTypes) {
            clazz.addImplementedType(implementedType.clone())
        }
        for (annotation in recordDeclaration.annotations) {
            clazz.addAnnotation(annotation.clone())
        }
        recordDeclaration.comment.ifPresent { clazz.setComment(it.clone()) }
        addGenerated(clazz, javaClass.simpleName)

        for (parameter in recordDeclaration.parameters) {
            val field = clazz.addField(
                parameter.type.clone(),
                parameter.nameAsString,
                PRIVATE,
                FINAL
            )
            for (modifier in parameter.modifiers) {
                if (field.modifiers.none { it.keyword == modifier.keyword }) {
                    field.modifiers.add(modifier.clone())
                }
            }
            field.annotations.addAll(parameter.annotations.map { it.clone() })
            addGenerated(field, javaClass.simpleName)

            // Only create a getter if there is no explicit zero-argument accessor with that name.
            // Overloaded methods with the component name do not suppress the implicit accessor.
            if (recordDeclaration.getMethodsBySignature(parameter.nameAsString).isEmpty()) {
                val getter = clazz.addMethod(parameter.nameAsString)
                getter.setType(parameter.type.clone())
                getter.addModifier(PUBLIC, FINAL)
                for (mod in parameter.modifiers) {
                    if (mod.keyword is JmlDocModifier) {
                        getter.modifiers.add(mod.clone())
                    }
                }
                getter.body.get().addStatement(ReturnStmt(parameter.nameAsExpression))
                addGenerated(getter, javaClass.simpleName)
            }
        }

        val canonicalConstructor = findCanonicalConstructor(recordDeclaration)
        createConstructor(recordDeclaration, clazz, canonicalConstructor)

        val generatedEquals = createEquals(recordDeclaration, clazz)
        val generatedHashCode = createHashCode(recordDeclaration, clazz)
        if (addSpecification && generatedEquals && generatedHashCode) {
            attachTypeSpecExpr(clazz) {
                equalFieldsEqualRecords(recordDeclaration, this)
            }
            attachTypeSpecExpr(clazz) {
                addModifier(PUBLIC, STATIC)
                kind = JmlBodyClauseKind(invariantKind)
                setName(SimpleName("eq_reflexivity"))
                val q = JmlQuantifiedExpr()
                q.binder = JmlQuantifiedExpr.JmlDefaultBinder.FORALL
                addQuantifiedVariables(q, recordDeclaration, "a")
                q.expressions.add(MethodCallExpr(NameExpr("a"), SimpleName("equals"), NodeList(NameExpr("a"))))
                invariant = q
                this
            }
            attachTypeSpecExpr(clazz) {
                addModifier(PUBLIC, STATIC)
                kind = JmlBodyClauseKind(invariantKind)
                setName(SimpleName("eq_symm"))
                val q = JmlQuantifiedExpr()
                q.binder = JmlQuantifiedExpr.JmlDefaultBinder.FORALL
                addQuantifiedVariables(q, recordDeclaration, "a", "b")
                q.expressions.add(MethodCallExpr(NameExpr("a"), SimpleName("equals"), NodeList(NameExpr("b"))))
                q.expressions.add(MethodCallExpr(NameExpr("b"), SimpleName("equals"), NodeList(NameExpr("a"))))
                invariant = q
                this
            }
            attachTypeSpecExpr(clazz) {
                addModifier(PUBLIC, STATIC)
                kind = JmlBodyClauseKind(invariantKind)
                setName(SimpleName("eq_trans"))
                val q = JmlQuantifiedExpr()
                q.binder = JmlQuantifiedExpr.JmlDefaultBinder.FORALL
                addQuantifiedVariables(q, recordDeclaration, "a", "b", "c")
                val aEqualsB = MethodCallExpr(NameExpr("a"), SimpleName("equals"), NodeList(NameExpr("b")))
                val bEqualsC = MethodCallExpr(NameExpr("b"), SimpleName("equals"), NodeList(NameExpr("c")))
                val aEqualsC = MethodCallExpr(NameExpr("a"), SimpleName("equals"), NodeList(NameExpr("c")))
                q.expressions.add(BinaryExpr(aEqualsB, bEqualsC, AND))
                q.expressions.add(aEqualsC)
                invariant = q
                this
            }
            attachTypeSpecExpr(clazz) {
                addModifier(PUBLIC, STATIC)
                kind = JmlBodyClauseKind(invariantKind)
                setName(SimpleName("eq_to_hash"))
                val q = JmlQuantifiedExpr()
                q.binder = JmlQuantifiedExpr.JmlDefaultBinder.FORALL
                addQuantifiedVariables(q, recordDeclaration, "a", "b")
                val aEqualsB = MethodCallExpr(NameExpr("a"), SimpleName("equals"), NodeList(NameExpr("b")))
                val aHash = MethodCallExpr(NameExpr("a"), SimpleName("hashCode"))
                val bHash = MethodCallExpr(NameExpr("b"), SimpleName("hashCode"))
                q.expressions.add(aEqualsB)
                q.expressions.add(BinaryExpr(aHash, bHash, EQUALS))
                invariant = q
                this
            }
        }

        createToString(recordDeclaration, clazz)

        for (member in recordDeclaration.members) {
            if (member is CompactConstructorDeclaration) continue
            if (member is ConstructorDeclaration && isCanonicalConstructor(member, recordDeclaration)) continue
            clazz.addMember(member.clone())
        }
        return clazz
    }

    private fun addQuantifiedVariables(
        q: JmlQuantifiedExpr,
        recordDeclaration: RecordDeclaration,
        vararg names: String
    ) {
        for (name in names) {
            q.addVariable(parseType(recordDeclaration.nameAsString), name)
        }
    }

    private fun attachTypeSpecExpr(
        clazz: ClassOrInterfaceDeclaration,
        fn: JmlClassExprDeclaration.() -> JmlClassExprDeclaration?
    ): JmlClassExprDeclaration? {
        val jml = JmlClassExprDeclaration()
        jml.setJmlTags(NodeList<SimpleName>())
        jml.setModifiers(NodeList<Modifier>())
        val result = jml.fn()
        if (result != null) {
            clazz.addMember(result)
        }
        return result
    }

    private fun findCanonicalConstructor(recordDeclaration: RecordDeclaration): ConstructorDeclaration? =
        recordDeclaration.members.filterIsInstance<ConstructorDeclaration>()
            .firstOrNull { isCanonicalConstructor(it, recordDeclaration) }

    private fun isCanonicalConstructor(
        constructor: ConstructorDeclaration,
        recordDeclaration: RecordDeclaration
    ): Boolean {
        if (constructor.parameters.size != recordDeclaration.parameters.size) return false
        return constructor.parameters.indices.all { index ->
            typesMatch(constructor.parameters[index], recordDeclaration.parameters[index])
        }
    }

    private fun typesMatch(a: Parameter, b: Parameter): Boolean {
        val left = a.type.asString()
        val right = b.type.asString()
        return left == right || left.substringAfterLast('.') == right.substringAfterLast('.')
    }

    private fun createConstructor(
        recordDeclaration: RecordDeclaration,
        clazz: ClassOrInterfaceDeclaration,
        canonicalConstructor: ConstructorDeclaration?
    ) {
        val compactConstructor = recordDeclaration.compactConstructors.firstOrNull()
        val constructor: ConstructorDeclaration = when {
            canonicalConstructor != null -> {
                val copy = canonicalConstructor.clone()
                if (compactConstructor != null) {
                    val body = BlockStmt()
                    compactConstructor.body.statements.forEach { body.addStatement(it.clone()) }
                    copy.body.orElse(BlockStmt()).statements.forEach { body.addStatement(it.clone()) }
                    copy.setBody(body)
                }
                copy
            }

            compactConstructor != null -> {
                val copy = ConstructorDeclaration()
                copy.setName(recordDeclaration.nameAsString)
                copy.setModifiers(NodeList(compactConstructor.modifiers.map { it.clone() }))
                copy.annotations.addAll(compactConstructor.annotations.map { it.clone() })
                compactConstructor.comment.ifPresent { copy.setComment(it.clone()) }
                for (parameter in recordDeclaration.parameters) {
                    copy.addParameter(parameter.clone())
                }
                val body = BlockStmt()
                compactConstructor.body.statements.forEach { body.addStatement(it.clone()) }
                for (parameter in recordDeclaration.parameters) {
                    body.addStatement("this.${parameter.nameAsString} = ${parameter.nameAsString};")
                }
                copy.setBody(body)
                addGenerated(copy, javaClass.simpleName)
                copy
            }

            else -> {
                val copy = ConstructorDeclaration()
                copy.setName(recordDeclaration.nameAsString)
                copy.setModifiers(PUBLIC)
                for (parameter in recordDeclaration.parameters) {
                    val clone = parameter.clone()
                    copy.addParameter(clone)
                    copy.body.get().addStatement("this.${clone.nameAsString} = ${clone.nameAsString};")
                }
                addGenerated(copy, javaClass.simpleName)
                copy
            }
        }
        // Constructor contracts are currently not printed by the core pretty printer, so none are
        // attached here to avoid silently losing a specification when the output is printed.
        clazz.addMember(constructor)
    }

    private fun createToString(
        recordDeclaration: RecordDeclaration,
        clazz: ClassOrInterfaceDeclaration
    ) {
        val hasNoToString = recordDeclaration.getMethodsBySignature("toString").isEmpty()
        if (hasNoToString) {
            val toString = clazz.addMethod("toString", PUBLIC, JML_NON_NULL)
            if (addBodies) {
                toString.addModifier(FINAL)
            } else {
                toString.addModifier(ABSTRACT)
            }
            toString.addAnnotation(Override::class.java)
            toString.setType(String::class.java)
            if (addBodies) {
                val concatBuilder = ConcatBuilder()
                concatBuilder.addStr(clazz.nameAsString + "[")
                val parameters = recordDeclaration.parameters
                for (i in parameters.indices) {
                    val parameter = parameters.get(i)
                    concatBuilder.addStr(parameter.nameAsString + "=")
                    concatBuilder.addVar(parameter.nameAsString)
                    if (i < parameters.size - 1) {
                        concatBuilder.addStr(", ")
                    }
                }
                concatBuilder.addStr("]")
                toString.body.get().addStatement(ReturnStmt(concatBuilder.expr))
            } else {
                toString.setBody(null)
            }
            addGenerated(toString, javaClass.simpleName)
        }
    }

    private fun createHashCode(
        recordDeclaration: RecordDeclaration,
        clazz: ClassOrInterfaceDeclaration
    ): Boolean {
        val hasNoHashcode = recordDeclaration.getMethodsBySignature("hashCode").isEmpty()
        if (hasNoHashcode) {
            val hashCode = clazz.addMethod("hashCode", PUBLIC)
            if (addBodies) {
                hashCode.addModifier(FINAL)
            } else {
                hashCode.addModifier(ABSTRACT)
            }
            hashCode.addAnnotation(Override::class.java)
            hashCode.setType(Integer.TYPE)
            if (addBodies) {
                val args = recordDeclaration.parameters.map { it.nameAsExpression as Expression }
                hashCode.body.get()
                    .addStatement(ReturnStmt(callObjects("hash", NodeList(args))))
            } else {
                hashCode.setBody(null)
            }
            addGenerated(hashCode, javaClass.simpleName)
            if (addSpecification) {
                attachContract(
                    hashCode,
                    """
                    public normal_behavior
                    ensures true; requires true;
                    assignable \strictly_nothing;
                    """
                )
            }
        }
        return hasNoHashcode
    }

    private fun createEquals(
        recordDeclaration: RecordDeclaration,
        clazz: ClassOrInterfaceDeclaration
    ): Boolean {
        val hasNoEquals =
            recordDeclaration.getMethodsBySignature("equals", "java.lang.Object").isEmpty() &&
                recordDeclaration.getMethodsBySignature("equals", "Object").isEmpty()
        if (hasNoEquals) {
            val equals = clazz.addMethod("equals", PUBLIC)
            if (addBodies) {
                equals.addModifier(FINAL)
            } else {
                equals.addModifier(ABSTRACT)
            }
            equals.addAnnotation(Override::class.java)
            equals.setType(java.lang.Boolean.TYPE)
            val objectType = parseType("java.lang.Object")
            equals.parameters.add(Parameter(NodeList(), objectType, SimpleName("o")))

            val typeName = recordDeclaration.nameAsString
            val sameContent = recordDeclaration.parameters.joinToString(" && ") { parameter ->
                val pname = parameter.nameAsString
                val cast = "(($typeName)o).$pname"
                if (parameter.type is PrimitiveType) {
                    "this.$pname == $cast"
                } else {
                    "(this.$pname == null ? $cast == null : this.$pname.equals($cast))"
                }
            }.ifEmpty { "true" }

            if (addSpecification) {
                attachContract(
                    equals,
                    """
                    public normal_behavior
                    requires true;
                    ensures (o != null && o instanceof $typeName && $sameContent) <==> \result;
                    ensures (this == o) ==> \result;
                    ensures o != null && hashCode() != o.hashCode() ==> !\result;
                    ensures o == null ==> !\result;
                    assignable \strictly_nothing;
                    """
                )
            }

            if (addBodies) {
                val body = equals.body.get()
                body.addStatement("if (this == o) return true;")
                body.addStatement("if (!(o instanceof ${clazz.nameAsString})) return false;")
                body.addStatement("final ${clazz.nameAsString} that = (${clazz.nameAsString}) o;")

                val equalFields = recordDeclaration.parameters
                    .map { callObjects("equals", it.nameAsExpression, FieldAccessExpr(NameExpr("that"), it.nameAsString)) }
                    .reduceOrNull { a, b -> BinaryExpr(a, b, AND) }

                body.addStatement(ReturnStmt(equalFields ?: BooleanLiteralExpr(true)))
            } else {
                equals.setBody(null)
            }
            addGenerated(equals, javaClass.simpleName)
        }
        return hasNoEquals
    }

    private fun callObjects(method: String, vararg exprs: Expression): Expression =
        callObjects(method, exprs.toMutableList())

    private fun callObjects(method: String, exprs: MutableList<Expression>): Expression {
        val objects = FieldAccessExpr(FieldAccessExpr(NameExpr("java"), "util"), "Objects")
        return MethodCallExpr(objects, method, NodeList(exprs))
    }

    private class ConcatBuilder {
        var expr: Expression? = null

        fun addStr(s: String?): ConcatBuilder = concat(StringLiteralExpr(s))

        fun concat(expr: Expression?): ConcatBuilder {
            if (this.expr == null) {
                this.expr = expr
            } else {
                this.expr = BinaryExpr(this.expr, expr, BinaryExpr.Operator.PLUS)
            }
            return this
        }

        fun addVar(s: String?): ConcatBuilder = concat(NameExpr(s))
    }

    private fun equalFieldsEqualRecords(
        recordDeclaration: RecordDeclaration,
        invariant: JmlClassExprDeclaration
    ): JmlClassExprDeclaration? {
        if (recordDeclaration.parameters.isEmpty()) {
            return null
        }

        invariant.addModifier(PUBLIC)
        invariant.addModifier(STATIC)
        invariant.setKind(JmlBodyClauseKind(invariantKind))
        invariant.setName(SimpleName("id_means_equals"))
        val q = JmlQuantifiedExpr()
        q.binder = JmlQuantifiedExpr.JmlDefaultBinder.FORALL
        addQuantifiedVariables(q, recordDeclaration, "a", "b")
        val fieldsEqual = recordDeclaration.parameters
            .map { it.nameAsString }
            .map {
                BinaryExpr(
                    FieldAccessExpr(NameExpr("a"), it),
                    FieldAccessExpr(NameExpr("b"), it),
                    EQUALS
                )
            }
            .reduceOrNull { acc, expr -> BinaryExpr(acc, expr, AND) }
            ?: BooleanLiteralExpr(true)
        q.expressions.add(fieldsEqual)
        q.expressions.add(MethodCallExpr(NameExpr("a"), SimpleName("equals"), NodeList(NameExpr("b"))))
        invariant.invariant = q
        return invariant
    }
}
