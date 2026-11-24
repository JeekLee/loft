plugins { id("loft.app") }

dependencies {
    api(project(":shared:kernel"))
    api(project(":voice:voice-domain"))
    implementation(libs.spring.context)
}
