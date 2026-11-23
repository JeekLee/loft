plugins { id("loft.domain") }

dependencies {
    // Domain types implement ErrorCode and use @CheckReturnValue from the shared kernel.
    api(project(":shared:kernel"))
}

// The web and domain tests consume the same R18 extraction vectors; processTestResources tracks changes.
sourceSets["test"].resources.srcDir(rootProject.file("../../test/conformance"))
