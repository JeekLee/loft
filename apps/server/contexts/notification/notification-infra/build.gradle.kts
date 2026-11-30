plugins { id("loft.infra") }

dependencies {
    implementation(project(":shared:support:concurrency"))
    implementation(project(":shared:support:event"))
    implementation(project(":shared:support:realtime"))
    implementation(project(":social:social-api"))
    implementation(project(":world:world-api"))
    implementation(project(":shared:kernel"))
    implementation(project(":notification:notification-app"))
    implementation(project(":notification:notification-domain"))
    implementation(project(":shared:setting:database"))
    // Cross-BC adapters follow CONTEXT_MAP: notification -> identity, studio, social (friends/message events).
    implementation(project(":identity:identity-api"))
    implementation(project(":studio:studio-app"))
    testImplementation(libs.spring.boot.starter.test)
}
