plugins { id("loft.bc-api") }

dependencies {
    // playback-app exports playback-domain and shared-kernel (api scope).
    implementation(project(":playback:playback-app"))
    // JPA adapters, the SoundCloud metadata adapters, the scheduler and the studio and identity adapters (ADR-0011:
    // infra reaches the app only at runtime).
    runtimeOnly(project(":playback:playback-infra"))

    implementation(libs.spring.boot.starter.web)
    implementation(libs.spring.boot.starter.validation)
    // OpenAPI annotations on the REST interfaces (springdoc itself is switched on in runnable:server, dev only).
    implementation(libs.springdoc.openapi.starter.webmvc.ui)
}
