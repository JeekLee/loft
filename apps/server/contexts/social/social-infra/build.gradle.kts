plugins { id("loft.infra") }

dependencies {
    testImplementation(project(":identity:identity-app"))
    implementation(project(":shared:support:event"))
    implementation(project(":shared:support:realtime"))
    implementation(project(":world:world-api"))
    // Real domain fixtures in connector tests only (ADR-0049).
    testImplementation(project(":identity:identity-domain"))
    implementation(project(":shared:support:concurrency"))
    implementation(project(":shared:kernel"))
    implementation(project(":social:social-app"))
    implementation(project(":social:social-domain"))
    implementation(project(":shared:setting:database"))
    // Cross-BC adapters follow CONTEXT_MAP: social -> identity, studio, moderation (message reports).
    implementation(project(":identity:identity-api"))
    implementation(project(":studio:studio-app"))
    implementation(project(":moderation:moderation-app"))
    implementation(libs.spring.boot.autoconfigure)
    testImplementation(libs.spring.boot.starter.test)
}
