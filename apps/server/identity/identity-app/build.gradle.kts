plugins { id("loft.app") }

dependencies {
    api(project(":shared-kernel"))
    api(project(":identity:identity-domain"))
    implementation(libs.spring.context)
    implementation(libs.spring.tx)
}
