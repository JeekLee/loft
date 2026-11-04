plugins { id("loft.infra") }

dependencies {
    implementation(project(":shared-kernel"))
    implementation(project(":playback:playback-app"))
    implementation(project(":playback:playback-domain"))
    implementation(project(":setting:database"))
    // StudioDirectoryView and the revoke/return listeners go through studio's application layer (CONTEXT_MAP:
    // playback -> studio).
    implementation(project(":studio:studio-app"))
    // The caller's nickname and stored role for the HTTP use cases (CONTEXT_MAP: playback -> identity, M5 P5).
    implementation(project(":identity:identity-app"))
    // Channel audiences and occupancy from the world actor's published copy (CONTEXT_MAP: playback -> world, M5 P6).
    implementation(project(":world:world-app"))
    // Upload lookups, media URLs and UploadDeleted (CONTEXT_MAP: playback -> upload, M5 P6).
    implementation(project(":upload:upload-app"))
    // YouTube Data API and oEmbed responses are JSON.
    implementation(libs.jackson.databind)

    testImplementation(testFixtures(project(":upload:upload-app")))
}
