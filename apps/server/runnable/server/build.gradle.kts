plugins {
    id("loft.boot")
}

dependencies {
    implementation(project(":shared-kernel"))
    // Every bounded context's entry points; each <bc>-api brings its <bc>-infra at runtime.
    implementation(project(":identity:identity-api"))
    // The realtime adapter (api.realtime) re-checks the login against identity's app port and listens to its events.
    implementation(project(":identity:identity-app"))
    // Generated loft.v1 classes for the realtime adapter.
    implementation(project(":protocol"))

    // Boot, actuator and the integration test harness (Testcontainers PostgreSQL).
    implementation(libs.spring.boot.starter.web)
    implementation(libs.spring.boot.starter.validation)
    implementation(libs.spring.boot.starter.actuator)
    implementation(libs.spring.boot.starter.websocket)
    implementation(libs.spring.boot.starter.security)
    implementation(libs.spring.boot.starter.oauth2.client)
    // HTTP sessions stored in PostgreSQL (schema from Flyway V3, never auto-initialized).
    implementation(libs.spring.session.jdbc)
    // OpenAPI description of the REST API (dev profile only); the web's TS types are generated from it.
    implementation(libs.springdoc.openapi.starter.webmvc.ui)
    testImplementation(testFixtures(project(":identity:identity-api")))
    testImplementation(libs.spring.boot.starter.test)
    testImplementation(libs.spring.security.test)
    testImplementation(libs.spring.boot.testcontainers)
    testImplementation(libs.testcontainers.postgresql)
    // SessionWipeMigrationIT runs the real migrations step by step on a scratch database.
    testImplementation(libs.flyway.core)

    // Architecture rules (ArchUnit) and the JPA annotations their violation fixtures use.
    testImplementation(libs.archunit)
    testImplementation(libs.jakarta.persistence.api)
    testCompileOnly(libs.spring.data.jpa)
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
    filter { includeTestsMatching("com.jeeklee.loft.api.openapi.OpenApiDevIT") }
    systemProperty("loft.openapi.write", "true")
    outputs.upToDateWhen { false }
}
