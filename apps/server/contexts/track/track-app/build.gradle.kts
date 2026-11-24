plugins {
    id("loft.app")
    `java-test-fixtures`
}

dependencies {
    api(project(":shared:kernel"))
    api(project(":track:track-domain"))
    implementation(libs.spring.context)
    // @Transactional(propagation = ...) is part of the use cases' signatures: callers compiling against them need it.
    api(libs.spring.tx)
    testFixturesApi(project(":track:track-domain"))
    testFixturesImplementation(libs.spring.context)
    testFixturesImplementation(libs.jspecify)
}
