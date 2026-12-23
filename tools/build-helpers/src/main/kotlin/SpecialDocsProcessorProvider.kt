/* This file is part of jmltoolkit project - https://github.com/jmltoolkit
 * jmltk is licensed under the Lesser GNU General Public License Version 2 and Apache License
 * SPDX-License-Identifier: LGPL-3.0-or-later Apache-2.0
 */
package io.github.jmltoolkit.buildhelpers.kdoc

import com.google.devtools.ksp.getAllSuperTypes
import com.google.devtools.ksp.processing.*
import com.google.devtools.ksp.symbol.ClassKind
import com.google.devtools.ksp.symbol.KSAnnotated
import com.google.devtools.ksp.symbol.KSClassDeclaration
import com.google.devtools.ksp.symbol.KSDeclaration
import com.google.devtools.ksp.symbol.KSDeclarationContainer
import com.google.devtools.ksp.symbol.KSFile
import com.google.devtools.ksp.symbol.Modifier

/**
 * KSP processor provider that exports Markdown rule documentation for declarations implementing
 * the interface named by the `specialInterface` KSP option.
 *
 * Configure the target interface in the consuming build script:
 * ```kotlin
 * ksp {
 *     arg("specialInterface", "io.github.jmltoolkit.lint.LintRule")
 * }
 * ```
 */
class SpecialDocsProcessorProvider : SymbolProcessorProvider {
    override fun create(environment: SymbolProcessorEnvironment): SymbolProcessor {
        val target = environment.options["specialInterface"]
            ?: error("KSP option 'specialInterface' is required")
        return SpecialDocsProcessor(environment.codeGenerator, environment.logger, target)
    }
}

/**
 * Exports the KDoc of every concrete class implementing [targetInterface] as a Markdown resource
 * under `META-INF/docs/<qualifiedName>.md`.
 *
 * For example, a rule class `com.example.MyRule` with KDoc `Checks my rule.` produces
 * `META-INF/docs/com.example.MyRule.md`.
 */
class SpecialDocsProcessor(
    private val codeGenerator: CodeGenerator,
    private val logger: KSPLogger,
    private val targetInterface: String,
) : SymbolProcessor {
    private data class RuleDoc(
        val fileName: String,
        val content: String,
        val sourceFile: KSFile,
        val declaration: KSClassDeclaration,
    )

    private val processed = mutableSetOf<String>()

    override fun process(resolver: Resolver): List<KSAnnotated> {
        val declarations = mutableListOf<KSClassDeclaration>()
        resolver.getAllFiles().forEach { file ->
            file.declarations.forEach { collectRules(it, declarations) }
        }
        val candidates = declarations.mapNotNull { classDecl ->
            val fileName = classDecl.qualifiedName?.asString() ?: return@mapNotNull null
            val file = classDecl.containingFile ?: return@mapNotNull null
            val str = classDecl.docString?.trim() ?: return@mapNotNull null
            RuleDoc(fileName, str, file, classDecl)
        }

        val newCandidates = mutableListOf<RuleDoc>()
        val seen = mutableSetOf<String>()
        candidates.forEach { candidate ->
            if (candidate.fileName in processed) {
                return@forEach
            }
            if (!seen.add(candidate.fileName)) {
                logger.warn(
                    "Duplicate documentation path 'META-INF/docs/${candidate.fileName}.md' for " +
                        "'${candidate.fileName}'; keeping the first declaration",
                    candidate.declaration,
                )
                return@forEach
            }
            newCandidates += candidate
        }
        newCandidates.forEach { candidate ->
            logger.info("Found documentation ${candidate.fileName}")
            store(candidate.fileName, candidate.content, candidate.sourceFile)
            processed += candidate.fileName
        }

        return emptyList()
    }

    private fun collectRules(declaration: KSDeclaration, result: MutableList<KSClassDeclaration>) {
        if (declaration is KSClassDeclaration) {
            if (declaration.qualifiedName?.asString() == targetInterface) {
                return
            }
            if (isConcreteRule(declaration)) {
                result += declaration
            }
        }
        if (declaration is KSDeclarationContainer) {
            declaration.declarations.forEach { collectRules(it, result) }
        }
    }

    private fun isConcreteRule(classDecl: KSClassDeclaration): Boolean =
        classDecl.classKind == ClassKind.CLASS &&
            Modifier.ABSTRACT !in classDecl.modifiers &&
            implementsTarget(classDecl)

    private fun store(fileName: String, str: String, f: KSFile) {
        try {
            codeGenerator.createNewFileByPath(
                dependencies = Dependencies(aggregating = false, f),
                path = "META-INF/docs/$fileName",
                extensionName = "md",
            ).writer().use {
                it.write(str)
            }
        } catch (e: FileAlreadyExistsException) {
            if (fileName !in processed) {
                throw e
            }
        }
    }

    private fun implementsTarget(classDecl: KSClassDeclaration): Boolean = classDecl.getAllSuperTypes().any { superType ->
        superType.declaration.qualifiedName?.asString() == targetInterface
    }
}
