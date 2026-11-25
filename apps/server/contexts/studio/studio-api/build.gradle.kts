plugins { id("loft.bc-api") }

dependencies {
    // Application exports the shared kernel; its domain is hidden (ADR-0049).
    implementation(project(":studio:studio-app"))
    // The JPA adapters, BCrypt hasher and id randomness reach the app only at runtime (ADR-0011).
    runtimeOnly(project(":studio:studio-infra"))

    implementation(libs.spring.boot.starter.web)
    implementation(libs.spring.boot.starter.validation)
    // OpenAPI annotations on the REST interfaces (springdoc itself is switched on in runnable:server, dev only).
    implementation(libs.springdoc.openapi.starter.webmvc.ui)
}
