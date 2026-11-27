plugins { id("loft.app") }

dependencies {
    implementation(libs.spring.context)
    api(project(":shared:kernel"))
    implementation(project(":world:world-domain"))
}
