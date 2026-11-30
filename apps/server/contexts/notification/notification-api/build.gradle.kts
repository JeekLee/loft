plugins { id("loft.bc-api") }

dependencies {
    implementation(project(":shared:protocol"))
    testImplementation(libs.spring.boot.starter.test)
    implementation(project(":shared:support:event"))
    // notification-app exposes application contracts; domain is implementation-only (ADR-0049).
    implementation(project(":notification:notification-app"))
    // JPA persistence and producer-event/identity adapters reach the API only at runtime (ADR-0011).

    implementation(libs.spring.boot.starter.web)
    implementation(libs.spring.boot.starter.validation)
    // OpenAPI annotations on the REST interfaces (springdoc itself is switched on in runnable:server, dev only).
    implementation(libs.springdoc.openapi.starter.webmvc.ui)
}
