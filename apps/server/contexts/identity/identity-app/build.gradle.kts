plugins { id("loft.app") }

dependencies {
    api(project(":shared:kernel"))
    implementation(project(":identity:identity-domain"))
    implementation(libs.spring.context)
    implementation(libs.spring.tx)
}
