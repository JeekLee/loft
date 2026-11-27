plugins { id("loft.app") }

dependencies {
    testImplementation("org.mockito:mockito-core")
    api(project(":shared:kernel"))
    implementation(project(":identity:identity-domain"))
    implementation(libs.spring.context)
    implementation(libs.spring.tx)
}
