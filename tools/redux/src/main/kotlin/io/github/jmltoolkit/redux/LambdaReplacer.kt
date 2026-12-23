/* This file is part of jmltoolkit project - https://github.com/jmltoolkit
 * jmltk is licensed under the Lesser GNU General Public License Version 2 and Apache License
 * SPDX-License-Identifier: LGPL-3.0-or-later Apache-2.0
 */
package io.github.jmltoolkit.redux

import com.github.javaparser.Position
import com.github.javaparser.StaticJavaParser.parseType
import com.github.javaparser.ast.Modifier
import com.github.javaparser.ast.Node
import com.github.javaparser.ast.NodeList
import com.github.javaparser.ast.body.ClassOrInterfaceDeclaration
import com.github.javaparser.ast.body.MethodDeclaration
import com.github.javaparser.ast.body.Parameter
import com.github.javaparser.ast.body.TypeDeclaration
import com.github.javaparser.ast.expr.BooleanLiteralExpr
import com.github.javaparser.ast.expr.CharLiteralExpr
import com.github.javaparser.ast.expr.DoubleLiteralExpr
import com.github.javaparser.ast.expr.Expression
import com.github.javaparser.ast.expr.IntegerLiteralExpr
import com.github.javaparser.ast.expr.LambdaExpr
import com.github.javaparser.ast.expr.LongLiteralExpr
import com.github.javaparser.ast.expr.ObjectCreationExpr
import com.github.javaparser.ast.expr.StringLiteralExpr
import com.github.javaparser.ast.stmt.BlockStmt
import com.github.javaparser.ast.stmt.ExpressionStmt
import com.github.javaparser.ast.stmt.ReturnStmt
import com.github.javaparser.ast.type.ClassOrInterfaceType
import com.github.javaparser.ast.type.VoidType
import com.github.javaparser.utils.Pair
import io.github.jmltoolkit.utils.Helper

/**
 * Replaces lambda expression by an internal named class.
 *
 *
 * Code was donated by Carsten Czisky @ciskar
 */
class LambdaReplacer(private val nameGenerator: NameGenerator) : Transformer {
    override fun apply(a: Node): Node = Helper.findAndApply(LambdaExpr::class.java, a) { expr: LambdaExpr -> this.rewriteLambda(expr) }

    private fun rewriteLambda(expr: LambdaExpr): Node {
        val enclosingType = expr.getParentNodeOfType(
            TypeDeclaration::class.java
        )
        check(!enclosingType.isEmpty) { "LambdaExpr is not enclosed in a type declaration" }
        val decl = liftToInnerClass(expr)
        enclosingType.get().addMember(decl)
        return instantiate(decl)
    }

    private fun instantiate(decl: ClassOrInterfaceDeclaration): ObjectCreationExpr {
        val type = ClassOrInterfaceType(null, decl.nameAsString)
        return ObjectCreationExpr(null, type, NodeList())
    }

    private fun liftToInnerClass(lambdaExpr: LambdaExpr): ClassOrInterfaceDeclaration {
        val sai = findSingleAbstractInterface(lambdaExpr)
        val interfazeName = sai.a
        val method = sai.b
        val name = nameGenerator.generate("__GENERATED_", lambdaExpr.range.orElse(null).begin)
        val it = ClassOrInterfaceDeclaration(NodeList(), false, name)
        it.addImplementedType(interfazeName)
        method.addModifier(Modifier.DefaultKeyword.PUBLIC)
        method.addAnnotation(Override::class.java)
        attachLambdaBody(method, lambdaExpr)
        it.addMember(method)
        return it
    }

    private fun attachLambdaBody(method: MethodDeclaration, lambdaExpr: LambdaExpr) {
        val body = when (val lambdaBody = lambdaExpr.body) {
            is BlockStmt -> lambdaBody.clone()

            is ExpressionStmt -> {
                val expression = lambdaBody.expression.clone()
                if (method.type is VoidType) {
                    BlockStmt(NodeList(ExpressionStmt(expression)))
                } else {
                    BlockStmt(NodeList(ReturnStmt(expression)))
                }
            }

            else -> throw IllegalStateException("Unsupported lambda body: $lambdaBody")
        }
        method.setBody(body)
    }

