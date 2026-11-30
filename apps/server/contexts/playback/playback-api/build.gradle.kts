plugins { id("loft.bc-api") }

dependencies {
    testImplementation(libs.spring.boot.starter.test)
    testImplementation(project(":playback:playback-domain"))
    implementation(project(":shared:support:realtime"))
    implementation(project(":shared:protocol"))
    implementation(project(":shared:support:event"))
    implementation(libs.spring.boot.starter.websocket)

    // playback-app exports playback-domain and shared-kernel (api scope).
    implementation(project(":playback:playback-app"))

    implementation(libs.spring.boot.starter.web)
    implementation(libs.spring.boot.starter.validation)
    // OpenAPI annotations on the REST interfaces (springdoc itself is switched on in runnable:server, dev only).
    implementation(libs.springdoc.openapi.starter.webmvc.ui)
}
