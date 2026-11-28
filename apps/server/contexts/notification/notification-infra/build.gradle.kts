plugins { id("loft.infra") }

dependencies {
    implementation(project(":world:world-api"))
    implementation(project(":shared:kernel"))
    implementation(project(":notification:notification-app"))
    implementation(project(":notification:notification-domain"))
    implementation(project(":shared:setting:database"))
    // Cross-BC adapters follow CONTEXT_MAP: notification -> identity, studio, social (friends/message events),
    // playback (M22 perform events).
    implementation(project(":identity:identity-app"))
    implementation(project(":studio:studio-app"))
    implementation(project(":social:social-app"))
    implementation(project(":playback:playback-app"))
    testImplementation(libs.spring.boot.starter.test)
}
