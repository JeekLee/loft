plugins { id("loft.app") }

dependencies {
    api(project(":shared:kernel"))
    implementation(project(":voice:voice-domain"))
    implementation(libs.spring.context)
}
