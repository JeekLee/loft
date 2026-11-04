plugins { id("loft.infra") }

dependencies {
    implementation(project(":shared-kernel"))
    implementation(project(":upload:upload-app"))
    implementation(project(":upload:upload-domain"))
    implementation(project(":setting:database"))
    // A deleted account's uploads go with it (CONTEXT_MAP: upload -> identity).
    implementation(project(":identity:identity-app"))
    // ID3v2 tags (title, artist, cover).
    implementation(libs.jaudiotagger)

    testImplementation(testFixtures(project(":upload:upload-app")))
}
