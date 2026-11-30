plugins { id("loft.bc-api") }

dependencies {
    testImplementation(libs.spring.boot.starter.test)
    implementation(project(":shared:protocol"))
    implementation(libs.spring.tx)
    implementation(project(":shared:support:event"))
    // social-app exposes application contracts; domain is implementation-only (ADR-0049).
    implementation(project(":social:social-app"))

    implementation(libs.spring.boot.starter.web)
    implementation(libs.spring.boot.starter.validation)
    // OpenAPI annotations on the REST interfaces (springdoc itself is switched on in runnable:server, dev only).
    implementation(libs.springdoc.openapi.starter.webmvc.ui)
}
