plugins {
    id("standard-kotlin")
}

val catalog = extensions.getByType<VersionCatalogsExtension>().named("libs")

dependencies {
    implementation(libs.ksp.symbol.processing.api)
    testImplementation(catalog.findLibrary("org-junit-jupiter-junit-jupiter-api").get())
    testRuntimeOnly(catalog.findLibrary("org-junit-jupiter-junit-jupiter-engine").get())
}
