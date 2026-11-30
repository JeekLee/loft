plugins { id("loft.bc-api") }

dependencies {
    implementation(project(":shared:support:event"))
    // bulletin-app exposes application contracts; domain is implementation-only (ADR-0049).
    implementation(project(":bulletin:bulletin-app"))

    implementation(libs.spring.boot.starter.web)
    implementation(libs.spring.boot.starter.validation)
    // OpenAPI annotations on the REST interfaces (springdoc itself is switched on in runnable:server, dev only).
    implementation(libs.springdoc.openapi.starter.webmvc.ui)
}
