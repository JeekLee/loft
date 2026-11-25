plugins { id("loft.bc-api") }

dependencies {
    // social-app exposes application contracts; domain is implementation-only (ADR-0049).
    implementation(project(":social:social-app"))
    // Persistence and identity/studio adapters (ADR-0011: infra reaches the api only at runtime).
    runtimeOnly(project(":social:social-infra"))

    implementation(libs.spring.boot.starter.web)
    implementation(libs.spring.boot.starter.validation)
    // OpenAPI annotations on the REST interfaces (springdoc itself is switched on in runnable:server, dev only).
    implementation(libs.springdoc.openapi.starter.webmvc.ui)
}
