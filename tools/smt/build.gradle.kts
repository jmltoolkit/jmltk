plugins {
    id("standard-kotlin")
}

dependencies {
    // JavaParser AST/core types are part of this module's public API.
    api(project(":jmlparser-core"))
    // Symbol resolution for the legacy SMTFacade/JmlExpr2Smt translator path.
    implementation(project(":jmlparser-symbol-solver-core"))
    // JML AST helpers (JMLUtils) used internally by the translator.
    implementation(project(":tools:utils"))

    testImplementation(libs.snakeyaml)
}
