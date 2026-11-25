plugins { id("loft.app") }

dependencies {
    // Boundary tests mock existing use cases to prove parsing precedes invocation.
    testImplementation("org.mockito:mockito-core")
    api(project(":shared:kernel"))
    implementation(project(":playback:playback-domain"))
    implementation(libs.spring.context)
    // PlaybackChannelTransactions declares each channel change's REQUIRES_NEW boundary.
    implementation(libs.spring.tx)
}
