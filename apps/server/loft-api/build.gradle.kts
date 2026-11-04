plugins { id("loft.api") }

dependencies {
    implementation(project(":loft-app"))
    implementation(project(":loft-domain"))
    runtimeOnly(project(":loft-infra"))
}
