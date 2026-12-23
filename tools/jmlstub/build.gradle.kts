plugins {
    id("standard-kotlin")
}

dependencies {
    implementation(libs.org.javassist.javassist)
    testImplementation(project(":jmlparser-symbol-solver-core"))
}
