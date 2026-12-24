plugins {
    id("standard-kotlin")
    alias(libs.plugins.kotlin.serialization)
}

dependencies {
    // JavaParser/JML AST and the symbol solver are used directly by the server and its tests.
    api(project(":jmlparser-core"))
    implementation(project(":jmlparser-symbol-solver-core"))

    testImplementation(kotlin("test"))
    implementation(libs.kotlinx.serialization.core)
    implementation(libs.kotlinx.serialization.json)
    implementation(kotlin("serialization"))

    implementation(project(":tools:utils"))
    implementation(project(":tools:lint"))
    implementation(project(":tools:vcg"))

    implementation(libs.tinylog.api.kotlin)
    implementation(libs.tinylog.api)
    implementation(libs.tinylog.impl)

    implementation(libs.eclipse.lsp4j)

    // KeY's nparser is used for .key highlighting/symbols. Exclude its bundled JavaParser fork so
    // the fork's JML-enabled parser is the only com.github.javaparser implementation on the classpath.
    implementation(libs.key.core) {
        exclude(group = "org.key-project.proofjava")
    }

    implementation(libs.clickt)
}

tasks.named<Test>("test") {
    systemProperty("jmltk.lsp.workspace", layout.projectDirectory.dir("workspace").asFile.absolutePath)
    systemProperty("jmltk.lsp.projectVersion", project.version.toString())
}
