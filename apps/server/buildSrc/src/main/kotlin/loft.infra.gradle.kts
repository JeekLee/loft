import net.ltgt.gradle.errorprone.errorprone

// Infrastructure adapters: implements app ports (persistence, external services).
plugins {
    id("loft.java-conventions")
}

val libs = the<VersionCatalogsExtension>().named("libs")
dependencies {
    implementation(libs.findLibrary("querydsl-jpa").get())
    annotationProcessor(variantOf(libs.findLibrary("querydsl-apt").get()) { classifier("jakarta") })
    annotationProcessor(libs.findLibrary("jakarta-persistence-api").get())
}

tasks.withType<JavaCompile>().configureEach {
    // Q paths intentionally use nullable uninitialized nested paths; handwritten infra stays checked.
    options.errorprone.option("NullAway:TreatGeneratedAsUnannotated", "true")
}
