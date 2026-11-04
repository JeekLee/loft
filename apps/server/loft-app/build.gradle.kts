plugins { id("loft.app") }

dependencies {
    api(project(":loft-shared-kernel"))
    implementation(project(":loft-domain"))
}
