plugins { id("loft.infra") }

dependencies {
    testImplementation(libs.luaj.jse)
    implementation(project(":shared:setting:redis"))
    testImplementation(libs.testcontainers)
    implementation(project(":shared:support:realtime"))
    implementation(project(":shared:support:event"))
    testImplementation(libs.spring.boot.starter.test)
    testImplementation(libs.spring.boot.starter.websocket)

    implementation(project(":shared:kernel"))
    implementation(project(":identity:identity-app"))
    implementation(project(":identity:identity-domain"))
    implementation(project(":shared:setting:database"))
    // ManifestAvatarCatalog parses the avatar manifest.
    implementation(libs.jackson.databind)
}

// M2a's avatar manifest is the only source of avatar option ids (ruling R8): the build copies the web's file onto
// this module's classpath instead of anyone listing ids by hand. The Docker build copies the same file into its
// context (apps/server/Dockerfile). A missing file fails the build here, not the server at startup.
val avatarManifest = rootProject.layout.projectDirectory.file("../web/public/assets/art/avatar/avatar-manifest.json")
tasks.processResources {
    inputs.file(avatarManifest).withPathSensitivity(PathSensitivity.RELATIVE).withPropertyName("avatarManifest")
    from(avatarManifest) { into("loft/avatar") }
}
