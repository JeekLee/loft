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
    // YouTube Data API and oEmbed responses are JSON.
    implementation(libs.jackson.databind)
}
