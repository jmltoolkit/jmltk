/* This file is part of jmltoolkit project - https://github.com/jmltoolkit
 * jmltk is licensed under the Lesser GNU General Public License Version 2 and Apache License
 * SPDX-License-Identifier: LGPL-3.0-or-later Apache-2.0
 */
package io.github.jmltoolkit.redux

import com.github.javaparser.Position
import com.github.javaparser.StaticJavaParser.parseClassOrInterfaceType
import com.github.javaparser.StaticJavaParser.parseExpression
import com.github.javaparser.StaticJavaParser.parseType
import com.github.javaparser.ast.Modifier
import com.github.javaparser.ast.Node
import com.github.javaparser.ast.NodeList
import com.github.javaparser.ast.body.ClassOrInterfaceDeclaration
import com.github.javaparser.ast.body.ConstructorDeclaration
import com.github.javaparser.ast.body.FieldDeclaration
import com.github.javaparser.ast.body.InitializerDeclaration
import com.github.javaparser.ast.body.MethodDeclaration
import com.github.javaparser.ast.body.Parameter
import com.github.javaparser.ast.body.TypeDeclaration
import com.github.javaparser.ast.body.VariableDeclarator
import com.github.javaparser.ast.expr.AssignExpr
import com.github.javaparser.ast.expr.CastExpr
import com.github.javaparser.ast.expr.ConditionalExpr
import com.github.javaparser.ast.expr.Expression
import com.github.javaparser.ast.expr.FieldAccessExpr
import com.github.javaparser.ast.expr.LambdaExpr
import com.github.javaparser.ast.expr.MethodCallExpr
import com.github.javaparser.ast.expr.Name
import com.github.javaparser.ast.expr.NameExpr
import com.github.javaparser.ast.expr.ObjectCreationExpr
import com.github.javaparser.ast.expr.SuperExpr
import com.github.javaparser.ast.expr.ThisExpr
import com.github.javaparser.ast.stmt.BlockStmt
import com.github.javaparser.ast.stmt.ExpressionStmt
import com.github.javaparser.ast.stmt.ReturnStmt
import com.github.javaparser.ast.type.ClassOrInterfaceType
import com.github.javaparser.ast.type.ReferenceType
import com.github.javaparser.ast.type.TypeParameter
import com.github.javaparser.ast.type.VoidType
import com.github.javaparser.resolution.MethodUsage
import com.github.javaparser.resolution.TypeSolver
import com.github.javaparser.resolution.declarations.ResolvedTypeParameterDeclaration
import com.github.javaparser.resolution.declarations.ResolvedValueDeclaration
import com.github.javaparser.resolution.logic.FunctionalInterfaceLogic
import com.github.javaparser.resolution.logic.MethodResolutionLogic
import com.github.javaparser.resolution.types.ResolvedType
import com.github.javaparser.symbolsolver.javaparsermodel.JavaParserFacade
import io.github.jmltoolkit.utils.Helper
import java.util.LinkedHashMap
import java.util.LinkedHashSet

/**
 * Replaces lambda expressions by generated named classes implementing the inferred target
 * functional interface.
 *
 * A lambda `a -> a > 10` whose target is `Predicate<Integer>` becomes an inner class
 * `__GENERATED_L... implements java.util.function.Predicate<java.lang.Integer>` with a
 * `public boolean test(java.lang.Integer a)` method, and the expression is replaced by a
 * construction of that class. Captured locals/parameters are passed through constructor
 * parameters and fields. Explicit `this`/`super` and implicit outer-instance member references
 * are rebound to the enclosing instance (or to a captured `$outer` field in interface static
 * nested classes).
 *
 * Code was donated by Carsten Czisky @ciskar
 */
class LambdaReplacer(private val nameGenerator: NameGenerator = NameGenerator()) : Transformer {
    override fun apply(a: Node): Node =
        Helper.findAndApply(LambdaExpr::class.java, a) { expr: LambdaExpr -> rewriteLambda(expr, nested = false) }

