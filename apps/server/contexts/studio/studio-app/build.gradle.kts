plugins { id("loft.app") }

dependencies {
    testImplementation(libs.spring.boot.starter.test)
    implementation(libs.slf4j.api)
    api(project(":shared:kernel"))
    implementation(project(":studio:studio-domain"))
    implementation(libs.spring.context)
    implementation(libs.spring.tx)
    testImplementation("org.mockito:mockito-core")
}
