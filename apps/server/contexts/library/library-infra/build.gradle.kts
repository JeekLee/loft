plugins { id("loft.infra") }

dependencies {
    implementation(project(":shared:kernel"))
    implementation(project(":library:library-app"))
    implementation(project(":library:library-domain"))
    implementation(project(":shared:setting:database"))
    // Cross-BC adapters follow CONTEXT_MAP: library -> playback, identity.
    implementation(project(":playback:playback-app"))
    implementation(project(":identity:identity-app"))
    implementation(project(":shared:storage"))
    implementation(libs.jaudiotagger)
    testImplementation(testFixtures(project(":library:library-app")))
    testImplementation(libs.spring.boot.starter.test)
}
