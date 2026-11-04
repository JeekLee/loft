plugins { id("loft.bc-api") }

dependencies {
    implementation(project(":voice:voice-app"))
    // LiveKit adapters and the world-backed directory (ADR-0011: infra reaches the app only at runtime).
    runtimeOnly(project(":voice:voice-infra"))

    implementation(libs.spring.boot.starter.web)
    // OpenAPI annotations on VoiceApi (springdoc itself is switched on in runnable:server, dev only).
    implementation(libs.springdoc.openapi.starter.webmvc.ui)
}
