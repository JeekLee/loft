plugins { id("loft.infra") }

dependencies {
    implementation(project(":shared:support:event"))
    implementation(project(":social:social-api"))
    implementation(project(":shared:support:realtime"))
    implementation(project(":shared:protocol"))
    implementation(libs.spring.boot.starter.websocket)
    testImplementation(libs.spring.boot.starter.test)
    implementation(libs.slf4j.api)
    implementation(libs.spring.boot.autoconfigure)
    implementation(libs.micrometer.core)
    // Real domain fixtures in connector tests only (ADR-0049).
    testImplementation(project(":studio:studio-domain"))
    // Real domain fixtures in connector tests only (ADR-0049).
    testImplementation(project(":identity:identity-domain"))
    implementation(project(":shared:kernel"))
    implementation(project(":world:world-app"))
    implementation(project(":world:world-domain"))
    // ParticipantProfiles reads names and tags through identity's application layer (CONTEXT_MAP: world -> identity).
    implementation(project(":identity:identity-api"))
    testImplementation(project(":identity:identity-app"))
    // The studio directory, studio events and password checks come from studio's application layer
    // (CONTEXT_MAP: world -> studio, M4 S5).
    implementation(project(":studio:studio-api"))
    testImplementation(project(":studio:studio-app"))
    testImplementation(project(":social:social-app"))
    implementation(libs.spring.context)
    // @TransactionalEventListener for the studio events (AFTER_COMMIT).
    implementation(libs.spring.tx)
    implementation(libs.jackson.databind)
}

// The server reads the same Tiled maps the web draws (ruling R8): maps/*.tmj from the repository root become the
// classpath resources maps/<name>.tmj. The Docker build copies maps/*.tmj into its context (apps/server/Dockerfile).
val repoRoot = rootProject.layout.projectDirectory.dir("../..")
tasks.processResources {
    inputs.dir(repoRoot.dir("maps")).withPathSensitivity(PathSensitivity.RELATIVE).withPropertyName("maps")
    from(repoRoot.dir("maps")) {
        include("*.tmj")
        into("maps")
    }
}

// Tests compare the loaded maps with the art track's conformance vectors (maps/conformance/*.walk.json).
tasks.withType<Test>().configureEach {
    val conformance = repoRoot.dir("maps/conformance")
    inputs.dir(conformance).withPathSensitivity(PathSensitivity.RELATIVE).withPropertyName("walkVectors")
    systemProperty("loft.walkVectors", conformance.asFile.absolutePath)
}
