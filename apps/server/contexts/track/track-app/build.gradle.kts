plugins {
    id("loft.app")
    `java-test-fixtures`
}

dependencies {
    testImplementation(libs.spring.boot.starter.test)
    implementation(libs.slf4j.api)
    // Boundary tests mock existing use cases to prove parsing precedes invocation.
    testImplementation("org.mockito:mockito-core")
    api(project(":shared:kernel"))
    implementation(project(":track:track-domain"))
    implementation(libs.spring.context)
    // @Transactional(propagation = ...) is part of the use cases' signatures: callers compiling against them need it.
    api(libs.spring.tx)
    testFixturesApi(project(":track:track-domain"))
    testFixturesImplementation(libs.spring.context)
    testFixturesImplementation(libs.jspecify)
}
