plugins { id("loft.infra") }

dependencies {
    implementation(project(":shared:kernel"))
    implementation(project(":track:track-app"))
    implementation(project(":track:track-domain"))
    implementation(project(":shared:setting:database"))
    // Cross-BC adapters follow CONTEXT_MAP: track -> playback, identity.
    implementation(project(":playback:playback-app"))
    implementation(project(":identity:identity-api"))
    implementation(project(":shared:setting:storage"))
    implementation(libs.jaudiotagger)
    testImplementation(testFixtures(project(":track:track-app")))
    testImplementation(libs.spring.boot.starter.test)
}
