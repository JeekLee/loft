plugins { id("loft.bc-api") }

dependencies {
    // track-app exports track-domain and shared-kernel (api scope).
    implementation(project(":track:track-app"))
    // JDBC persistence and playback adapters and track persistence (ADR-0011: infra reaches the api only at runtime).
    runtimeOnly(project(":track:track-infra"))

    implementation(libs.spring.boot.starter.web)
    implementation(libs.spring.boot.starter.validation)
    // OpenAPI annotations on the REST interfaces (springdoc itself is switched on in runnable:server, dev only).
    implementation(libs.springdoc.openapi.starter.webmvc.ui)
    testImplementation(testFixtures(project(":track:track-app")))
    testImplementation(libs.spring.boot.starter.test)
}