    private fun findSingleAbstractInterface(lambdaExpr: LambdaExpr): Pair<String, MethodDeclaration> {
        val type = assignToType(lambdaExpr)
        return if (type == null) {
            inferDefaultAbstractInterface(lambdaExpr)
        } else {
            Pair(
                type.nameAsString,
                MethodDeclaration()
            )
        }
    }

    private fun inferDefaultAbstractInterface(lambdaExpr: LambdaExpr): Pair<String, MethodDeclaration> {
        val interfaze: String
        val md = MethodDeclaration()
        val returnType = inferReturnType(lambdaExpr)

        when (lambdaExpr.parameters.size) {
            0 -> {
                if (returnType == null) {
                    interfaze = "Runnable"
                    md.setName("run")
                    md.setType(VoidType())
                } else {
                    interfaze = "java.util.function.Supplier<$returnType>"
                    md.setName("get")
                    md.setType(parseType(returnType))
                }
            }

            1 -> {
                val firstParam = parameterTypeName(lambdaExpr.parameters.first())
                if (returnType == null) {
                    interfaze = "java.util.function.Consumer<$firstParam>"
                    md.setName("accept")
                    md.setType(VoidType())
                } else {
                    interfaze = "java.util.function.Function<$firstParam, $returnType>"
                    md.setName("apply")
                    md.setType(parseType(returnType))
                }
            }

            2 -> {
                val firstParam = parameterTypeName(lambdaExpr.parameters.first())
                val secondParam = parameterTypeName(lambdaExpr.parameters[1])
                if (returnType == null) {
                    interfaze = "java.util.function.BiConsumer<$firstParam,$secondParam>"
                    md.setName("accept")
                    md.setType(VoidType())
                } else {
                    interfaze = "java.util.function.BiFunction<$firstParam, $secondParam, $returnType>"
                    md.setName("apply")
                    md.setType(parseType(returnType))
                }
            }

            else -> throw IllegalStateException("ASM could not be infered")
        }
        for (parameter in lambdaExpr.parameters) {
            val clone = parameter.clone()
            if (clone.type.isUnknownType) {
                val resolved = runCatching { parameter.resolve().type.describe() }.getOrNull()
                if (resolved != null) {
                    clone.setType(parseType(resolved))
                }
            }
            md.addParameter(clone)
        }
        return Pair(interfaze, md)
    }

    private fun inferReturnType(lambdaExpr: LambdaExpr): String? {
        val body = lambdaExpr.body
        if (body is BlockStmt) {
            val last = body.statements.lastOrNull()
            val expression = (last as? ReturnStmt)?.expression?.orElse(null) ?: return null
            return inferExpressionType(expression)
        }

        val expression = lambdaExpr.expressionBody.orElse(null)
            ?: (body as? ExpressionStmt)?.expression
            ?: return null
        return inferExpressionType(expression)
    }

    private fun inferExpressionType(expression: Expression): String? = try {
        val type = expression.calculateResolvedType()
        if (type.isVoid) null else type.describe()
    } catch (ignored: RuntimeException) {
        inferLiteralType(expression)
    }

    private fun inferLiteralType(expression: Expression): String? = when (expression) {
        is IntegerLiteralExpr -> "int"
        is LongLiteralExpr -> "long"
        is BooleanLiteralExpr -> "boolean"
        is CharLiteralExpr -> "char"
        is StringLiteralExpr -> "java.lang.String"
        is DoubleLiteralExpr -> if (expression.value.lowercase().endsWith("f")) "float" else "double"
        else -> null
    }

    private fun parameterTypeName(parameter: Parameter): String =
        parameter.typeAsString.takeIf { it.isNotBlank() } ?: "Object"

    private fun assignToType(lambdaExpr: LambdaExpr): ClassOrInterfaceType? {
        // TODO infer the functional interface from the lambda's resolved target type.
        return null
    }
}

/**
 * generates names guaranteeing uniqueness in generated names by onw instance of NameGenerator
 */
class NameGenerator {
    private val generatedNames: MutableSet<String> = HashSet()

    fun generate(prefix: String, pos: Position?): String = generate(prefix, pos, null)

    private fun generate(prefix: String, pos: Position?, counter: Int?): String {
        val line = pos?.line
        var newName = prefix + "L" + line
        if (counter != null) {
            newName += "_$counter"
        }
        if (generatedNames.contains(newName)) {
            return generate(prefix, pos, if (counter != null) counter + 1 else 0)
        }
        generatedNames.add(newName)
        return newName
    }
}
