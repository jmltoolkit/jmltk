plugins {
    id("standard-kotlin")
}

dependencies {
    api(project(":tools:smt"))
    testImplementation(project(":jmlparser-symbol-solver-core"))
}
