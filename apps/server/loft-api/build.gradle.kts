import net.ltgt.gradle.errorprone.errorprone

plugins {
    id("loft.api")
    alias(libs.plugins.protobuf)
}

dependencies {
    implementation(project(":loft-app"))
    implementation(project(":loft-domain"))
    runtimeOnly(project(":loft-infra"))

    // Boot, actuator and the integration test harness (Testcontainers PostgreSQL).
    implementation(libs.spring.boot.starter.web)
    implementation(libs.spring.boot.starter.validation)
    implementation(libs.spring.boot.starter.actuator)
    testImplementation(libs.spring.boot.starter.test)
    testImplementation(libs.spring.boot.testcontainers)
    testImplementation(libs.testcontainers.postgresql)

    // Architecture rules (ArchUnit) and the JPA annotations their violation fixtures use.
    testImplementation(libs.archunit)
    testImplementation(libs.jakarta.persistence.api)
}

// --- Protobuf (loft.v1 wire protocol) ---
// Schemas live in packages/protocol; generated Java classes stay in loft-api only.
sourceSets {
    main {
        proto {
            srcDir("../../../packages/protocol/proto")
        }
    }
}

dependencies {
    implementation(libs.protobuf.java)
}

protobuf {
    protoc {
        artifact = libs.protobuf.protoc.get().toString()
    }
}

// Generated code is not ours to format or lint.
spotless {
    java {
        targetExclude("build/generated/**")
    }
}

tasks.withType<JavaCompile>().configureEach {
    options.errorprone {
        disableWarningsInGeneratedCode = true
        excludedPaths = ".*/build/generated/.*"
    }
}
