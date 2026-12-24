/* This file is part of jmltoolkit project - https://github.com/jmltoolkit
 * jmltk is licensed under the Lesser GNU General Public License Version 2 and Apache License
 * SPDX-License-Identifier: LGPL-3.0-or-later Apache-2.0
 */
package io.github.jmltoolkit.vcg

import com.github.javaparser.ast.expr.Expression
import com.github.javaparser.ast.expr.MethodCallExpr
import com.github.javaparser.ast.expr.NameExpr
import com.github.javaparser.ast.jml.body.JmlDatatypeConstructor
import com.github.javaparser.ast.jml.body.JmlDatatypeDeclaration
import com.github.javaparser.ast.jml.body.JmlDatatypeFunction
import com.github.javaparser.ast.jml.body.JmlDatatypeFunctionClause
import com.github.javaparser.ast.jml.expr.JmlConstructorPattern
import com.github.javaparser.ast.jml.expr.JmlMatchExpr
import com.github.javaparser.ast.jml.expr.JmlPattern
import com.github.javaparser.ast.jml.expr.JmlVariablePattern
import com.github.javaparser.ast.jml.expr.JmlWildcardPattern
import com.github.javaparser.ast.type.ArrayType
import com.github.javaparser.ast.type.ClassOrInterfaceType
import com.github.javaparser.ast.type.PrimitiveType
import com.github.javaparser.ast.type.Type
import com.github.javaparser.jml.datatype.JmlDatatypeIndex
import com.github.javaparser.resolution.types.ResolvedPrimitiveType
import io.github.jmltoolkit.smt.ArithmeticTranslator
import io.github.jmltoolkit.smt.SmtQuery
import io.github.jmltoolkit.smt.SmtTermFactory
import io.github.jmltoolkit.smt.model.SAtom
import io.github.jmltoolkit.smt.model.SExpr
import io.github.jmltoolkit.smt.model.SList
import io.github.jmltoolkit.smt.model.SmtType

/**
 * Encodes JML `\datatype` declarations and their terms into SMT-LIB.
 *
 * Names are mangled (`jml_dt_List`, `jml_dt_List_cons`, `jml_dt_List_cons_head`) so
 * datatype sorts never collide with the Java type sort constants (`sort_*`) used by
 * the rest of the VCG.
 */
