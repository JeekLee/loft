plugins { id("loft.app") }

dependencies {
    api(project(":shared:kernel"))
    api(project(":studio:studio-domain"))
    implementation(libs.spring.context)
    implementation(libs.spring.tx)
    testImplementation("org.mockito:mockito-core")
}
