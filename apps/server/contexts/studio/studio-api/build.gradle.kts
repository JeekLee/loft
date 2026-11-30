plugins { id("loft.bc-api") }

dependencies {
    implementation(project(":shared:protocol"))
    testImplementation(libs.spring.boot.starter.test)
    implementation(libs.spring.tx)
    implementation(project(":shared:support:event"))
    // Application exports the shared kernel; its domain is hidden (ADR-0049).
    implementation(project(":studio:studio-app"))

    implementation(libs.spring.boot.starter.web)
    implementation(libs.spring.boot.starter.validation)
    // OpenAPI annotations on the REST interfaces (springdoc itself is switched on in runnable:server, dev only).
    implementation(libs.springdoc.openapi.starter.webmvc.ui)
}
