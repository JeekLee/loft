// A bounded context's web entry points (<bc>-api): controllers, security, OpenAPI. A library, not the Boot app:
// runnable:server assembles every <bc>-api into the executable jar.
plugins {
    `java-library`
    id("loft.java-conventions")
}

dependencies {
    implementation(project(":shared:support:security"))
}
