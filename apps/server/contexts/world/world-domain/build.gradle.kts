plugins { id("loft.domain") }

dependencies {
    // Domain types implement ErrorCode and use @CheckReturnValue from the shared kernel.
    api(project(":shared:kernel"))
}

// WalkConformanceTest reads the art track's walk vectors; declared as an input so a map change re-runs it.
val walkVectors = rootProject.layout.projectDirectory.dir("../../maps/conformance")
tasks.withType<Test>().configureEach {
    inputs.dir(walkVectors).withPathSensitivity(PathSensitivity.RELATIVE).withPropertyName("walkVectors")
}
