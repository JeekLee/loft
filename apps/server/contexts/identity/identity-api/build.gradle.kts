plugins {
    id("loft.bc-api")
    `java-test-fixtures`
}

dependencies {
    implementation("org.springframework:spring-tx")
    implementation(project(":shared:support:event"))
    implementation(project(":shared:support:realtime"))
    implementation(libs.spring.boot.starter.websocket)

    // Application exports the shared kernel; its domain is hidden (ADR-0049).
    implementation(project(":identity:identity-app"))

    implementation(libs.spring.boot.starter.web)
    implementation(libs.spring.boot.starter.validation)
    // Security filter chain, session cookie, CSRF and Google OAuth2/OIDC login.
    implementation(libs.spring.boot.starter.security)
    implementation(libs.spring.boot.starter.oauth2.client)
    // HTTP sessions stored in PostgreSQL (schema from Flyway V3, never auto-initialized).
    // OpenAPI annotations on the REST interfaces (springdoc itself is switched on in runnable:server, dev only).
    implementation(libs.springdoc.openapi.starter.webmvc.ui)

    testImplementation(libs.spring.boot.starter.test)
    testImplementation(libs.spring.security.test)

    // In-memory identity use cases for unit and web slice tests here and in runnable:server.
    testFixturesApi(project(":shared:kernel"))
    testFixturesApi(project(":identity:identity-app"))
    testFixturesApi(project(":identity:identity-domain"))
    testFixturesImplementation(project(":shared:support:security"))
    testFixturesImplementation(libs.spring.boot.starter.test)
}
