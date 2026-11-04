plugins { id("loft.bc-api") }

dependencies {
    implementation(project(":playback:playback-app"))
    // JPA adapters, the YouTube metadata adapters, the scheduler and the studio adapter (ADR-0011: infra reaches the
    // app only at runtime). The HTTP endpoints come in M5 P5.
    runtimeOnly(project(":playback:playback-infra"))
}
