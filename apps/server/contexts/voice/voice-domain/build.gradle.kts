plugins { id("loft.domain") }

dependencies {
    // Records use @CheckReturnValue from the shared kernel.
    api(project(":shared-kernel"))
}
