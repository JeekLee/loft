plugins { id("loft.domain") }

dependencies {
    // Domain types throw shared exceptions and implement ErrorCode in their public API.
    api(project(":loft-shared-kernel"))
}