class DatatypeEncoder(
    private val index: JmlDatatypeIndex,
    private val query: SmtQuery,
    private val translator: ArithmeticTranslator,
    private val bodyTranslator: (Expression, Map<String, SExpr>) -> SExpr,
) {
    private val term = SmtTermFactory

    fun sortName(datatype: JmlDatatypeDeclaration): String = "jml_dt_" + datatype.nameAsString

    fun constructorName(datatype: JmlDatatypeDeclaration, constructor: JmlDatatypeConstructor): String =
        sortName(datatype) + "_" + constructor.nameAsString

    fun selectorName(datatype: JmlDatatypeDeclaration, constructor: JmlDatatypeConstructor, field: String): String =
        constructorName(datatype, constructor) + "_" + field

    fun typeParameterSort(name: String): String = "jml_sort_" + name

    /** Emits all datatype sorts and the grouped `declare-datatypes` command. */
    fun declareAll() {
        if (index.all().isEmpty()) return
        val sorts = ArrayList<SExpr>()
        val definitions = ArrayList<SExpr>()
        val parameterNames = LinkedHashSet<String>()
        for (datatype in index.all()) {
            sorts.add(list(term.symbol(sortName(datatype)), term.intValue(datatype.typeParameters.size.toLong())))
            datatype.typeParameters.forEach { parameterNames.add(it.nameAsString) }
            definitions.add(definition(datatype))
        }
        for (name in parameterNames) {
            query.addCommand(
                term.command("declare-sort", term.symbol(typeParameterSort(name)), term.intValue(0L))
            )
        }
        query.addCommand(term.command("declare-datatypes", list(sorts), list(definitions)))
    }

    private fun definition(datatype: JmlDatatypeDeclaration): SExpr {
        val constructors = list(datatype.constructors.map { constructorDefinition(datatype, it) })
        if (datatype.typeParameters.isEmpty()) return constructors
        val parameters = list(datatype.typeParameters.map { term.symbol(typeParameterSort(it.nameAsString)) })
        return list(term.symbol("par"), parameters, constructors)
    }

    private fun constructorDefinition(
        datatype: JmlDatatypeDeclaration,
        constructor: JmlDatatypeConstructor,
    ): SExpr {
        val inScope = datatype.typeParameters.map { it.nameAsString }.toSet()
        val fields =
            constructor.parameters.map { parameter ->
                list(
                    term.symbol(selectorName(datatype, constructor, parameter.nameAsString)),
                    term.type(sortOf(parameter.type, inScope) ?: SmtType.INT),
                )
            }
        return list(listOf(term.symbol(constructorName(datatype, constructor))) + fields)
    }

    /** True when [type] names a declared datatype (outer name only). */
    fun isDatatypeType(type: Type): Boolean =
        type is ClassOrInterfaceType && index.datatype(type.nameAsString).isPresent

    /** Maps a JML field/parameter type to an SMT sort. */
    fun sortOf(type: Type, inScope: Set<String> = emptySet()): SmtType? =
        when (type) {
            is PrimitiveType ->
                when (type.type) {
                    PrimitiveType.Primitive.BOOLEAN -> SmtType.BOOL

                    // float/double (and every other primitive) follow the translator:
                    // IEEE-754 FP32/FP64 in both modes. Datatype terms are compared
                    // with SMT-LIB `=` (bitwise on FP), see tools/vcg/README.md.
                    else -> translator.getType(ResolvedPrimitiveType.byName(type.type.name))
                }

            is ArrayType ->
                SmtType.Array(SmtType.INT, sortOf(type.elementType, inScope) ?: SmtType.INT)

            is ClassOrInterfaceType -> {
                val name = type.nameAsString
                val datatype = index.datatype(name)
                if (datatype.isPresent) {
                    datatypeSort(datatype.get())
                } else if (name in inScope) {
                    SmtType.Datatype(typeParameterSort(name))
                } else {
                    SmtType.JAVA_OBJECT
                }
            }

            else -> null
        }

    fun functionName(datatype: JmlDatatypeDeclaration, function: JmlDatatypeFunction): String =
        sortName(datatype) + "_" + function.nameAsString

    /** `cons(1, nil())` -> `(jml_dt_List_cons 1 jml_dt_List_nil)`. */
    fun constructorTerm(call: MethodCallExpr, translate: (Expression) -> SExpr): SExpr? {
        if (call.scope.isPresent) return null
        val constructor = index.constructor(call.nameAsString).orElse(null) ?: return null
        val datatype = index.datatypeOfConstructor(call.nameAsString).orElse(null) ?: return null
        if (call.arguments.size != constructor.parameters.size) {
            throw UnsupportedFeatureException(
                "unsupported: datatype constructor `${call.nameAsString}` expects " +
                    "${constructor.parameters.size} argument(s), got ${call.arguments.size}",
                call.range.orElse(null)
            )
        }
        val arguments = call.arguments.map(translate)
        return constructorApplication(datatype, constructor, arguments)
    }

    /** `cons.head(x)` -> `(jml_dt_List_cons_head x)`. */
    fun selectorTerm(call: MethodCallExpr, translate: (Expression) -> SExpr): SExpr? {
        val scope = call.scope.orElse(null) as? NameExpr ?: return null
        val constructor = index.constructor(scope.nameAsString).orElse(null) ?: return null
        val datatype = index.datatypeOfConstructor(scope.nameAsString).orElse(null) ?: return null
        val parameter =
            constructor.parameters.firstOrNull { it.nameAsString == call.nameAsString } ?: return null
        if (call.arguments.size != 1) {
            throw UnsupportedFeatureException(
                "unsupported: datatype selector `${scope.nameAsString}.${call.nameAsString}` expects " +
                    "1 argument, got ${call.arguments.size}",
                call.range.orElse(null)
            )
        }
        val argument = translate(call.arguments[0])
        val scopeNames = datatype.typeParameters.map { it.nameAsString }.toSet()
        val sort = sortOf(parameter.type, scopeNames) ?: SmtType.INT
        val name = selectorName(datatype, constructor, parameter.nameAsString)
        return SList(sort, null, listOf(term.symbol(name), argument))
    }

    /** `length(xs)` -> `(jml_dt_List_length xs)`. */
    fun functionTerm(call: MethodCallExpr, translate: (Expression) -> SExpr): SExpr? {
        if (call.scope.isPresent) return null
        val function = index.function(call.nameAsString).orElse(null) ?: return null
        val datatype = index.datatypeOfFunction(call.nameAsString).orElse(null) ?: return null
        if (call.arguments.size != function.parameters.size) {
            throw UnsupportedFeatureException(
                "unsupported: datatype function `${call.nameAsString}` expects " +
                    "${function.parameters.size} argument(s), got ${call.arguments.size}",
                call.range.orElse(null)
            )
        }
        val sort =
            sortOf(function.type, datatype.typeParameters.map { it.nameAsString }.toSet())
                ?: SmtType.INT
        val name = functionName(datatype, function)
        val arguments = call.arguments.map(translate)
        if (arguments.isEmpty()) return SAtom(sort, null, name)
        return SList(sort, null, listOf(term.symbol(name)) + arguments)
    }

    private fun datatypeSort(datatype: JmlDatatypeDeclaration): SmtType {
        val parameters = datatype.typeParameters.map { SmtType.Datatype(typeParameterSort(it.nameAsString)) }
        return SmtType.Datatype(sortName(datatype), parameters)
    }

    /** Declares every function first, then emits its axioms. */
    fun declareFunctions() {
        val functions = index.all().flatMap { datatype -> datatype.functions.map { datatype to it } }
        for ((datatype, function) in functions) validateClauses(datatype, function)
        for ((datatype, function) in functions) {
            val inScope = datatype.typeParameters.map { it.nameAsString }.toSet()
            val parameterSorts = function.parameters.map { sortOf(it.type, inScope) ?: SmtType.INT }
            val returnSort = sortOf(function.type, inScope) ?: SmtType.INT
            query.addCommand(declareFun(functionName(datatype, function), parameterSorts, returnSort))
        }
        for ((datatype, function) in functions) {
            val inScope = datatype.typeParameters.map { it.nameAsString }.toSet()
            val parameterSorts = function.parameters.map { sortOf(it.type, inScope) ?: SmtType.INT }
            val returnSort = sortOf(function.type, inScope) ?: SmtType.INT
            val name = functionName(datatype, function)
            val body = function.getBody().orElse(null)
            if (body != null) {
                val variables =
                    function.parameters.mapIndexed { i, parameter ->
                        SAtom(parameterSorts[i], null, parameter.nameAsString)
                    }
                val bindings =
                    function.parameters
                        .mapIndexed { i, parameter -> parameter.nameAsString to variables[i] }
                        .toMap()
                val bodyTerm = bodyTranslator(body, bindings)
                val binders =
                    function.parameters.mapIndexed { i, parameter ->
                        term.binder(parameterSorts[i], parameter.nameAsString)
                    }
                query.addAssert(
                    forallOrEquality(
                        binders,
                        term.equality(application(name, returnSort, variables), bodyTerm),
                    )
                )
            }
            for (clause in function.clauses) {
                clauseAxiom(datatype, function, clause, name, parameterSorts, returnSort)?.let {
                    query.addAssert(it)
                }
            }
            if (body != null && function.clauses.isNotEmpty()) {
                residualAxioms(
                    datatype,
                    function,
                    function.clauses,
                    body,
                    name,
                    parameterSorts,
                    returnSort,
                )
            }
        }
    }

    private fun validateClauses(datatype: JmlDatatypeDeclaration, function: JmlDatatypeFunction) {
        for (i in function.clauses.indices) {
            val a = function.clauses[i]
            if (a.patterns.size != function.parameters.size) {
                throw UnsupportedFeatureException(
                    "unsupported: datatype function `${function.nameAsString}` clause has " +
                        "${a.patterns.size} pattern(s), expected ${function.parameters.size}",
                    a.range.orElse(a.body.range.orElse(null))
                )
            }
            validatePatternArities(a.patterns)
            for (j in i + 1 until function.clauses.size) {
                val b = function.clauses[j]
                if (patternsOverlap(a.patterns, b.patterns)) {
                    throw UnsupportedFeatureException(
                        "unsupported: contradictory/overlapping datatype clauses for " +
                            "`${function.nameAsString}`",
                        b.range.orElse(b.body.range.orElse(null))
                    )
                }
            }
        }
    }

    private fun validatePatternArities(patterns: List<JmlPattern>) {
        for (pattern in patterns) {
            if (pattern is JmlConstructorPattern) {
                val constructor = index.constructor(pattern.nameAsString).orElse(null) ?: continue
                if (constructor.parameters.size != pattern.arguments.size) {
                    throw UnsupportedFeatureException(
                        "unsupported: constructor pattern `${pattern.nameAsString}` expects " +
                            "${constructor.parameters.size} argument(s), got ${pattern.arguments.size}",
                        pattern.range.orElse(null)
                    )
                }
                validatePatternArities(pattern.arguments)
            }
        }
    }

    private fun patternsOverlap(a: List<JmlPattern>, b: List<JmlPattern>): Boolean {
        if (a.size != b.size) return false
        return a.indices.all { i -> patternOverlaps(a[i], b[i]) }
    }

    private fun patternOverlaps(a: JmlPattern, b: JmlPattern): Boolean {
        if (a is JmlVariablePattern || a is JmlWildcardPattern ||
            b is JmlVariablePattern || b is JmlWildcardPattern
        ) {
            return true
        }
        if (a is JmlConstructorPattern && b is JmlConstructorPattern) {
            return a.nameAsString == b.nameAsString && patternsOverlap(a.arguments, b.arguments)
        }
        return false
    }

    private fun forallOrEquality(binders: List<SExpr>, equality: SExpr): SExpr =
        if (binders.isEmpty()) equality else term.forall(binders, equality)

    private fun clauseAxiom(
        datatype: JmlDatatypeDeclaration,
        function: JmlDatatypeFunction,
        clause: JmlDatatypeFunctionClause,
        name: String,
        parameterSorts: List<SmtType>,
        returnSort: SmtType,
    ): SExpr? {
        if (clause.patterns.size != function.parameters.size) return null
        val binders = ArrayList<SExpr>()
        val bindings = LinkedHashMap<String, SExpr>()
        val arguments = ArrayList<SExpr>()
        for ((i, pattern) in clause.patterns.withIndex()) {
            val sort = parameterSorts[i]
            when (pattern) {
                is JmlVariablePattern -> {
                    val variable = SAtom(sort, null, pattern.nameAsString)
                    binders.add(term.binder(sort, pattern.nameAsString))
                    bindings[pattern.nameAsString] = variable
                    arguments.add(variable)
                }

                is JmlWildcardPattern -> {
                    val variableName = "__w${i}_${binders.size}"
                    val variable = SAtom(sort, null, variableName)
                    binders.add(term.binder(sort, variableName))
                    arguments.add(variable)
                }

                is JmlConstructorPattern -> {
                    val constructor = index.constructor(pattern.nameAsString).orElse(null)
                        ?: return null
                    val owner = index.datatypeOfConstructor(pattern.nameAsString).orElse(null)
                        ?: return null
                    if (constructor.parameters.size != pattern.arguments.size) {
                        throw UnsupportedFeatureException(
                            "unsupported: constructor pattern `${pattern.nameAsString}` expects " +
                                "${constructor.parameters.size} argument(s), got ${pattern.arguments.size}",
                            pattern.range.orElse(null)
                        )
                    }
                    val ownerScope = owner.typeParameters.map { it.nameAsString }.toSet()
                    val fieldVariables =
                        constructor.parameters.mapIndexed { j, parameter ->
                            val fieldSort = sortOf(parameter.type, ownerScope) ?: SmtType.INT
                            val fieldName = "${pattern.nameAsString}_${parameter.nameAsString}_${binders.size}_$j"
                            val variable = SAtom(fieldSort, null, fieldName)
                            binders.add(term.binder(fieldSort, fieldName))
                            variable
                        }
                    pattern.arguments.forEachIndexed { j, subpattern ->
                        when (subpattern) {
                            is JmlVariablePattern -> bindings[subpattern.nameAsString] = fieldVariables[j]
                            is JmlWildcardPattern -> Unit
                            else -> return null
                        }
                    }
                    arguments.add(constructorApplication(owner, constructor, fieldVariables))
                }

                else -> return null
            }
        }
        val body = bodyTranslator(clause.body, bindings)
        return forallOrEquality(
            binders,
            term.equality(application(name, returnSort, arguments), body),
        )
    }

    private fun residualAxioms(
        datatype: JmlDatatypeDeclaration,
        function: JmlDatatypeFunction,
        clauses: List<JmlDatatypeFunctionClause>,
        defaultBody: Expression,
        name: String,
        parameterSorts: List<SmtType>,
        returnSort: SmtType,
    ) {
        val firstParameter = function.parameters.firstOrNull() ?: return
        val firstDatatype = index.datatypeOf(firstParameter.type).orElse(null) ?: return
        val covered =
            clauses
                .mapNotNull { (it.patterns.firstOrNull() as? JmlConstructorPattern)?.nameAsString }
                .toSet()
        val firstScope = firstDatatype.typeParameters.map { it.nameAsString }.toSet()
        for (constructor in firstDatatype.constructors) {
            if (constructor.nameAsString in covered) continue
            val binders = ArrayList<SExpr>()
            val bindings = LinkedHashMap<String, SExpr>()
            val arguments = ArrayList<SExpr>()
            val fieldVariables =
                constructor.parameters.mapIndexed { j, parameter ->
                    val fieldSort = sortOf(parameter.type, firstScope) ?: SmtType.INT
                    val fieldName = "__d${constructor.nameAsString}_${parameter.nameAsString}_$j"
                    val variable = SAtom(fieldSort, null, fieldName)
                    binders.add(term.binder(fieldSort, fieldName))
                    variable
                }
            arguments.add(constructorApplication(firstDatatype, constructor, fieldVariables))
            bindings[firstParameter.nameAsString] = arguments.first()
            for (i in 1 until function.parameters.size) {
                val parameter = function.parameters[i]
                val variableName = "__d${parameter.nameAsString}_$i"
                val variable = SAtom(parameterSorts[i], null, variableName)
                binders.add(term.binder(parameterSorts[i], variableName))
                bindings[parameter.nameAsString] = variable
                arguments.add(variable)
            }
            val body = bodyTranslator(defaultBody, bindings)
            query.addAssert(
                forallOrEquality(
                    binders,
                    term.equality(application(name, returnSort, arguments), body),
                )
            )
        }
    }

    private fun constructorApplication(
        owner: JmlDatatypeDeclaration,
        constructor: JmlDatatypeConstructor,
        arguments: List<SExpr>,
    ): SExpr {
        val sort = datatypeSort(owner)
        if (arguments.isEmpty()) {
            return if (owner.typeParameters.isEmpty()) {
                SAtom(sort, null, constructorName(owner, constructor))
            } else {
                SList(
                    sort,
                    null,
                    listOf(term.symbol("as"), term.symbol(constructorName(owner, constructor)), term.type(sort)),
                )
            }
        }
        return SList(sort, null, listOf(term.symbol(constructorName(owner, constructor))) + arguments)
    }

    private fun declareFun(name: String, parameterSorts: List<SmtType>, returnSort: SmtType): SExpr =
        term.command(
            "declare-fun",
            term.symbol(name),
            list(parameterSorts.map { term.type(it) }),
            term.type(returnSort),
        )

    private fun application(name: String, returnSort: SmtType, arguments: List<SExpr>): SExpr =
        SList(returnSort, null, listOf(term.symbol(name)) + arguments)

    /** Lowers `\match` to nested `ite` over datatype testers and selectors. */
    fun matchTerm(
        expr: JmlMatchExpr,
        translate: (Expression, Map<String, SExpr>) -> SExpr,
    ): SExpr? {
        val patterns = expr.arms.map { it.pattern }
        val covered =
            patterns.filterIsInstance<JmlConstructorPattern>().map { it.nameAsString }.toSet()
        val catchAll = patterns.any { it is JmlWildcardPattern || it is JmlVariablePattern }
        if (!catchAll && covered.isNotEmpty()) {
            val datatype = index.datatypeOfConstructor(covered.first()).orElse(null)
            if (datatype != null) {
                val missing =
                    datatype.constructors.map { it.nameAsString }.filter { it !in covered }
                if (missing.isNotEmpty()) {
                    throw UnsupportedFeatureException(
                        "\\match is not exhaustive: missing constructor(s) " +
                            missing.joinToString(", "),
                        expr.range.orElse(null),
                    )
                }
            }
        }
        val scrutinee = translate(expr.selector, emptyMap())
        var result: SExpr? = null
        var resultSort: SmtType? = null
        for (arm in expr.arms.reversed()) {
            val bodyBindings = LinkedHashMap<String, SExpr>()
            val test: SExpr? =
                when (val pattern = arm.pattern) {
                    is JmlWildcardPattern -> null

                    is JmlVariablePattern -> {
                        bodyBindings[pattern.nameAsString] = scrutinee
                        null
                    }

                    is JmlConstructorPattern -> {
                        val constructor = index.constructor(pattern.nameAsString).orElse(null)
                            ?: return null
                        val owner = index.datatypeOfConstructor(pattern.nameAsString).orElse(null)
                            ?: return null
                        if (constructor.parameters.size != pattern.arguments.size) {
                            throw UnsupportedFeatureException(
                                "unsupported: constructor pattern `${pattern.nameAsString}` expects " +
                                    "${constructor.parameters.size} argument(s), got ${pattern.arguments.size}",
                                pattern.range.orElse(null)
                            )
                        }
                        val ownerScope = owner.typeParameters.map { it.nameAsString }.toSet()
                        pattern.arguments.forEachIndexed { i, subpattern ->
                            val parameter = constructor.parameters[i]
                            val selectorSort =
                                sortOf(parameter.type, ownerScope) ?: SmtType.INT
                            val selector =
                                SList(
                                    selectorSort,
                                    null,
                                    listOf(
                                        term.symbol(
                                            selectorName(owner, constructor, parameter.nameAsString)
                                        ),
                                        scrutinee,
                                    ),
                                )
                            when (subpattern) {
                                is JmlVariablePattern ->
                                    bodyBindings[subpattern.nameAsString] = selector

                                is JmlWildcardPattern -> Unit

                                else -> return null
                            }
                        }
                        SList(
                            SmtType.BOOL,
                            null,
                            listOf(
                                SList(
                                    null,
                                    null,
                                    listOf(
                                        term.symbol("_"),
                                        term.symbol("is"),
                                        term.symbol(constructorName(owner, constructor)),
                                    ),
                                ),
                                scrutinee,
                            ),
                        )
                    }

                    else -> return null
                }
            val body = translate(arm.body, bodyBindings)
            resultSort = resultSort ?: body.smtType ?: SmtType.INT
            result =
                if (test == null) {
                    body
                } else {
                    SList(
                        resultSort,
                        null,
                        listOf(term.symbol("ite"), test, body, result ?: body),
                    )
                }
        }
        return result
    }

    private fun list(elements: List<SExpr>): SExpr = SList(null, null, elements)

    private fun list(vararg elements: SExpr): SExpr = SList(null, null, elements.toList())
}
