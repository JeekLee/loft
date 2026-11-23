plugins { id("loft.infra") }

dependencies {
    implementation(project(":shared:kernel"))
    implementation(project(":message:message-app"))
    implementation(project(":message:message-domain"))
    implementation(project(":shared:setting:database"))
    // Cross-BC adapters follow CONTEXT_MAP: message -> identity (members, handles, account deletion),
    // social (friendship), moderation (blocks).
    implementation(project(":identity:identity-app"))
    implementation(project(":social:social-app"))
    implementation(project(":moderation:moderation-app"))
    testImplementation(libs.spring.boot.starter.test)
}
