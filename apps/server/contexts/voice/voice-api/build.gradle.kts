plugins { id("loft.bc-api") }

dependencies {
    implementation(project(":voice:voice-app"))
    // Legacy AFTER_COMMIT listener only; name/JSON migration belongs to PR 12.
    implementation(project(":identity:identity-app"))
    implementation(libs.spring.tx)

    implementation(libs.spring.boot.starter.web)
    // OpenAPI annotations on VoiceApi (springdoc itself is switched on in runnable:server, dev only).
    implementation(libs.springdoc.openapi.starter.webmvc.ui)
}
