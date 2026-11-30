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
import com.github.javaparser.ast.jml.expr.JmlMatchExpr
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

    /** Maps a JML field/parameter type to an SMT sort. */
    fun sortOf(type: Type, inScope: Set<String> = emptySet()): SmtType? =
        when (type) {
            is PrimitiveType ->
                when (type.type) {
                    PrimitiveType.Primitive.BOOLEAN -> SmtType.BOOL

                    PrimitiveType.Primitive.FLOAT,
                    PrimitiveType.Primitive.DOUBLE -> SmtType.REAL

                    else -> translator.getType(ResolvedPrimitiveType.byName(type.type.name))
                }

            is ArrayType ->
                SmtType.Array(SmtType.INT, sortOf(type.elementType, inScope) ?: SmtType.INT)

            is ClassOrInterfaceType -> {
                val name = type.nameAsString
                val datatype = index.datatype(name)
                if (datatype.isPresent) {
                    val arguments =
                        type.typeArguments.orElse(null)?.map { sortOf(it, inScope) ?: SmtType.INT }
                            ?: emptyList()
                    SmtType.Datatype(sortName(datatype.get()), arguments)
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
        val sort = datatypeSort(datatype)
        val arguments = call.arguments.map(translate)
        if (arguments.isEmpty()) {
            return SAtom(sort, null, constructorName(datatype, constructor))
        }
        return SList(sort, null, listOf(term.symbol(constructorName(datatype, constructor))) + arguments)
    }

    /** `cons.head(x)` -> `(jml_dt_List_cons_head x)`. */
    fun selectorTerm(call: MethodCallExpr, translate: (Expression) -> SExpr): SExpr? {
        val scope = call.scope.orElse(null) as? NameExpr ?: return null
        val constructor = index.constructor(scope.nameAsString).orElse(null) ?: return null
        val datatype = index.datatypeOfConstructor(scope.nameAsString).orElse(null) ?: return null
        val parameter =
            constructor.parameters.firstOrNull { it.nameAsString == call.nameAsString } ?: return null
        if (call.arguments.size != 1) return null
        val argument = translate(call.arguments[0])
        val sort =
            sortOf(parameter.type, datatype.typeParameters.map { it.nameAsString }.toSet())
                ?: SmtType.INT
        val name = selectorName(datatype, constructor, parameter.nameAsString)
        return SList(sort, null, listOf(term.symbol(name), argument))
    }

    /** `length(xs)` -> `(jml_dt_List_length xs)`. */
    fun functionTerm(call: MethodCallExpr, translate: (Expression) -> SExpr): SExpr? {
        if (call.scope.isPresent) return null
        val function = index.function(call.nameAsString).orElse(null) ?: return null
        val datatype = index.datatypeOfFunction(call.nameAsString).orElse(null) ?: return null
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

    @Suppress("UNUSED_PARAMETER")
    fun matchTerm(expr: JmlMatchExpr, translate: (SExpr) -> SExpr): SExpr? = null

    private fun list(elements: List<SExpr>): SExpr = SList(null, null, elements)

    private fun list(vararg elements: SExpr): SExpr = SList(null, null, elements.toList())
}
