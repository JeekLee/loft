plugins { id("loft.infra") }

dependencies {
    // Real domain fixtures in connector tests only (ADR-0049).
    testImplementation(project(":identity:identity-domain"))
    implementation(project(":shared:kernel"))
    implementation(project(":track:track-app"))
    implementation(project(":track:track-domain"))
    implementation(project(":shared:setting:database"))
    // Cross-BC adapters follow CONTEXT_MAP: track -> playback, identity.
    implementation(project(":playback:playback-app"))
    implementation(project(":identity:identity-app"))
    implementation(project(":shared:setting:storage"))
    implementation(libs.jaudiotagger)
    testImplementation(testFixtures(project(":track:track-app")))
    testImplementation(libs.spring.boot.starter.test)
}
