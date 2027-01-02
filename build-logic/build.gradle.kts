plugins {
    `kotlin-dsl`
}

repositories {
    // On CI, ask Google's Maven Central mirror first; see the root settings.gradle.kts.
    if (!providers.environmentVariable("CI").orNull.isNullOrBlank()) {
        maven(providers.environmentVariable("JMLTK_CENTRAL_MIRROR").getOrElse("https://maven-central.storage-download.googleapis.com/maven2/"))
    }
    gradlePluginPortal()
    mavenCentral()
}

dependencies {
    implementation(libs.kotlin.gradle.plugin)
    implementation(libs.spotless)
    implementation(libs.dokka)
    implementation(libs.vanniktech.maven)
    implementation(libs.gradle.versions)
    implementation(libs.jacoco.cobertura)
    implementation(libs.errorprone)

    // Dokka 2.3.0 is the latest release and still depends on Jackson 2.22.2, which is affected by
    // the Dependabot alerts for jackson-core and jackson-databind; pin the patched release for the
    // plugin classpath.
    constraints {
        implementation("com.fasterxml.jackson.core:jackson-core:2.23.1")
        implementation("com.fasterxml.jackson.core:jackson-databind:2.23.1")
    }

    // https://github.com/Kotlin/dokka
    // Dokka is a documentation engine for Kotlin like JavaDoc for Java
    // add("implementation", libs.findLibrary("dokka-gradle").get())

    // https://detekt.dev/docs/gettingstarted/gradle/
    // A static code analyzer for Kotlin
    // add("implementation", libs.findLibrary("detekt-gradle").get())
}
