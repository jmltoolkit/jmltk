buildscript {
    // The root build applies Dokka directly; its classpath resolves Jackson 2.22.2 transitively.
    // Force the patched release (Dependabot alerts for jackson-core/jackson-databind).
    configurations.classpath {
        resolutionStrategy {
            force(
                "com.fasterxml.jackson.core:jackson-core:2.23.0",
                "com.fasterxml.jackson.core:jackson-databind:2.23.0",
            )
        }
    }
}

plugins {
    alias(libs.plugins.spotless) apply false
    id("standard-kotlin") apply false
    alias(libs.plugins.dokka)
    jacoco
    id("jacoco-report-aggregation")
    id("test-report-aggregation")
}

repositories { mavenCentral() }

// GitHub-hosted runners share their egress IPs with every other Actions job, so Maven Central
// occasionally answers 429 Too Many Requests and a job fails halfway through resolving
// dependencies. On CI, ask Google's Central mirror first; `mavenCentral()` stays behind it, so
// anything that is not (yet) mirrored still resolves from the canonical repository. Local
// builds, and anyone consuming the published artifacts, never see this repository.
val centralMirrorOnCi: String? =
    providers
        .environmentVariable("JMLTK_CENTRAL_MIRROR")
        .getOrElse("https://maven-central.storage-download.googleapis.com/maven2/")
        .takeIf { !providers.environmentVariable("CI").orNull.isNullOrBlank() }

allprojects {
    repositories { centralMirrorOnCi?.let { maven(it) } }
}

dependencies {
    subprojects.forEach {
        if (it.buildFile.exists()) {
            dokka(it)
            jacocoAggregation(it)
            testReportAggregation(it)
        }
    }
}

reporting {
    reports {
        create<AggregateTestReport>("aggregateTestReport") {
            testSuiteName = "test"
        }
        create<JacocoCoverageReport>("aggregateCoverageReport") {
            testSuiteName = "test"
        }
    }
}


dokka {
    dokkaPublications.html {
        includes.from(file("README.md"))
        suppressInheritedMembers.set(false)
        suppressObviousFunctions.set(true)
        offlineMode.set(false)
    }
}

jacoco {
    toolVersion = "0.8.15"
}
