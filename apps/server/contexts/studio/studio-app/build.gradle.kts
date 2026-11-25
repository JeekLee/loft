plugins { id("loft.app") }

dependencies {
    api(project(":shared:kernel"))
    implementation(project(":studio:studio-domain"))
    implementation(libs.spring.context)
    implementation(libs.spring.tx)
    testImplementation("org.mockito:mockito-core")
}
