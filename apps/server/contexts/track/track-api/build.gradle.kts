plugins { id("loft.bc-api") }

dependencies {
    implementation(project(":shared:support:event"))
    // The application boundary exports only shared kernel types.
    implementation(project(":track:track-app"))

    implementation(libs.spring.boot.starter.web)
    implementation(libs.spring.boot.starter.validation)
    // OpenAPI annotations on the REST interfaces (springdoc itself is switched on in runnable:server, dev only).
    implementation(libs.springdoc.openapi.starter.webmvc.ui)
    // In-memory persistence fixtures assert domain state after controller writes.
    testImplementation(project(":track:track-domain"))
    testImplementation(testFixtures(project(":track:track-app")))
    testImplementation(libs.spring.boot.starter.test)
}
