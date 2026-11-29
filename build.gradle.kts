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
