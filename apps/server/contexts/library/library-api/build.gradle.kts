plugins { id("loft.bc-api") }

dependencies {
    // library-app exports library-domain and shared-kernel (api scope).
    implementation(project(":library:library-app"))
    // JDBC persistence and playback adapters and track persistence (ADR-0011: infra reaches the api only at runtime).
    runtimeOnly(project(":library:library-infra"))

    implementation(libs.spring.boot.starter.web)
    implementation(libs.spring.boot.starter.validation)
    // OpenAPI annotations on the REST interfaces (springdoc itself is switched on in runnable:server, dev only).
    implementation(libs.springdoc.openapi.starter.webmvc.ui)
    testImplementation(testFixtures(project(":library:library-app")))
    testImplementation(libs.spring.boot.starter.test)
}
