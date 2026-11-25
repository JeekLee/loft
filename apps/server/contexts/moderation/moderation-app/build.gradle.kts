plugins { id("loft.app") }

dependencies {
    api(project(":shared:kernel"))
    implementation(project(":moderation:moderation-domain"))
    implementation(libs.spring.context)
    // @Transactional(propagation = ...) is part of the use cases' signatures: callers compiling against them need it.
    api(libs.spring.tx)
}
