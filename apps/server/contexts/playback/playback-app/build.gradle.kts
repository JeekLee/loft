plugins { id("loft.app") }

dependencies {
    api(project(":shared:kernel"))
    api(project(":playback:playback-domain"))
    implementation(libs.spring.context)
    // PlaybackChannelTransactions declares each channel change's REQUIRES_NEW boundary.
    implementation(libs.spring.tx)
}
