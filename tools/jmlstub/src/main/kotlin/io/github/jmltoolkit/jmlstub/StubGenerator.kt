/* This file is part of jmltoolkit project - https://github.com/jmltoolkit
 * jmltk is licensed under the Lesser GNU General Public License Version 2 and Apache License
 * SPDX-License-Identifier: LGPL-3.0-or-later Apache-2.0
 */
package io.github.jmltoolkit.jmlstub

import com.github.javaparser.JavaParser
import com.github.javaparser.ParseResult
import com.github.javaparser.ParserConfiguration
import com.github.javaparser.ast.CompilationUnit
import com.github.javaparser.ast.body.ConstructorDeclaration
import com.github.javaparser.ast.body.InitializerDeclaration
import com.github.javaparser.ast.body.MethodDeclaration
import com.github.javaparser.ast.body.TypeDeclaration
import com.github.javaparser.ast.jml.clauses.JmlContract
import com.github.javaparser.ast.stmt.BlockStmt
import com.github.javaparser.ast.visitor.ModifierVisitor
import com.github.javaparser.ast.visitor.Visitable
import java.nio.file.Files
import java.nio.file.LinkOption
import java.nio.file.Path
import java.util.IdentityHashMap
import java.util.concurrent.Callable
import java.util.concurrent.ConcurrentHashMap
import kotlin.io.path.Path

/**
 * Generator for creating Java stub files from existing Java source code.
 * The generator preserves JML specifications while stripping method, constructor and initializer
 * bodies to empty (or throwing) implementations.
 *
 * Example:
 * ```kotlin
 * val stubs = StubGenerator(StubConfig(files = listOf(Path("src")))).call()
 * ```
 *
 * @author Alexander Weigl
 * @version 1 (7/19/26)
 */
class StubGenerator(private val config: StubConfig) : Callable<Set<CompilationUnit>> {
    internal val parser: JavaParser by lazy {
        val parserConfig = ParserConfiguration()
        parserConfig.setProcessJml(true)
        parserConfig.jmlKeys.clear()
        parserConfig.jmlKeys.add(config.jmlKeys)
        JavaParser(parserConfig)
    }

    private val parsedJavaFiles = ConcurrentHashMap<Path, CompilationUnit>()

    /**
     * Parses one Java input with this generator's parser configuration and caches the
     * compilation unit for a later [call] on the same file, so validation and generation
     * share both the JML keys and the parse work.
     */
    fun parseJavaFile(file: Path): ParseResult<CompilationUnit> {
        val result = parser.parse(file)
        if (result.problems.isEmpty()) {
            val key = file.toAbsolutePath().normalize()
            result.result.orElse(null)?.let { parsedJavaFiles.putIfAbsent(key, it) }
        }
        return result
    }

    /**
     * Parses all configured `.java`/`.class` inputs and JRE classes, applies body stripping and
     * JML options, and returns one compilation unit per distinct surviving source unit (with
     * excluded/duplicate type declarations removed).
     *
     * @throws IllegalArgumentException if a configured JRE class cannot be loaded or no type
     *   survives generation (for example because all were excluded)
     */
    override fun call(): Set<CompilationUnit> {
        val compilationUnits = generate(config.files)
        val types = run(compilationUnits)
        return types.map { type ->
            type.findCompilationUnit().orElseThrow {
                IllegalStateException("Surviving stub type $type has no compilation unit")
            }
        }.toSet()
    }

    /**
     * Transforms the given compilation units and returns the surviving top-level types in
     * deterministic fully-qualified-name order. Types matching [StubConfig.excludeClasses] are
     * dropped; types matching [StubConfig.mergeClasses] are merged with [JmlStubCombiner].
     * Every surviving type's compilation unit is pruned to the surviving top-level types so
     * excluded or duplicate declarations are never emitted alongside a survivor.
     *
     * @throws IllegalArgumentException if no top-level type survives
     */
    fun run(compilationUnits: List<List<CompilationUnit>>): MutableCollection<TypeDeclaration<*>> {
        val types = compilationUnits.flatten()
            .map { transform(it) }
            .flatMap { it.types() }
        val byFqdn = types.groupBy { it.fullyQualifiedName.get() }

        val survived = mutableMapOf<String, TypeDeclaration<*>>()

        for ((fqdn, seq) in byFqdn) {
            val excluded = typeIn(fqdn, config.excludeClassesRegex)
            if (excluded) continue

            val merge = typeIn(fqdn, config.mergeClassesRegex)

            if (!merge) {
                survived[fqdn] = seq.first()
            } else {
                survived[fqdn] = JmlStubCombiner().combineTypes(seq).types.first()
            }
        }
        if (survived.isEmpty()) {
            throw IllegalArgumentException(
                "No stub types generated: all types were excluded or no top-level type declarations were found"
            )
        }
        pruneCompilationUnits(survived.values)
        return survived.values
    }

