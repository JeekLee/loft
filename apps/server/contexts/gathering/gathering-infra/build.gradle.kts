plugins { id("loft.infra") }

dependencies {
    implementation(project(":shared:kernel"))
    implementation(project(":gathering:gathering-app"))
    implementation(project(":gathering:gathering-domain"))
    implementation(project(":shared:setting:database"))
    // Gathering facts and lifecycle events cross BC boundaries only through app modules.
    implementation(project(":identity:identity-app"))
    implementation(project(":social:social-app"))
    implementation(project(":studio:studio-app"))
    implementation(project(":message:message-app"))
    testImplementation(libs.spring.boot.starter.test)
}
