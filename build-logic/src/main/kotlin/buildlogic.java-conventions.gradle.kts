@file:Suppress("UnstableApiUsage")

import net.ltgt.gradle.errorprone.errorprone
import com.diffplug.spotless.LineEnding
import org.jetbrains.dokka.gradle.engine.parameters.VisibilityModifier


plugins {
    `java-library`
    id("test-report-aggregation")
    id("jacoco-report-aggregation")
    id("com.diffplug.spotless")
    checkstyle
    `jvm-test-suite`
    id("com.github.ben-manes.versions")
    id("org.jetbrains.dokka")
    jacoco
    id("net.ltgt.errorprone")
}

val libs = extensions.getByType<VersionCatalogsExtension>().named("libs")

group = "io.github.jmltoolkit"
version = providers.gradleProperty("version").getOrElse("unspecified")

repositories {
    mavenCentral()
}

dependencies {
    implementation("com.google.errorprone:error_prone_core:2.50.0")

    // Mordant < 3.1.0 uses the JDK 22 FFM MemoryLayout.varHandle signature and crashes with
    // ClassCastException on JDK 21 terminals; 3.1.x falls back to JNA below JDK 22.
    constraints {
        implementation(libs.findLibrary("mordant").get())
        // JBehave 5.2.0 is the latest release and still depends on the vulnerable versions of
        // freemarker, plexus-utils, commons-io and commons-lang3 (Dependabot alerts); pin the
        // patched releases for the test classpath.
        testImplementation("org.freemarker:freemarker:2.3.35")
        testImplementation("org.codehaus.plexus:plexus-utils:4.0.3")
        testImplementation("commons-io:commons-io:2.16.1")
        testImplementation("org.apache.commons:commons-lang3:3.18.0")
        // The same commons-lang3 release reaches the runtime classpath of :tools:cli and :tools:lsp
        // through KeY's Isabelle translation (scala-isabelle).
        implementation("org.apache.commons:commons-lang3:3.18.0")
        // Google Truth requests the guava-android variant, which is older than the patched JRE build
        // used by the rest of the build.
        testImplementation(libs.findLibrary("com-google-guava-guava").get())
    }
}

// Apply a specific Java toolchain to ease working on different environments.

java {
    // Auto JDK setup
    toolchain {
        libs.findVersion("jdk").ifPresent {
            languageVersion.set(JavaLanguageVersion.of(it.toString()))
        }
    }
    //withSourcesJar()
    //withJavadocJar()
}

tasks.withType<JavaCompile> {
    options.encoding = "UTF-8"
    options.compilerArgs.add("-parameters")

    // See: https://docs.oracle.com/en/java/javase/12/tools/javac.html
    //options.compilerArgs.add("-Xlint:all,-deprecation,-removal")
    options.compilerArgs.add("-Xlint:-dep-ann")
    //"-Werror", // Terminates compilation when warnings occur.
    options.errorprone {
        disableWarningsInGeneratedCode = true
    }
    options.compilerArgs.addAll(listOf(
        "--should-stop=ifError=FLOW",
        "-XDaddTypeAnnotationsToSymbol=true"))
}

tasks.withType<Javadoc> {
    val options = options as StandardJavadocDocletOptions
    options.encoding = "UTF-8"
    isFailOnError = false
    options.addBooleanOption("Xdoclint:none", true)
    options.addBooleanOption("html5", true)
}

testing {
    suites {
        getByName<JvmTestSuite>("test") {
            useJUnitJupiter()
            targets {
                all {
                    testTask.configure {
                        maxHeapSize = "8g"
                        //jvmArgs("-Xmx2g")
                        //finalizedBy(tasks.jacocoTestReport)
                    }
                }
            }
        }
    }
}


configure<com.diffplug.gradle.spotless.SpotlessExtension> {
    java {
        targetExclude("build/generated-src/**")
        toggleOffOn()
        lineEndings = LineEnding.UNIX
        palantirJavaFormat(libs.findVersion("palantirJavaFormat").get().toString())
            .formatJavadoc(false)
            .style("PALANTIR")
        importOrder("", "java", "javax", "\\#")
        licenseHeaderFile("$rootDir/gradle/header", "(package|import|//)")
        trimTrailingWhitespace()
        endWithNewline()
    }
}

configure<CheckstyleExtension> {
    toolVersion = libs.findVersion("checkstyleVersion").get().toString()
    configFile = file("$rootDir/dev-files/JavaParser-CheckStyle.xml")
    isShowViolations = true
}

tasks.checkstyleMain {
    source("src/main/java")
    exclude("*/build/*")
}

dokka {
    dokkaSourceSets {
        configureEach {
            documentedVisibilities.set(setOf(VisibilityModifier.Protected))
            reportUndocumented.set(true)
            skipEmptyPackages.set(true)
            skipDeprecated.set(false)
            suppressGeneratedFiles.set(false)
            //samples.from("samples/Basic.kt", "samples/Advanced.kt")

            sourceLink {
                remoteUrl("https://github.com/jmltoolkit/jmltk/tree/main/")
                remoteLineSuffix.set("#L")
                localDirectory.set(rootDir)
            }
            perPackageOption {
                // Package options section
            }
            externalDocumentationLinks {
                externalDocumentationLinks.register("guava") {
                    url("https://javadoc.io/doc/com.google.guava/guava/latest/")
                    packageListUrl("https://javadoc.io/doc/com.google.guava/guava/33.0.0-jre/element-list")
                }
            }
        }
    }

    dokkaPublications.html {
        //moduleName.set()
        // Dokka reads every included README as module documentation and requires it to start
        // with a `# Module <name>` / `# Package <name>` header. Only include READMEs that
        // follow that convention; a human-facing README without it would fail the
        // all-modules page of the aggregate publication.
        val readme = layout.projectDirectory.file("README.md").asFile
        val firstLine = readme.takeIf { it.exists() }?.useLines { lines ->
            lines.firstOrNull { it.isNotBlank() }
        }
        if (firstLine != null && Regex("^#\\s*(Module|Package)\\s").containsMatchIn(firstLine)) {
            includes.from("README.md")
        }
    }
}

// To generate documentation in HTML
val dokkaHtmlJar = tasks.register<Jar>("dokkaHtmlJar") {
    description = "A HTML Documentation JAR containing Dokka HTML"
    from(tasks.dokkaGeneratePublicationHtml.flatMap { it.outputDirectory })
    archiveClassifier.set("html-doc")
}


jacoco {
    toolVersion = "0.8.15"
}

tasks.jacocoTestReport {
    dependsOn(tasks.test)

    reports {
        xml.required.set(true)
        html.required.set(true)
        csv.required.set(false)
    }
}