    private fun rewriteLambda(expr: LambdaExpr, nested: Boolean): Node {
        // Rewrite nested lambdas while they are still in their source lexical context so their
        // target/capture resolution is not affected by the generated enclosing lambda class.
        Helper.findAndApply(LambdaExpr::class.java, expr.body) { inner -> rewriteLambda(inner, nested = true) }

        val enclosingType = expr.getParentNodeOfType(TypeDeclaration::class.java)
        check(enclosingType.isPresent) { "LambdaExpr is not enclosed in a type declaration" }
        val lexicalType = enclosingType.get()
        val target = resolveFunctionalTarget(expr)
        val captures = collectCaptures(expr)
        val outerReferences = analyzeOuterReferences(expr, lexicalType)
        val staticContext = isStaticContext(expr)
        val needsOuter = !staticContext && usesEnclosingInstance(expr, lexicalType)
        val canUseInnerClass = lexicalType is ClassOrInterfaceDeclaration && !lexicalType.isInterface
        val nonStaticInner = needsOuter && canUseInnerClass
        val captureOuter = needsOuter && !canUseInnerClass
        val isStaticClass = !nonStaticInner

        val allCaptures = captures.toMutableList()
        if (captureOuter) {
            allCaptures.add(
                Capture(
                    name = OUTER_FIELD,
                    type = typeWithTypeParameters(lexicalType),
                    resolvedType = null,
                    argumentExpression = "this"
                )
            )
        }
        val typeVariables = collectTypeVariables(target, allCaptures, captureOuter, lexicalType, isStaticClass)
        val name = nameGenerator.generate("__GENERATED_", expr.range.orElse(null)?.begin)
        val decl = buildClass(expr, target, name, allCaptures, isStaticClass, typeVariables)
        lexicalType.addMember(decl)

        rewriteLambdaBody(decl.methods.single(), lexicalType, nonStaticInner, captureOuter, outerReferences)
        return instantiate(decl, allCaptures, typeVariables, scopeWithThis = nonStaticInner && nested)
    }

