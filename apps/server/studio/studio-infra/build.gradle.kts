plugins { id("loft.infra") }

dependencies {
    implementation(project(":shared-kernel"))
    implementation(project(":studio:studio-app"))
    implementation(project(":studio:studio-domain"))
    implementation(project(":setting:database"))
    // BCryptPasswordHasher (port PasswordHasher): lock passwords are stored as BCrypt hashes only.
    implementation(libs.spring.security.crypto)
    // StudioMembers reads names and tags through identity's application layer (CONTEXT_MAP: studio -> identity).
    implementation(project(":identity:identity-app"))
    implementation(project(":upload:upload-app"))
    implementation(libs.jackson.databind)
}

val repoRoot = rootProject.layout.projectDirectory.dir("../..")
tasks.processResources {
    from(repoRoot.file("apps/web/public/assets/art/palette.json")) { into("loft/art") }
}
