plugins { id("loft.bc-api") }

dependencies {
    implementation(project(":world:world-app"))
    // The map loader and the identity-backed profiles (ADR-0011: infra reaches the app only at runtime).
    runtimeOnly(project(":world:world-infra"))
}
