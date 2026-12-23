plugins {
    id("standard-kotlin")
}

dependencies {
    api(project(":jmlparser-symbol-solver-core"))
}

tasks.named<Test>("test") {
    systemProperty("jmltk.repositoryRoot", rootProject.projectDir.absolutePath)
}
