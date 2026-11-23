plugins { id("loft.infra") }

dependencies {
    implementation(project(":shared:kernel"))
    implementation(project(":library:library-app"))
    implementation(project(":library:library-domain"))
    implementation(project(":shared:setting:database"))
    // Cross-BC adapters follow CONTEXT_MAP: library -> playback, upload.
    implementation(project(":playback:playback-app"))
    implementation(project(":upload:upload-app"))
    testImplementation(libs.spring.boot.starter.test)
}
