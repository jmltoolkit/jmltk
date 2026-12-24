import com.vanniktech.maven.publish.JavadocJar
import com.vanniktech.maven.publish.KotlinJvm
import com.vanniktech.maven.publish.SourcesJar

plugins {
    kotlin("jvm")
    id("buildlogic.java-conventions")
}

val libs = extensions.getByType<VersionCatalogsExtension>().named("libs")

// JVM exports required to use google-java-format's package-private javac bridge.
extra["googleJavaFormatExports"] =
    listOf(
        "--add-exports",
        "jdk.compiler/com.sun.tools.javac.api=ALL-UNNAMED",
        "--add-exports",
        "jdk.compiler/com.sun.tools.javac.file=ALL-UNNAMED",
        "--add-exports",
        "jdk.compiler/com.sun.tools.javac.parser=ALL-UNNAMED",
        "--add-exports",
        "jdk.compiler/com.sun.tools.javac.tree=ALL-UNNAMED",
        "--add-exports",
        "jdk.compiler/com.sun.tools.javac.util=ALL-UNNAMED",
    )

dependencies {
    api(project(":jmlparser-core"))
    testImplementation(libs.findBundle("testing").get())
    testRuntimeOnly(libs.findBundle("testing-runtime").get())
}

kotlin {
    jvmToolchain(21)
}

tasks.named<Test>("test") {
    useJUnitPlatform()

    maxHeapSize = "1G"

    testLogging {
        events("passed", "failed")
        // a timed-out test's failure carries the stack of the thread it was stuck in
        exceptionFormat = org.gradle.api.tasks.testing.logging.TestExceptionFormat.FULL
    }

    // CI passes `-PtestMethodTimeout=8m`: every test method without its own @Timeout then
    // fails after that long instead of hanging the step, and the failure names the test and
    // shows where it was blocked (a solver read, a lock). The test runs in a separate thread,
    // so even a call that ignores interrupts is abandoned and the suite goes on; the thread
    // dump covers @Timeout tests that keep the default same-thread mode.
    providers.gradleProperty("testMethodTimeout").orNull?.let {
        systemProperty("junit.jupiter.execution.timeout.testable.method.default", it)
        systemProperty("junit.jupiter.execution.timeout.thread.mode.default", "SEPARATE_THREAD")
        systemProperty("junit.jupiter.execution.timeout.threaddump.enabled", "true")
    }

    // Forward the per-instance solver budget override (tools/vcg `SolverTimeouts`)
    // to the test JVM: Gradle test workers do not inherit `-D` from the Gradle JVM.
    providers.systemProperty("vcg.solverTimeoutMillis").orNull?.let {
        systemProperty("vcg.solverTimeoutMillis", it)
    }
}

tasks.jar {
    manifest {
        attributes(
            mapOf(
                "Implementation-Title" to project.name,
                "Implementation-Version" to project.version,
            ),
        )
    }
}

configure<com.diffplug.gradle.spotless.SpotlessExtension> {
    kotlin {
        target("src/**/*.kt")
        ktlint().setEditorConfigPath("$rootDir/.editorconfig")
        trimTrailingWhitespace()
        endWithNewline()
        licenseHeaderFile("$rootDir/gradle/header", "(package|import|//)")
    }

    kotlinGradle {
        target("*.gradle.kts", "buildSrc/**/*.gradle.kts")
        ktlint()
        trimTrailingWhitespace()
        endWithNewline()
    }
}