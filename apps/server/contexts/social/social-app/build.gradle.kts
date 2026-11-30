plugins { id("loft.app") }

dependencies {
    testImplementation(libs.spring.boot.starter.test)
    implementation(libs.slf4j.api)
    api(project(":shared:kernel"))
    implementation(project(":social:social-domain"))
    testImplementation("org.mockito:mockito-core")
    implementation(libs.spring.context)
    // @Transactional(propagation = ...) is part of the use cases' signatures: callers compiling against them need it.
    api(libs.spring.tx)
}
