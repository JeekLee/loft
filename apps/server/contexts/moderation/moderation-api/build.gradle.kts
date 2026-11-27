plugins { id("loft.bc-api") }

dependencies {
    // moderation-app exposes application contracts; domain is implementation-only (ADR-0049).
    implementation(project(":moderation:moderation-app"))

    implementation(libs.spring.boot.starter.web)
    implementation(libs.spring.boot.starter.validation)
    // OpenAPI annotations on the REST interfaces (springdoc itself is switched on in runnable:server, dev only).
    implementation(libs.springdoc.openapi.starter.webmvc.ui)
}
