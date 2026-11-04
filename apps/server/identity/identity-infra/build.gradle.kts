plugins { id("loft.infra") }

dependencies {
    implementation(project(":shared-kernel"))
    implementation(project(":identity:identity-app"))
    implementation(project(":identity:identity-domain"))
    implementation(project(":setting:database"))
}