    private fun pruneCompilationUnits(survivors: Collection<TypeDeclaration<*>>) {
        val keptByUnit = IdentityHashMap<CompilationUnit, MutableList<TypeDeclaration<*>>>()
        for (type in survivors) {
            val unit = type.findCompilationUnit().orElseThrow {
                IllegalStateException("Surviving stub type $type has no compilation unit")
            }
            keptByUnit.getOrPut(unit) { ArrayList() }.add(type)
        }
        for ((unit, kept) in keptByUnit) {
            unit.types().removeIf { candidate -> kept.none { it === candidate } }
        }
    }

    /**
     * Convenience overload that stubs a single compilation unit and returns its first surviving
     * type.
     *
     * @throws IllegalArgumentException if no top-level type survives
     */
    fun run(cu: CompilationUnit) = run(listOf(listOf(cu))).firstOrNull()
        ?: throw IllegalArgumentException("No stub types generated from the compilation unit")

    private fun transform(cu: CompilationUnit): CompilationUnit {
        val result = cu.clone()
        StubBodyStripper(config.throwUnsupportedForStubs).visit(result, null)
        if (!config.preserveContracts) {
            result.findAll(JmlContract::class.java).forEach { it.remove() }
        }
        return result
    }

    private fun generate(files: List<Path>): List<List<CompilationUnit>> =
        listOf(config.jreClasses.map { loadJreClass(it) }.map { createStub(it) }) +
        files.map { rootPath ->
            collectInputFiles(rootPath).mapNotNull { path ->
                val name = path.fileName.toString()
                when {
                    name.endsWith(".class") -> createStub(path)
                    name.endsWith(".java") -> readJavaFile(path)
                    else -> null
                }
            }
        }

    /** Sorted, non-symlink-following collection of `.java`/`.class` input files. */
    private fun collectInputFiles(root: Path): List<Path> {
        if (!Files.isDirectory(root)) return listOf(root)
        return Files.walk(root).use { stream ->
            stream
                .filter { Files.isRegularFile(it, LinkOption.NOFOLLOW_LINKS) && !Files.isSymbolicLink(it) }
                .filter { path ->
                    val name = path.fileName.toString()
                    name.endsWith(".java") || name.endsWith(".class")
                }
                .sorted()
                .toList()
        }
    }

    private fun loadJreClass(name: String): Class<*> = try {
        Class.forName(name)
    } catch (e: ClassNotFoundException) {
        throw IllegalArgumentException("JRE class not found: $name", e)
    } catch (e: LinkageError) {
        throw IllegalArgumentException("JRE class could not be loaded: $name (${e.message})", e)
    }

    private fun createStub(it: Class<*>) = JREClassStubGenerator(it).generate()
    private fun readJavaFile(it: Path): CompilationUnit {
        val key = it.toAbsolutePath().normalize()
        val cached = parsedJavaFiles[key]
        if (cached != null) return cached
        val parsed = parser.parse(it).result.get()
        parsedJavaFiles.putIfAbsent(key, parsed)
        return parsed
    }
    private fun createStub(it: Path) = ClassStubGenerator(it).generate()

    /**
     * Combine multiple JML specifications into a single specification.
     */
    fun combineSpecifications(specs: List<String>): String = specs.filter { it.isNotBlank() }.joinToString("\n    ")
}

/**
 * Configuration options for JML stub generation.
 *
 * @property jmlKeys JML tag keys enabled when parsing JML (for example `key` or `esc`). The parser
 *   always clears JavaParser's default key pass and uses this list for its single JML pass.
 * @property excludeClasses Gradle-style fully qualified name patterns excluded from generation.
 * @property mergeClasses Gradle-style fully qualified name patterns whose duplicate declarations are
 *   merged with [JmlStubCombiner].
 * @property throwUnsupportedForStubs When true, cleared bodies throw `UnsupportedOperationException`
 *   instead of being empty blocks.
 * @property preserveContracts When true (the default), parsed JML contracts are retained on stubs;
 *   when false, all [JmlContract] nodes are removed.
 * @property outputDir Directory offered to callers (for example the CLI) for writing generated stubs.
 * @property files Source files or directories scanned for `.java` and `.class` inputs.
 * @property jreClasses Fully qualified JRE class names to stub via [JREClassStubGenerator].
 */
