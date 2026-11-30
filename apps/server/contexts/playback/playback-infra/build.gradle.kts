plugins { id("loft.infra") }

dependencies {
    implementation(libs.micrometer.core)
    testImplementation(libs.spring.boot.starter.test)

    testImplementation(project(":identity:identity-domain"))
    // Existing adapter regressions construct callee aggregates; production uses raw app contracts.
    testImplementation(project(":track:track-domain"))

    implementation(project(":shared:kernel"))
    implementation(project(":playback:playback-app"))
    implementation(project(":playback:playback-domain"))
    implementation(project(":shared:setting:database"))
    // StudioDirectoryView and the revoke/return listeners go through studio's application layer (CONTEXT_MAP:
    // playback -> studio).
    implementation(project(":studio:studio-app"))
    // The caller's nickname and stored role for the HTTP use cases (CONTEXT_MAP: playback -> identity, M5 P5).
    implementation(project(":identity:identity-app"))
    // Published audience facts and enqueue-only stage/sign commands through world internal API.
    implementation(project(":world:world-api"))
    // Upload lookups, media URLs and TrackDeleted (CONTEXT_MAP: playback -> track, M5 P6).
    implementation(project(":track:track-app"))
    // SoundCloud oEmbed responses are JSON.
    implementation(libs.jackson.databind)

    testImplementation(testFixtures(project(":track:track-app")))
}

// Real-network smoke is opt-in; default build/check/integrationTest stay hermetic.
tasks.named<Test>("test") {
    useJUnitPlatform { excludeTags("external") }
}

tasks.register<Test>("externalTest") {
    description = "Checks real public SoundCloud oEmbed responses (requires network)."
    group = "verification"
    testClassesDirs = sourceSets["test"].output.classesDirs
    classpath = sourceSets["test"].runtimeClasspath
    useJUnitPlatform { includeTags("external") }
    outputs.upToDateWhen { false }
    testLogging { events("passed", "failed"); showStandardStreams = true }
}
