/* This file is part of jmltoolkit project - https://github.com/jmltoolkit
 * jmltk is licensed under the Lesser GNU General Public License Version 2 and Apache License
 * SPDX-License-Identifier: LGPL-3.0-or-later Apache-2.0
 */
package io.github.jmltoolkit.jmlstub

import com.github.javaparser.ast.CompilationUnit
import com.github.javaparser.ast.body.AnnotationMemberDeclaration
import com.github.javaparser.ast.body.BodyDeclaration
import com.github.javaparser.ast.body.ConstructorDeclaration
import com.github.javaparser.ast.body.EnumConstantDeclaration
import com.github.javaparser.ast.body.FieldDeclaration
import com.github.javaparser.ast.body.MethodDeclaration
import com.github.javaparser.ast.body.TypeDeclaration
import com.github.javaparser.ast.jml.NodeWithContracts
import com.github.javaparser.ast.jml.body.JmlClassLevelDeclaration

/**
 * Combiner for merging multiple JML specifications and stub compilation units.
 *
 * Merge policy:
 * - Compilation units are merged into a clone of the first unit; input nodes are never mutated or
 *   reused, so the result has independent parent links.
 * - Types with the same qualified name are merged into the first type with that name. Types that
 *   occur in only one unit are appended in input order.
 * - Members are additive and keep first-seen order. Duplicate signatures (fields by name, methods
 *   and constructors by parameter types, nested types by name) keep the first declaration; any JML
 *   contracts from later declarations are appended to the retained member without exact duplicates.
 * - Imports are unioned across all units.
 *
 * Example:
 * ```kotlin
 * val merged = JmlStubCombiner().combine(listOf(firstUnit, secondUnit))
 * ```
 *
 * @author Alexander Weigl
 * @version 1 (7/19/26)
 */
class JmlStubCombiner {
    /**
     * Merges the given compilation units according to the class documentation.
     *
     * @throws IllegalArgumentException if [units] is empty
     */
    fun combine(units: List<CompilationUnit>): CompilationUnit {
        require(units.isNotEmpty()) { "At least one compilation unit is required" }
        val result = units.first().clone()
        for (unit in units.drop(1)) {
            if (!result.packageDeclaration.isPresent && unit.packageDeclaration.isPresent) {
                result.setPackageDeclaration(unit.packageDeclaration.get().clone())
            }
            unit.imports.forEach { result.addImport(it.clone()) }
            for (sourceType in unit.types()) {
                val fqdn = qualifiedName(sourceType)
                val target = result.types().find { type -> qualifiedName(type) == fqdn }
                if (target == null) {
                    result.addType(sourceType.clone())
                } else {
                    mergeMembers(target, sourceType)
                }
            }
        }
        return result
    }

    /**
     * Merges a list of type declarations that represent the same qualified type into a single
     * compilation unit containing only that merged type. Used by [StubGenerator] when
     * [StubConfig.mergeClasses] matches a type.
     *
     * @throws IllegalArgumentException if [types] is empty
     */
    internal fun combineTypes(types: List<TypeDeclaration<*>>): CompilationUnit {
        require(types.isNotEmpty()) { "At least one type declaration is required" }
        val first = types.first()
        val fqdn = qualifiedName(first)
        val result = first.findCompilationUnit().orElseGet { CompilationUnit() }.clone()
        result.types().removeIf { qualifiedName(it) != fqdn }
        val target = result.types().first { qualifiedName(it) == fqdn }
        for (type in types.drop(1)) {
            type.findCompilationUnit().ifPresent { unit ->
                unit.imports.forEach { result.addImport(it.clone()) }
            }
            mergeMembers(target, type)
        }
        return result
    }

    private fun mergeMembers(target: TypeDeclaration<*>, source: TypeDeclaration<*>) {
        val existing = target.members.associateByTo(mutableMapOf()) { memberKey(it) }
        for (sourceMember in source.members) {
            val key = memberKey(sourceMember)
            val existingMember = existing[key]
            if (existingMember == null) {
                val clone = sourceMember.clone()
                target.members.add(clone)
                existing[key] = clone
            } else {
                mergeContracts(existingMember, sourceMember)
            }
        }
    }

    private fun mergeContracts(target: BodyDeclaration<*>, source: BodyDeclaration<*>) {
        if (target !is NodeWithContracts<*> || source !is NodeWithContracts<*>) return
        val existing = target.contracts.map { it.toString() }.toMutableSet()
        for (contract in source.contracts) {
            if (existing.add(contract.toString())) {
                target.contracts.add(contract.clone())
            }
        }
    }

    private fun memberKey(member: BodyDeclaration<*>): String = when (member) {
        is MethodDeclaration ->
            "method:${member.nameAsString}${parameterSignature(member.parameters)}"

        is ConstructorDeclaration ->
            "constructor${parameterSignature(member.parameters)}"

        is FieldDeclaration ->
            "field:${member.variables.joinToString(",") { it.nameAsString }}"

        is TypeDeclaration<*> -> "type:${member.nameAsString}"

        is EnumConstantDeclaration -> "enum:${member.nameAsString}"

        is AnnotationMemberDeclaration -> "annotation:${member.nameAsString}"

        is JmlClassLevelDeclaration<*> -> "jml:${member.javaClass.simpleName}:$member"

        else -> "member:${member.javaClass.simpleName}:$member"
    }

    private fun parameterSignature(parameters: Collection<com.github.javaparser.ast.body.Parameter>): String =
        parameters.joinToString(prefix = "(", postfix = ")") { parameter ->
            val varArgs = if (parameter.isVarArgs) "..." else ""
            parameter.type.asString() + varArgs
        }

    private fun qualifiedName(type: TypeDeclaration<*>): String =
        type.fullyQualifiedName.orElse(type.nameAsString)
}