    private fun buildClass(
        lambdaExpr: LambdaExpr,
        target: FunctionalTarget,
        name: String,
        captures: List<Capture>,
        isStaticClass: Boolean,
        typeVariables: List<TypeVariableInfo>
    ): ClassOrInterfaceDeclaration {
        val clazz = ClassOrInterfaceDeclaration(NodeList(), false, name)
        clazz.addModifier(Modifier.DefaultKeyword.PUBLIC)
        if (isStaticClass) {
            clazz.addModifier(Modifier.DefaultKeyword.STATIC)
        }
        for (typeVariable in typeVariables) {
            val bounds = NodeList(typeVariable.bounds.map { parseClassOrInterfaceType(it) })
            clazz.addTypeParameter(TypeParameter(typeVariable.name, bounds))
        }
        clazz.addImplementedType(parseClassOrInterfaceType(target.interfaceName))

        for (capture in captures) {
            clazz.addField(
                parseType(capture.type),
                capture.name,
                Modifier.DefaultKeyword.PRIVATE,
                Modifier.DefaultKeyword.FINAL
            )
        }
        if (captures.isNotEmpty()) {
            val constructor = ConstructorDeclaration()
            constructor.setName(name)
            constructor.setModifiers(Modifier.DefaultKeyword.PUBLIC)
            for (capture in captures) {
                constructor.addParameter(parseType(capture.type), capture.name)
                constructor.body.get().addStatement("this.${capture.name} = ${capture.name};")
            }
            clazz.addMember(constructor)
        }

        val method = MethodDeclaration()
        method.setName(target.methodName)
        method.setType(parseType(target.returnType))
        method.addModifier(Modifier.DefaultKeyword.PUBLIC)
        method.addAnnotation(Override::class.java)
        for (exceptionType in target.exceptionTypes) {
            method.addThrownException(parseType(exceptionType) as ReferenceType)
        }
        for (i in lambdaExpr.parameters.indices) {
            val parameter = lambdaExpr.parameters[i]
            val resolvedParam = Parameter(parseType(target.parameterTypes[i]), parameter.nameAsString)
            resolvedParam.annotations.addAll(parameter.annotations.map { it.clone() })
            resolvedParam.modifiers.addAll(parameter.modifiers.map { it.clone() })
            method.addParameter(resolvedParam)
        }
        attachLambdaBody(method, lambdaExpr)
        clazz.addMember(method)
        return clazz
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

    private fun instantiate(
        decl: ClassOrInterfaceDeclaration,
        captures: List<Capture>,
        typeVariables: List<TypeVariableInfo>,
        scopeWithThis: Boolean
    ): ObjectCreationExpr {
        val typeArguments = if (typeVariables.isEmpty()) {
            ""
        } else {
            "<" + typeVariables.joinToString(", ") { it.name } + ">"
        }
        val type = parseClassOrInterfaceType(decl.nameAsString + typeArguments)
        val arguments = NodeList(
            captures.map { capture ->
                parseExpression(capture.argumentExpression ?: capture.name)
            }
        )
        return ObjectCreationExpr(if (scopeWithThis) ThisExpr() else null, type, arguments)
    }

    private fun rewriteLambdaBody(
        method: MethodDeclaration,
        enclosingType: TypeDeclaration<*>,
        nonStaticInner: Boolean,
        captureOuter: Boolean,
        outerReferences: OuterReferences
    ) {
        if (!nonStaticInner && !captureOuter) return
        val body = method.body.orElseThrow()
        for (thisExpr in body.findAll(ThisExpr::class.java)) {
            if (nonStaticInner) {
                if (!thisExpr.typeName.isPresent) {
                    thisExpr.setTypeName(Name(enclosingType.nameAsString))
                }
            } else {
                val qualifier = thisExpr.typeName.map { it.asString() }.orElse(null)
                if (qualifier == null || qualifier == enclosingType.nameAsString ||
                    qualifier == enclosingType.fullyQualifiedName.orElse(null)
                ) {
                    thisExpr.replace(NameExpr(OUTER_FIELD))
                }
            }
        }
        for (superExpr in body.findAll(SuperExpr::class.java)) {
            if (nonStaticInner) {
                if (!superExpr.typeName.isPresent) {
                    superExpr.setTypeName(Name(enclosingType.nameAsString))
                }
            } else {
                superExpr.replace(NameExpr(OUTER_FIELD))
            }
        }
        if (outerReferences.methodNames.isNotEmpty()) {
            for (call in body.findAll(MethodCallExpr::class.java)) {
                if (call.scope.isPresent) continue
                if (call.nameAsString in outerReferences.methodNames) {
                    call.setScope(outerScopeExpression(enclosingType, nonStaticInner))
                }
            }
        }
        if (outerReferences.fieldNames.isNotEmpty()) {
            for (nameExpr in body.findAll(NameExpr::class.java)) {
                if (nameExpr.nameAsString !in outerReferences.fieldNames) continue
                nameExpr.replace(
                    FieldAccessExpr(outerScopeExpression(enclosingType, nonStaticInner), nameExpr.nameAsString)
                )
            }
        }
    }

    private fun outerScopeExpression(enclosingType: TypeDeclaration<*>, nonStaticInner: Boolean): Expression =
        if (nonStaticInner) {
            ThisExpr(Name(enclosingType.nameAsString))
        } else {
            NameExpr(OUTER_FIELD)
        }

    private data class FunctionalTarget(
        val interfaceName: String,
        val methodName: String,
        val returnType: String,
        val parameterTypes: List<String>,
        val exceptionTypes: List<String> = emptyList(),
        val resolvedInterfaceType: ResolvedType? = null,
        val resolvedReturnType: ResolvedType? = null,
        val resolvedParameterTypes: List<ResolvedType> = emptyList(),
        val resolvedExceptionTypes: List<ResolvedType> = emptyList()
    )

    private data class Capture(
        val name: String,
        val type: String,
        val resolvedType: ResolvedType? = null,
        val argumentExpression: String? = null
    )

    private data class TypeVariableInfo(val name: String, val bounds: List<String>)

    private data class OuterReferences(
        val methodNames: Set<String>,
        val fieldNames: Set<String>
    )

    private fun resolveFunctionalTarget(lambdaExpr: LambdaExpr): FunctionalTarget {
        val resolvedTarget = resolveTargetType(lambdaExpr)
        if (resolvedTarget != null && resolvedTarget.isReferenceType) {
            val usage = functionalMethod(resolvedTarget)
            if (usage != null) {
                val refType = resolvedTarget.asReferenceType()
                val returnType = usage.returnType().let { normalizeType(refType.useThisTypeParametersOnTheGivenType(it)) }
                val params = (0 until usage.getNoParams()).map { index ->
                    normalizeType(refType.useThisTypeParametersOnTheGivenType(usage.getParamType(index)))
                }
                val exceptions = usage.exceptionTypes().map { exception ->
                    normalizeType(refType.useThisTypeParametersOnTheGivenType(exception))
                }
                return FunctionalTarget(
                    implementableTypeString(resolvedTarget),
                    usage.name,
                    describeType(returnType),
                    params.map { describeType(it) },
                    exceptions.map { describeType(it) }.distinct(),
                    resolvedTarget,
                    returnType,
                    params,
                    exceptions
                )
            }
        }
        return inferDefaultFunctionalTarget(lambdaExpr)
    }

    private fun functionalMethod(target: ResolvedType): MethodUsage? =
        FunctionalInterfaceLogic.getFunctionalMethod(target).orElse(null)

    private fun resolveTargetType(lambdaExpr: LambdaExpr): ResolvedType? {
        val parent = lambdaExpr.parentNode.orElse(null)
        return try {
            when (parent) {
                is VariableDeclarator -> parent.type.resolve()
                is AssignExpr -> parent.target.calculateResolvedType()
                is ReturnStmt -> resolveReturnTarget(lambdaExpr, parent)
                is CastExpr -> parent.type.resolve()
                is MethodCallExpr -> resolveCallArgument(lambdaExpr, parent)
                is ObjectCreationExpr -> lambdaExpr.calculateResolvedType()
                is ConditionalExpr -> resolveConditionalTarget(lambdaExpr, parent)
                else -> lambdaExpr.calculateResolvedType()
            }
        } catch (ignored: RuntimeException) {
            null
        }
    }

    private fun resolveReturnTarget(lambdaExpr: LambdaExpr, returnStmt: ReturnStmt): ResolvedType? {
        var ancestor: Node? = returnStmt.parentNode.orElse(null)
        while (ancestor != null) {
            if (ancestor is LambdaExpr) {
                val outerTarget = resolveTargetType(ancestor) ?: return null
                val method = functionalMethod(outerTarget) ?: return null
                return method.returnType()
            }
            if (ancestor is MethodDeclaration) {
                return ancestor.type.resolve()
            }
            if (ancestor is ConstructorDeclaration) {
                return null
            }
            ancestor = ancestor.parentNode.orElse(null)
        }
        return null
    }

    private fun resolveCallArgument(lambdaExpr: LambdaExpr, call: MethodCallExpr): ResolvedType? {
        val position = call.arguments.indexOfFirst { it === lambdaExpr }
        if (position < 0) {
            return lambdaExpr.calculateResolvedType()
        }
        val typeSolver = typeSolverOf(call)
        var usageType: ResolvedType? = null
        if (typeSolver != null) {
            usageType = runCatching {
                val facade = JavaParserFacade.get(typeSolver)
                val usage = facade.solveMethodAsUsage(call)
                MethodResolutionLogic.getMethodUsageExplicitAndVariadicParameterType(usage, position)
            }.getOrNull()
            if (usageType != null && collectFreeTypeVariableNames(usageType).isEmpty()) {
                return usageType
            }
        }
        val calculated = runCatching { lambdaExpr.calculateResolvedType() }.getOrNull()
        if (calculated != null) {
            return calculated
        }
        if (usageType != null) {
            return usageType
        }
        val declaration = runCatching { call.resolve() }.getOrNull()
        if (declaration != null && position < declaration.numberOfParams) {
            return declaration.getParam(position).type
        }
        return lambdaExpr.calculateResolvedType()
    }

    private fun collectFreeTypeVariableNames(type: ResolvedType?): Set<String> {
        val names = LinkedHashSet<String>()
        val map = LinkedHashMap<String, ResolvedTypeParameterDeclaration>()
        collectResolvedTypeVariables(type, map)
        names.addAll(map.keys)
        return names
    }

    private fun typeSolverOf(node: Node): TypeSolver? {
        val resolver = runCatching { node.getSymbolResolver() }.getOrNull() ?: return null
        var current: Class<*>? = resolver.javaClass
        while (current != null) {
            try {
                val field = current.getDeclaredField("typeSolver")
                field.isAccessible = true
                return field.get(resolver) as? TypeSolver
            } catch (_: NoSuchFieldException) {
                current = current.superclass
            } catch (_: RuntimeException) {
                return null
            }
        }
        return null
    }

    private fun resolveConditionalTarget(lambdaExpr: LambdaExpr, conditional: ConditionalExpr): ResolvedType? {
        runCatching { conditional.calculateResolvedType() }.getOrNull()?.let { return it }
        var ancestor: Node? = conditional.parentNode.orElse(null)
        while (ancestor != null) {
            if (ancestor is ReturnStmt) {
                return resolveReturnTarget(lambdaExpr, ancestor)
            }
            if (ancestor is VariableDeclarator) {
                return ancestor.type.resolve()
            }
            if (ancestor is TypeDeclaration<*> || ancestor is LambdaExpr) {
                return null
            }
            ancestor = ancestor.parentNode.orElse(null)
        }
        return null
    }

    private fun inferDefaultFunctionalTarget(lambdaExpr: LambdaExpr): FunctionalTarget {
        val returnType = inferReturnType(lambdaExpr)
        val parameterTypes = lambdaExpr.parameters.map { boxed(parameterTypeName(it, lambdaExpr)) }
        val arity = lambdaExpr.parameters.size
        val interfaze: String
        val methodName: String
        when (arity) {
            0 -> if (returnType == null) {
                interfaze = "Runnable"
                methodName = "run"
            } else {
                interfaze = "java.util.function.Supplier<$returnType>"
                methodName = "get"
            }

            1 -> if (returnType == null) {
                interfaze = "java.util.function.Consumer<${parameterTypes[0]}>"
                methodName = "accept"
            } else {
                interfaze = "java.util.function.Function<${parameterTypes[0]}, $returnType>"
                methodName = "apply"
            }

            2 -> if (returnType == null) {
                interfaze = "java.util.function.BiConsumer<${parameterTypes[0]}, ${parameterTypes[1]}>"
                methodName = "accept"
            } else {
                interfaze = "java.util.function.BiFunction<${parameterTypes[0]}, ${parameterTypes[1]}, $returnType>"
                methodName = "apply"
            }

            else -> throw IllegalStateException("ASM could not be infered")
        }
        return FunctionalTarget(interfaze, methodName, returnType ?: "void", parameterTypes)
    }

    private fun inferReturnType(lambdaExpr: LambdaExpr): String? {
        val body = lambdaExpr.body
        if (body is BlockStmt) {
            val returns = body.findAll(ReturnStmt::class.java)
                .filter { returnStmt ->
                    var parent: Node? = returnStmt.parentNode.orElse(null)
                    while (parent != null && parent !== lambdaExpr) {
                        if (parent is LambdaExpr) return@filter false
                        parent = parent.parentNode.orElse(null)
                    }
                    parent === lambdaExpr
                }
            val values = returns.mapNotNull { returnStmt ->
                returnStmt.expression.orElse(null)?.let { inferExpressionType(it) }
            }
            if (values.isEmpty()) {
                return null
            }
            return boxed(values.first())
        }

        val expression = lambdaExpr.expressionBody.orElse(null)
            ?: (body as? ExpressionStmt)?.expression
            ?: return null
        val inferred = inferExpressionType(expression)
        return inferred?.let { boxed(it) }
    }

    private fun inferExpressionType(expression: Expression): String? {
        try {
            val type = expression.calculateResolvedType()
            if (type.isVoid) return null
            return normalizeType(type).let { describeType(it) }
        } catch (error: RuntimeException) {
            return inferLiteralType(expression)
                ?: throw IllegalStateException("Cannot infer type of lambda expression body: $expression", error)
        }
    }

    private fun inferLiteralType(expression: Expression): String? = when (expression) {
        is com.github.javaparser.ast.expr.IntegerLiteralExpr -> "int"

        is com.github.javaparser.ast.expr.LongLiteralExpr -> "long"

        is com.github.javaparser.ast.expr.BooleanLiteralExpr -> "boolean"

        is com.github.javaparser.ast.expr.CharLiteralExpr -> "char"

        is com.github.javaparser.ast.expr.StringLiteralExpr -> "java.lang.String"

        is com.github.javaparser.ast.expr.DoubleLiteralExpr ->
            if (expression.value.lowercase().endsWith("f")) "float" else "double"

        else -> null
    }

    private fun parameterTypeName(parameter: Parameter, lambdaExpr: LambdaExpr): String {
        if (!parameter.type.isUnknownType) {
            return parameter.typeAsString
        }
        val resolved = runCatching { parameter.resolve().type }.getOrNull()
        if (resolved != null) {
            return describeType(normalizeType(resolved))
        }
        return "java.lang.Object"
    }

    private fun boxed(type: String): String = when (type) {
        "boolean" -> "java.lang.Boolean"
        "byte" -> "java.lang.Byte"
        "short" -> "java.lang.Short"
        "int" -> "java.lang.Integer"
        "long" -> "java.lang.Long"
        "float" -> "java.lang.Float"
        "double" -> "java.lang.Double"
        "char" -> "java.lang.Character"
        else -> type
    }

    private fun normalizeType(type: ResolvedType): ResolvedType = when {
        type.isConstraint -> normalizeType(type.asConstraintType().bound)
        type.isWildcard && type.asWildcard().isBounded -> normalizeType(type.asWildcard().getBoundedType())
        else -> type
    }

    private fun describeType(type: ResolvedType): String {
        val normalized = normalizeType(type)
        val described = normalized.describe()
        return when {
            described.startsWith("? super ") -> described.removePrefix("? super ").trim()
            described.startsWith("? extends ") -> described.removePrefix("? extends ").trim()
            else -> described
        }
    }

    private fun implementableTypeString(type: ResolvedType): String = when {
        type.isConstraint -> implementableTypeString(type.asConstraintType().bound)

        type.isWildcard -> if (type.asWildcard().isBounded) {
            implementableTypeString(type.asWildcard().getBoundedType())
        } else {
            "java.lang.Object"
        }

        type.isReferenceType -> {
            val reference = type.asReferenceType()
            if (reference.isRawType) {
                reference.qualifiedName
            } else {
                val values = reference.typeParametersValues()
                if (values.isEmpty()) {
                    reference.qualifiedName
                } else {
                    reference.qualifiedName + "<" +
                        values.joinToString(",") { implementableTypeString(it) } + ">"
                }
            }
        }

        else -> type.describe()
    }

    private fun collectTypeVariables(
        target: FunctionalTarget,
        captures: List<Capture>,
        captureOuter: Boolean,
        enclosingType: TypeDeclaration<*>,
        isStaticClass: Boolean
    ): List<TypeVariableInfo> {
        val resolvedVariables = LinkedHashMap<String, ResolvedTypeParameterDeclaration>()
        collectResolvedTypeVariables(target.resolvedInterfaceType, resolvedVariables)
        collectResolvedTypeVariables(target.resolvedReturnType, resolvedVariables)
        target.resolvedParameterTypes.forEach { collectResolvedTypeVariables(it, resolvedVariables) }
        target.resolvedExceptionTypes.forEach { collectResolvedTypeVariables(it, resolvedVariables) }
        captures.forEach { collectResolvedTypeVariables(it.resolvedType, resolvedVariables) }

        val accessibleTypeVariables = if (isStaticClass) emptySet() else accessibleTypeParameterNames(enclosingType)
        val result = LinkedHashMap<String, TypeVariableInfo>()
        for (variable in resolvedVariables.values) {
            if (!isStaticClass && variable.declaredOnType() && variable.name in accessibleTypeVariables) {
                continue
            }
            val bounds = variable.bounds
                .map { describeType(it.type) }
                .filter { it != "java.lang.Object" }
            result.putIfAbsent(variable.name, TypeVariableInfo(variable.name, bounds))
        }
        if (captureOuter) {
            for (parameter in typeParametersOf(enclosingType)) {
                val bounds = parameter.typeBound.map { it.asString() }
                result.putIfAbsent(parameter.nameAsString, TypeVariableInfo(parameter.nameAsString, bounds))
            }
        }
        // Fallback for AST-derived signatures that could not be resolved: detect references to
        // method/enclosing type parameters by name.
        val knownAst = knownAstTypeVariables(enclosingType, isStaticClass)
        val allTypes = buildList {
            add(target.returnType)
            addAll(target.parameterTypes)
            addAll(target.exceptionTypes)
            captures.forEach { add(it.type) }
        }
        for ((name, info) in knownAst) {
            if (result.containsKey(name)) continue
            val token = Regex("(?<![A-Za-z0-9_$])${Regex.escape(name)}(?![A-Za-z0-9_$])")
            if (allTypes.any { token.containsMatchIn(it) }) {
                result[name] = info
            }
        }
        return result.values.toList()
    }

    private fun collectResolvedTypeVariables(
        type: ResolvedType?,
        out: MutableMap<String, ResolvedTypeParameterDeclaration>
    ) {
        if (type == null) return
        when {
            type.isTypeVariable -> {
                val parameter = type.asTypeParameter()
                if (out.putIfAbsent(parameter.name, parameter) == null) {
                    parameter.bounds.forEach { collectResolvedTypeVariables(it.type, out) }
                }
            }

            type.isArray -> collectResolvedTypeVariables(type.asArrayType().componentType, out)

            type.isReferenceType -> type.asReferenceType().typeParametersValues()
                .forEach { collectResolvedTypeVariables(it, out) }

            type.isWildcard && type.asWildcard().isBounded ->
                collectResolvedTypeVariables(type.asWildcard().getBoundedType(), out)

            type.isConstraint -> collectResolvedTypeVariables(type.asConstraintType().bound, out)
        }
    }

    private fun accessibleTypeParameterNames(enclosingType: TypeDeclaration<*>): Set<String> {
        val names = LinkedHashSet<String>()
        var current: Node? = enclosingType
        while (current != null) {
            if (current is TypeDeclaration<*>) {
                typeParametersOf(current).forEach { names.add(it.nameAsString) }
            }
            current = current.parentNode.orElse(null)
        }
        return names
    }

    private fun knownAstTypeVariables(
        enclosingType: TypeDeclaration<*>,
        isStaticClass: Boolean
    ): Map<String, TypeVariableInfo> {
        val result = LinkedHashMap<String, TypeVariableInfo>()
        val accessible = if (isStaticClass) emptySet() else accessibleTypeParameterNames(enclosingType)
        var current: Node? = enclosingType
        while (current != null) {
            if (current is TypeDeclaration<*>) {
                typeParametersOf(current).forEach { parameter ->
                    if (isStaticClass || parameter.nameAsString !in accessible) {
                        result.putIfAbsent(
                            parameter.nameAsString,
                            TypeVariableInfo(parameter.nameAsString, parameter.typeBound.map { it.asString() })
                        )
                    }
                }
            }
            if (current is MethodDeclaration) {
                current.typeParameters.forEach { parameter ->
                    result.putIfAbsent(
                        parameter.nameAsString,
                        TypeVariableInfo(parameter.nameAsString, parameter.typeBound.map { it.asString() })
                    )
                }
            }
            current = current.parentNode.orElse(null)
        }
        return result
    }

    private fun typeWithTypeParameters(type: TypeDeclaration<*>): String {
        val parameters = typeParametersOf(type)
        if (parameters.isEmpty()) return type.nameAsString
        return type.nameAsString + "<" + parameters.joinToString(", ") { it.nameAsString } + ">"
    }

    private fun typeParametersOf(type: TypeDeclaration<*>): NodeList<TypeParameter> = when (type) {
        is ClassOrInterfaceDeclaration -> type.typeParameters
        is com.github.javaparser.ast.body.RecordDeclaration -> type.typeParameters
        else -> NodeList()
    }

    private fun isStaticContext(lambdaExpr: LambdaExpr): Boolean {
        var node: Node? = lambdaExpr.parentNode.orElse(null)
        while (node != null && node !is TypeDeclaration<*>) {
            when (node) {
                is MethodDeclaration -> if (node.isStatic) return true
                is ConstructorDeclaration -> return false
                is InitializerDeclaration -> if (node.isStatic) return true
                is FieldDeclaration -> if (node.isStatic) return true
            }
            node = node.parentNode.orElse(null)
        }
        return false
    }

    private fun usesEnclosingInstance(lambdaExpr: LambdaExpr, enclosingType: TypeDeclaration<*>): Boolean {
        val enclosingTypes = generateSequence(lambdaExpr.parentNode.orElse(null)) { it.parentNode.orElse(null) }
            .filterIsInstance<TypeDeclaration<*>>()
            .toList()
        if (enclosingTypes.isEmpty()) return false
        val paramNames = lambdaExpr.parameters.map { it.nameAsString }.toSet()
        val body = lambdaExpr.body
        if (body.findAll(ThisExpr::class.java).isNotEmpty() || body.findAll(SuperExpr::class.java).isNotEmpty()) {
            return true
        }
        for (nameExpr in body.findAll(NameExpr::class.java)) {
            val name = nameExpr.nameAsString
            if (name in paramNames) continue
            val resolved = runCatching { nameExpr.resolve() }.getOrNull()
            if (resolved != null) {
                if (resolved.isField && !resolved.asField().isStatic) {
                    return true
                }
                continue
            }
            if (enclosingTypes.any { type ->
                    type.fields.any { field ->
                        !field.isStatic && field.variables.any { it.nameAsString == name }
                    }
                }
            ) {
                return true
            }
        }
        for (call in body.findAll(MethodCallExpr::class.java)) {
            if (call.scope.isPresent) continue
            val resolved = runCatching { call.resolve() }.getOrNull()
            if (resolved != null) {
                if (!resolved.isStatic) return true
                continue
            }
            if (enclosingTypes.any { type ->
                    type.methods.any { method -> method.nameAsString == call.nameAsString && !method.isStatic }
                }
            ) {
                return true
            }
        }
        return false
    }

    private fun analyzeOuterReferences(lambdaExpr: LambdaExpr, enclosingType: TypeDeclaration<*>): OuterReferences {
        val paramNames = lambdaExpr.parameters.map { it.nameAsString }.toSet()
        val body = lambdaExpr.body
        val localNames = LinkedHashSet<String>(paramNames)
        body.findAll(VariableDeclarator::class.java).forEach { localNames.add(it.nameAsString) }
        val methodNames = LinkedHashSet<String>()
        for (call in body.findAll(MethodCallExpr::class.java)) {
            if (call.scope.isPresent) continue
            val resolved = runCatching { call.resolve() }.getOrNull()
            if (resolved != null) {
                if (!resolved.isStatic) methodNames.add(call.nameAsString)
            } else if (enclosingType is ClassOrInterfaceDeclaration &&
                enclosingType.methods.any { it.nameAsString == call.nameAsString && !it.isStatic }
            ) {
                methodNames.add(call.nameAsString)
            }
        }
        val fieldNames = LinkedHashSet<String>()
        for (nameExpr in body.findAll(NameExpr::class.java)) {
            val name = nameExpr.nameAsString
            if (name in paramNames) continue
            val resolved = runCatching { nameExpr.resolve() }.getOrNull()
            if (resolved != null) {
                if (resolved.isField && !resolved.asField().isStatic) fieldNames.add(name)
            } else if (name !in localNames && enclosingType is ClassOrInterfaceDeclaration &&
                enclosingType.fields.any { field ->
                    !field.isStatic && field.variables.any { it.nameAsString == name }
                }
            ) {
                fieldNames.add(name)
            }
        }
        return OuterReferences(methodNames, fieldNames)
    }

    private fun collectCaptures(lambdaExpr: LambdaExpr): List<Capture> {
        val paramNames = lambdaExpr.parameters.map { it.nameAsString }.toSet()
        val body = lambdaExpr.body
        val captures = LinkedHashMap<String, Capture>()
        for (nameExpr in body.findAll(NameExpr::class.java)) {
            val name = nameExpr.nameAsString
            if (name in paramNames || captures.containsKey(name)) continue
            val declaration = runCatching { nameExpr.resolve() }.getOrNull()
            if (declaration != null) {
                if (declaration.isField || declaration.isEnumConstant || declaration.isType || declaration.isArrayLength) {
                    continue
                }
                val ast = runCatching { declaration.toAst().orElse(null) }.getOrNull()
                if (ast != null && isInside(ast, body)) continue
                val type = captureType(declaration, ast, name)
                if (type != null) {
                    captures[name] = Capture(name, type, runCatching { declaration.type }.getOrNull())
                }
            } else {
                val lexicalType = findLexicalVariableType(lambdaExpr, name, body)
                if (lexicalType != null) {
                    captures[name] = Capture(name, lexicalType)
                }
            }
        }
        return captures.values.toList()
    }

    private fun captureType(declaration: ResolvedValueDeclaration, ast: Node?, name: String): String? {
        val resolved = runCatching { describeType(declaration.type) }.getOrNull()
        if (resolved != null && resolved.isNotBlank() && !resolved.startsWith("capture#")) {
            return resolved
        }
        return typeFromAst(ast, name)
    }

    private fun typeFromAst(ast: Node?, name: String): String? = when (ast) {
        is Parameter -> ast.type.takeIf { !it.isUnknownType }?.asString()

        is VariableDeclarator -> ast.type.takeIf { !it.isUnknownType }?.asString()

        is com.github.javaparser.ast.expr.VariableDeclarationExpr ->
            ast.variables.firstOrNull { it.nameAsString == name }?.type?.takeIf { !it.isUnknownType }?.asString()

        else -> null
    }

    private fun findLexicalVariableType(lambdaExpr: LambdaExpr, name: String, body: Node): String? {
        var ancestor: Node? = lambdaExpr.parentNode.orElse(null)
        while (ancestor != null && ancestor !is TypeDeclaration<*>) {
            when (ancestor) {
                is LambdaExpr -> {
                    val parameter = ancestor.parameters.firstOrNull { it.nameAsString == name }
                    if (parameter != null) {
                        return parameterTypeName(parameter, ancestor)
                    }
                }

                is MethodDeclaration -> {
                    val parameter = ancestor.parameters.firstOrNull { it.nameAsString == name }
                    if (parameter != null) {
                        return parameter.type.asString()
                    }
                    val local = ancestor.findAll(VariableDeclarator::class.java)
                        .firstOrNull { it.nameAsString == name && !isInside(it, body) }
                    if (local != null) {
                        return local.type.takeIf { !it.isUnknownType }?.asString()
                            ?: runCatching { describeType(local.resolve().type) }.getOrNull()
                    }
                }
            }
            ancestor = ancestor.parentNode.orElse(null)
        }
        return null
    }

    private fun isInside(node: Node, ancestor: Node): Boolean {
        var current: Node? = node
        while (current != null) {
            if (current === ancestor) return true
            current = current.parentNode.orElse(null)
        }
        return false
    }

    companion object {
        private const val OUTER_FIELD = "\$outer"
    }
}

/**
 * Generates names guaranteeing uniqueness for one instance of [NameGenerator].
 */
class NameGenerator {
    private val generatedNames: MutableSet<String> = HashSet()

    /**
     * Generates a unique name starting with [prefix], incorporating the line of [pos] when present.
     *
     * `generate("__GENERATED_", Position(7, 1))` returns `"__GENERATED_L7"` on the first call and
     * `"__GENERATED_L7_0"` on the next call at the same position.
     */
    fun generate(prefix: String, pos: Position?): String {
        val base = prefix + "L" + (pos?.line ?: 0)
        var candidate = base
        var counter = 0
        while (!generatedNames.add(candidate)) {
            candidate = base + "_" + counter
            counter++
        }
        return candidate
    }
}
