plugins {
    id("loft.app")
    `java-test-fixtures`
}

dependencies {
    api(project(":shared:kernel"))
    api(project(":upload:upload-domain"))
    implementation(libs.spring.context)
    // Writes run in TransactionTemplate blocks (the object store is called between the file checks and the commit).
    api(libs.spring.tx)

    // Tiny generated mp3s (CBR, VBR with a Xing/LAME tag, ID3v2 tags) for the tests here, in upload-infra and in
    // runnable:server. No binaries in the repo.
    testFixturesApi(project(":upload:upload-domain"))
    testFixturesImplementation(libs.jspecify)
}
