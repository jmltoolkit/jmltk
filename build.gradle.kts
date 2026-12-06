buildscript {
    // The root build applies Dokka directly; its classpath resolves an old Jackson release
    // transitively. Force the patched release (Dependabot alerts for jackson-core/jackson-databind).
    configurations.classpath {
        resolutionStrategy {
            force(
                "com.fasterxml.jackson.core:jackson-core:2.22.3",
                "com.fasterxml.jackson.core:jackson-databind:2.22.3",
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

dependencies {
    subprojects.forEach {
        if(it.name != "tools") {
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
