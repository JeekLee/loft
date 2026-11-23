plugins { id("loft.bc-api") }

dependencies {
    // message-app exports message-domain and shared-kernel (api scope).
    implementation(project(":message:message-app"))
    // JPA persistence, the cross-BC adapters and the retention job reach the API only at runtime (ADR-0011).
    runtimeOnly(project(":message:message-infra"))

    implementation(libs.spring.boot.starter.web)
    implementation(libs.spring.boot.starter.validation)
    // OpenAPI annotations on the REST interfaces (springdoc itself is switched on in runnable:server, dev only).
    implementation(libs.springdoc.openapi.starter.webmvc.ui)
}
