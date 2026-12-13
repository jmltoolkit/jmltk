pluginManagement {
    repositories {
        // On CI, ask Google's Maven Central mirror first; see the root settings.gradle.kts.
        // This build has no pluginManagement block otherwise, so the implicit Gradle Plugin
        // Portal default has to be listed explicitly.
        if (!providers.environmentVariable("CI").orNull.isNullOrBlank()) {
            maven(providers.environmentVariable("JMLTK_CENTRAL_MIRROR").getOrElse("https://maven-central.storage-download.googleapis.com/maven2/"))
        }
        gradlePluginPortal()
        mavenCentral()
    }
}

dependencyResolutionManagement {
    // Reuse version catalog from the main build.
    versionCatalogs {
        create("libs", { from(files("../gradle/libs.versions.toml")) })
    }
}
