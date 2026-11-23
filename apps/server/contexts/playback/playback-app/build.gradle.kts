plugins { id("loft.app") }

dependencies {
    api(project(":shared:kernel"))
    api(project(":playback:playback-domain"))
    implementation(libs.spring.context)
    // PlaybackEngine runs each channel change in its own transaction (TransactionTemplate, REQUIRES_NEW).
    implementation(libs.spring.tx)
}
