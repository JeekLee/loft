import net.ltgt.gradle.errorprone.errorprone

plugins {
    id("loft.api")
    alias(libs.plugins.protobuf)
}

dependencies {
    implementation(project(":shared-kernel"))
    implementation(project(":app"))
    implementation(project(":domain"))
    runtimeOnly(project(":infra"))

    // Boot, actuator and the integration test harness (Testcontainers PostgreSQL).
    implementation(libs.spring.boot.starter.web)
    implementation(libs.spring.boot.starter.validation)
    implementation(libs.spring.boot.starter.actuator)
    implementation(libs.spring.boot.starter.websocket)
    // Security filter chain, session cookie, CSRF and Google OAuth2/OIDC login (M1 identity).
    implementation(libs.spring.boot.starter.security)
    implementation(libs.spring.boot.starter.oauth2.client)
    // HTTP sessions stored in PostgreSQL (schema from Flyway V3, never auto-initialized).
    implementation(libs.spring.session.jdbc)
    // OpenAPI description of the REST API (dev profile only); the web's TS types are generated from it.
    implementation(libs.springdoc.openapi.starter.webmvc.ui)
    testImplementation(libs.spring.boot.starter.test)
    testImplementation(libs.spring.security.test)
    testImplementation(libs.spring.boot.testcontainers)
    testImplementation(libs.testcontainers.postgresql)

    // Architecture rules (ArchUnit) and the JPA annotations their violation fixtures use.
    testImplementation(libs.archunit)
    testImplementation(libs.jakarta.persistence.api)
    testCompileOnly(libs.spring.data.jpa)
}

// --- Protobuf (loft.v1 wire protocol) ---
// Schemas live in packages/protocol; generated Java classes stay in api only.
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

// ArchitectureTest checks its hardcoded BC allow-list against docs/CONTEXT_MAP.md.
// Declared as an input so editing the table re-runs the tests instead of reusing a cached result.
val contextMap = rootProject.layout.projectDirectory.file("../../docs/CONTEXT_MAP.md")
// OpenApiDevIT compares the served API description with this committed file (the web generates its TS types
// from it). An input too, so editing the file re-runs the check.
val openApiSpec = layout.projectDirectory.file("openapi/loft-api.json")
tasks.withType<Test>().configureEach {
    inputs.file(contextMap).withPathSensitivity(PathSensitivity.RELATIVE).withPropertyName("contextMap")
    systemProperty("loft.contextMap", contextMap.asFile.absolutePath)
    inputs.file(openApiSpec).withPathSensitivity(PathSensitivity.RELATIVE).withPropertyName("openApiSpec")
    systemProperty("loft.openapiSpec", openApiSpec.asFile.absolutePath)
}

// Rewrites openapi/loft-api.json from the running app (dev profile, Testcontainers PostgreSQL; needs Docker, no
// manually started server). Then: corepack pnpm --filter @loft/web gen:api
tasks.register<Test>("openApiSpec") {
    description = "Writes the dev profile's /v3/api-docs to openapi/loft-api.json (needs Docker)."
    group = "documentation"
    val testSourceSet = sourceSets["test"]
    testClassesDirs = testSourceSet.output.classesDirs
    classpath = testSourceSet.runtimeClasspath
    useJUnitPlatform { includeTags("integration") }
    filter { includeTestsMatching("dev.jeeklee.loft.api.openapi.OpenApiDevIT") }
    systemProperty("loft.openapi.write", "true")
    outputs.upToDateWhen { false }
}
