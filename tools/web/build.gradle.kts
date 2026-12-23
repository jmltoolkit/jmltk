plugins {
    id("standard-kotlin")
}

dependencies {
    implementation(libs.ktor.core)
    implementation(libs.ktor.netty)
    implementation(libs.ktor.statuspages)
    implementation(libs.ktor.serverhtml)
    implementation(libs.logback)
}
