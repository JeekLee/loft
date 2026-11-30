plugins { id("loft.infra") }

dependencies {
    testImplementation("org.mockito:mockito-core")
    testImplementation(project(":identity:identity-app"))
    implementation(project(":shared:support:event"))
    implementation(project(":shared:support:realtime"))
    implementation(project(":world:world-api"))
    // Real domain fixtures in connector tests only (ADR-0049).
    testImplementation(project(":identity:identity-domain"))
    implementation(project(":shared:support:concurrency"))
    implementation(project(":shared:kernel"))
    implementation(project(":studio:studio-app"))
    implementation(project(":studio:studio-domain"))
    implementation(project(":shared:setting:database"))
    // BCryptPasswordHasher (port PasswordHasher): lock passwords are stored as BCrypt hashes only.
    implementation(libs.spring.security.crypto)
    // StudioMembers reads names and tags through identity's internal API (CONTEXT_MAP: studio -> identity).
    implementation(project(":identity:identity-api"))
    implementation(project(":shared:setting:storage"))
    implementation(project(":social:social-app"))
    implementation(libs.jackson.databind)
}
