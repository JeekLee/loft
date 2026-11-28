plugins { id("loft.bc-api") }

dependencies {
    testImplementation(libs.spring.boot.starter.test)
    testImplementation(project(":world:world-domain"))
    implementation(project(":shared:support:realtime"))
    implementation(project(":shared:protocol"))
    implementation(libs.spring.boot.starter.websocket)
    implementation(libs.spring.tx)
    implementation(project(":shared:support:event"))
    implementation(project(":world:world-app"))
}
