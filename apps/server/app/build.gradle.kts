plugins { id("loft.app") }

dependencies {
    api(project(":shared-kernel"))
    implementation(project(":domain"))
}
