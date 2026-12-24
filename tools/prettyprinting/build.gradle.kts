plugins {
    id("standard-kotlin")
    application
}

val googleJavaFormatExports = extra["googleJavaFormatExports"] as List<String>

application {
    mainClass = "io.github.jmltoolkit.prettyprinting.MainKt"
    applicationName = "jmltk-pp"
    applicationDefaultJvmArgs = googleJavaFormatExports
}

dependencies {
    implementation(libs.clickt)
    implementation(libs.google.java.format)
}

tasks.withType<JavaCompile> {
    options.compilerArgs.addAll(googleJavaFormatExports)
}

tasks.named<JavaExec>("run") {
    standardInput = System.`in`
}

tasks.test {
    jvmArgs(googleJavaFormatExports)
}
