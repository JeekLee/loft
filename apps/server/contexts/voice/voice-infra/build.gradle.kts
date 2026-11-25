plugins { id("loft.infra") }

dependencies {
    // Existing adapter regressions construct callee aggregates; production uses raw app contracts.
    testImplementation(project(":world:world-domain"))

    implementation(project(":shared:kernel"))
    implementation(project(":voice:voice-app"))
    implementation(project(":voice:voice-domain"))
    // Display names and the world id come from world's application layer (CONTEXT_MAP: voice -> world).
    implementation(project(":world:world-app"))
    implementation(libs.spring.context)
    // Required LiveKit @ConfigurationProperties binding.
    implementation(libs.spring.boot.autoconfigure)
    implementation(libs.livekit.server)
    implementation(libs.micrometer.core)
    implementation(libs.slf4j.api)

    testImplementation(libs.spring.boot.starter.test)
    // LiveKitTokenIssuerTest decodes the JWT claims.
    testImplementation(libs.jackson.databind)
}
