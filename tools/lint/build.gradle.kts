plugins {
    id("standard-kotlin")
    alias(libs.plugins.ksp)
}

dependencies {
    api(project(":jmlparser-symbol-solver-core"))
    api(libs.violations)
    implementation(libs.logback)
    testImplementation(project(":tools:utils"))
    testImplementation(libs.gson)

    ksp(project(":tools:build-helpers"))
}

ksp {
    arg("specialInterface", "io.github.jmltoolkit.lint.LintRule")
}
