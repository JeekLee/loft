plugins { id("loft.bc-api") }

dependencies {
    // upload-app exports upload-domain and shared-kernel (api scope).
    implementation(project(":upload:upload-app"))
    // JPA adapters, the mp3 probe and the local object store (ADR-0011: infra reaches the api only at runtime).
    runtimeOnly(project(":upload:upload-infra"))

    implementation(libs.spring.boot.starter.web)
    implementation(libs.spring.boot.starter.validation)
    // OpenAPI annotations on the REST interfaces (springdoc itself is switched on in runnable:server, dev only).
    implementation(libs.springdoc.openapi.starter.webmvc.ui)
}

dependencies {
    // Controller unit tests: in-memory use cases from upload-app's fixtures, MockMultipartFile from spring-test.
    testImplementation(testFixtures(project(":upload:upload-app")))
    testImplementation(libs.spring.boot.starter.test)
}
