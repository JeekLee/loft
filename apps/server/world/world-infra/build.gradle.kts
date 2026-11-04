plugins { id("loft.infra") }

dependencies {
    implementation(project(":shared-kernel"))
    implementation(project(":world:world-app"))
    implementation(project(":world:world-domain"))
    // ParticipantProfiles reads names and tags through identity's application layer (CONTEXT_MAP: world -> identity).
    implementation(project(":identity:identity-app"))
    implementation(libs.spring.context)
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