data class StubConfig(
    val jmlKeys: List<String> = emptyList(),
    val excludeClasses: List<String> = listOf(),
    val mergeClasses: List<String> = listOf(),
    val throwUnsupportedForStubs: Boolean = false,
    val preserveContracts: Boolean = true,
    val outputDir: Path = Path("out"),
    val files: List<Path> = listOf(),
    val jreClasses: List<String> = listOf(),
) {
    val excludeClassesRegex by lazy { excludeClasses.map { matchesPattern(it) } }
    val mergeClassesRegex by lazy { mergeClasses.map { matchesPattern(it) } }
}

private class StubBodyStripper(private val throwUnsupported: Boolean) : ModifierVisitor<Void>() {
    override fun visit(method: MethodDeclaration, arg: Void?): Visitable? {
        if (method.body.isPresent) {
            method.setBody(stubBody(throwUnsupported))
        }
        return super.visit(method, arg)
    }

    override fun visit(constructor: ConstructorDeclaration, arg: Void?): Visitable? {
        if (constructor.body.isPresent) {
            constructor.setBody(stubBody(throwUnsupported))
        }
        return super.visit(constructor, arg)
    }

    override fun visit(initializer: InitializerDeclaration, arg: Void?): Visitable? {
        initializer.setBody(stubBody(throwUnsupported))
        return super.visit(initializer, arg)
    }
}

/**
 * Matches a fully qualified name against a Gradle-style pattern.
 *
 * `*` matches characters within one package segment, `**` as a full segment matches zero or more
 * package segments, and all other characters (including backslashes and regex metacharacters) are
 * matched literally.
 *
 * Examples:
 * - `com.example.MyTest` matches `*.MyTest`
 * - `com.example.MyTest` matches `com.example.*`
 * - `com.example.MyTest` matches `com.**.MyTest` and `com.MyTest` also matches `com.**.MyTest`
 * - `com.example.MyTest` matches `**.MyTest`
 * - `MyTest` matches `**.MyTest` (zero segments)
 * - `com.example.MyTest` matches `com.**` (and `com` does too)
 * - `com.example.MyTest` matches `com.example.MyTest`
 */
internal fun matchesPattern(pattern: String): Regex {
    val segments = pattern.split('.')
    val regex = StringBuilder("^")
    var previousSegmentAppended = false
    var index = 0
    while (index < segments.size) {
        val segment = segments[index]
        if (segment == "**") {
            while (index < segments.size && segments[index] == "**") {
                index++
            }
            val hasNext = index < segments.size
            when {
                !previousSegmentAppended && !hasNext -> regex.append(".*")

                !previousSegmentAppended && hasNext -> {
                    regex.append("(?:[^.]+\\.)*")
                    appendPatternSegment(regex, segments[index])
                    previousSegmentAppended = true
                    index++
                }

                previousSegmentAppended && hasNext -> {
                    regex.append("(?:\\.[^.]+)*")
                    regex.append("\\.")
                    appendPatternSegment(regex, segments[index])
                    previousSegmentAppended = true
                    index++
                }

                else -> regex.append("(?:\\.[^.]+)*")
            }
            continue
        }
        if (previousSegmentAppended) {
            regex.append("\\.")
        }
        appendPatternSegment(regex, segment)
        previousSegmentAppended = true
        index++
    }
    regex.append("$")
    return regex.toString().toRegex()
}

private fun appendPatternSegment(builder: StringBuilder, segment: String) {
    for (character in segment) {
        if (character == '*') {
            builder.append("[^.]*")
        } else {
            builder.append(escapeRegexCharacter(character))
        }
    }
}

private fun escapeRegexCharacter(character: Char): String = when (character) {
    '.', '\\', '?', '+', '^', '$', '(', ')', '[', ']', '{', '}', '|' -> "\\$character"
    else -> character.toString()
}

/**
 * Checks if a fully qualified name matches any of the given patterns.
 * Patterns support Gradle-style wildcards:
 * - `*` matches any characters except the dot separator
 * - `**` matches zero or more package segments
 * - Exact match otherwise
 *
 * @param fqdn the fully qualified name to check (e.g., "com.example.MyClass")
 * @param patterns the list of patterns to match against
 * @return true if fqdn matches any pattern
 */
internal fun typeIn(fqdn: String, patterns: List<Regex>) = patterns.any { it.matches(fqdn) }
