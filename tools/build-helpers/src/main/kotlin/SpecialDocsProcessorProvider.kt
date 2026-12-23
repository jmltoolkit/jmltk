/* This file is part of jmltoolkit project - https://github.com/jmltoolkit
 * jmltk is licensed under the Lesser GNU General Public License Version 2 and Apache License
 * SPDX-License-Identifier: LGPL-3.0-or-later Apache-2.0
 */
package io.github.jmltoolkit.buildhelpers.kdoc

import com.google.devtools.ksp.getAllSuperTypes
import com.google.devtools.ksp.processing.*
import com.google.devtools.ksp.symbol.KSAnnotated
import com.google.devtools.ksp.symbol.KSClassDeclaration
import com.google.devtools.ksp.symbol.KSFile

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

class SpecialDocsProcessor(
    private val codeGenerator: CodeGenerator,
    private val logger: KSPLogger,
    private val targetInterface: String
) : SymbolProcessor {
    override fun process(resolver: Resolver): List<KSAnnotated> {
        resolver.getAllFiles().flatMap { file ->
            file.declarations
                .filterIsInstance<KSClassDeclaration>()
                .filter { implementsTarget(it) }
                .mapNotNull { classDecl ->
                    val fileName = classDecl.qualifiedName?.asString()
                    logger.info("Found documentation $fileName")
                    val str = classDecl.docString?.trim()
                    if (fileName == null || str == null) {
                        null
                    } else {
                        fileName to (str to classDecl.containingFile)
                    }
                }
        }.toMap()
            .forEach { n, (s, f) -> store(n, s, f) }

        return emptyList()
    }

    private fun store(fileName: String, str: String, f: KSFile?) {
        try {
            codeGenerator.createNewFile(
                dependencies = Dependencies(aggregating = true, f!!),
                packageName = "META-INF/docs/",
                fileName = fileName,
                extensionName = "md"
            ).writer().use {
                it.write(str)
            }
        }catch (e: FileAlreadyExistsException) {
        }
    }

    private fun implementsTarget(classDecl: KSClassDeclaration): Boolean = classDecl.getAllSuperTypes().any { superType ->
            superType.declaration.qualifiedName?.asString() == targetInterface
        }
}
