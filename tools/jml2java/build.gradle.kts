plugins {
    id("standard-kotlin")
}

dependencies {
    api(project(":jmlparser-core"))
    api(project(":jmlparser-symbol-solver-core"))
    api(project(":tools:utils"))
    testImplementation(libs.snakeyaml)
}
