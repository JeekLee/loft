plugins { id("loft.domain") }

dependencies {
    // Domain types implement ErrorCode and use @CheckReturnValue from the shared kernel.
    api(project(":shared:kernel"))
}
