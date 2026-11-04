plugins { id("loft.bc-api") }

dependencies {
    // studio-app exports studio-domain and shared-kernel (api scope).
    implementation(project(":studio:studio-app"))
    // The JPA adapters, BCrypt hasher and id randomness reach the app only at runtime (ADR-0011).
    runtimeOnly(project(":studio:studio-infra"))
}
