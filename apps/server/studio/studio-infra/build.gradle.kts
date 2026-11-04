plugins { id("loft.infra") }

dependencies {
    implementation(project(":shared-kernel"))
    implementation(project(":studio:studio-app"))
    implementation(project(":studio:studio-domain"))
    implementation(project(":setting:database"))
    // BCryptPasswordHasher (port PasswordHasher): lock passwords are stored as BCrypt hashes only.
    implementation(libs.spring.security.crypto)
}
