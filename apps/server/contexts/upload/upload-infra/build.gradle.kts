plugins { id("loft.infra") }

dependencies {
    implementation(project(":shared:kernel"))
    implementation(project(":upload:upload-app"))
    implementation(project(":upload:upload-domain"))
    implementation(project(":shared:setting:database"))
    // A deleted account's uploads go with it (CONTEXT_MAP: upload -> identity).
    implementation(project(":identity:identity-app"))
    // ID3v2 tags (title, artist, cover).
    implementation(libs.jaudiotagger)
    // OCI Object Storage (loft.storage.kind=oci, production): objects and read PARs, instance principal.
    implementation(libs.spring.boot.starter.actuator)
    implementation(libs.oci.sdk.objectstorage)
    runtimeOnly(libs.oci.sdk.httpclient.jersey3)

    testImplementation(testFixtures(project(":upload:upload-app")))
    // StorageConfigTest (ApplicationContextRunner).
    testImplementation(libs.spring.boot.starter.test)
}
