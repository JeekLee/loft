plugins { id("loft.bc-api") }

dependencies {
    // studio-app exports studio-domain and shared-kernel (api scope).
    implementation(project(":studio:studio-app"))
    // The JPA adapters, BCrypt hasher and id randomness reach the app only at runtime (ADR-0011).
    runtimeOnly(project(":studio:studio-infra"))

    implementation(libs.spring.boot.starter.web)
    implementation(libs.spring.boot.starter.validation)
    // OpenAPI annotations on the REST interfaces (springdoc itself is switched on in runnable:server, dev only).
    implementation(libs.springdoc.openapi.starter.webmvc.ui)
}
