import net.ltgt.gradle.errorprone.CheckSeverity
import net.ltgt.gradle.errorprone.errorprone

plugins {
    java
    id("io.spring.dependency-management")
    id("com.diffplug.spotless")
    id("net.ltgt.errorprone")
    id("loft.module-boundaries")
}

group = "com.jeeklee.loft"
version = "0.0.1-SNAPSHOT"

// Module directories drop the loft- prefix (:runnable:server, :identity:identity-app, ...); jars keep it so they stay unambiguous
// (e.g. loft-server-0.0.1-SNAPSHOT.jar, BOOT-INF/lib/loft-identity-app-0.0.1-SNAPSHOT.jar).
base {
    archivesName = "loft-${project.name}"
}

val libs = the<VersionCatalogsExtension>().named("libs")
fun lib(alias: String) = libs.findLibrary(alias).get()

java {
    toolchain {
        languageVersion = JavaLanguageVersion.of(21)
    }
}

repositories {
    mavenCentral()
}

// The Boot BOM pins kotlin-stdlib to 1.9.25, older than the LiveKit SDK and okhttp were compiled against (review V4
// I1). Its kotlin.version property comes from libs.versions.toml "kotlin" instead. A project property, not a
// bomProperty on this import, so the Spring Boot plugin's own import of the BOM (runnable:server) honours it too.
extra["kotlin.version"] = libs.findVersion("kotlin").get().requiredVersion

// Imported as a BOM (not a platform dependency) so loft.layer-exclusions can exclude
// org.springframework.boot without losing version alignment.
dependencyManagement {
    imports {
        mavenBom(lib("spring-boot-bom").get().toString())
    }
}

dependencies {
    compileOnly(lib("lombok"))
    annotationProcessor(lib("lombok"))
    testCompileOnly(lib("lombok"))
    testAnnotationProcessor(lib("lombok"))

    implementation(lib("jspecify"))

    errorprone(lib("errorprone-core"))
    errorprone(lib("nullaway"))

    testImplementation(lib("junit-jupiter"))
    testImplementation(lib("assertj-core"))
    testRuntimeOnly(lib("junit-platform-launcher"))
}

tasks.withType<JavaCompile>().configureEach {
    options.encoding = "UTF-8"
    options.compilerArgs.add("-parameters")
    options.errorprone {
        // Error Prone 2.52.0 crashes on Lombok's synthetic record null-check message literals.
        // This formatting suggestion cannot inspect those source-less literals; NullAway remains ERROR.
        check("StringConcatToTextBlock", CheckSeverity.OFF)
        check("NullAway", CheckSeverity.ERROR)
        // Immutable domain records carry @CheckReturnValue (shared-kernel): dropping the new instance a state change
        // returns must stay a compile error, so the severity is pinned instead of relying on Error Prone's default.
        check("CheckReturnValue", CheckSeverity.ERROR)
        // Package defaults are enforced by PACKAGES_ARE_NULL_MARKED (ADR-0050).
        option("NullAway:OnlyNullMarked", "true")
        // Generated protobuf classes (com.jeeklee.loft.protocol.v1) carry no nullness annotations;
        // treat them as unannotated instead of trusting their returns as @NonNull-checked code.
        option("NullAway:UnannotatedSubPackages", "com.jeeklee.loft.protocol")
        // Tests use mocks and partially-built fixtures; NullAway guards production code only.
        if (name.contains("Test")) {
            check("NullAway", CheckSeverity.OFF)
        }
    }
}

spotless {
    java {
        palantirJavaFormat(libs.findVersion("palantir-java-format").get().requiredVersion)
        removeUnusedImports()
        trimTrailingWhitespace()
        endWithNewline()
    }
}

tasks.withType<Test>().configureEach {
    useJUnitPlatform()
}

tasks.named<Test>("test") {
    useJUnitPlatform {
        excludeTags("integration")
    }
}

val integrationTest = tasks.register<Test>("integrationTest") {
    description = "Runs tests tagged 'integration' (needs Docker)."
    group = LifecycleBasePlugin.VERIFICATION_GROUP
    val testSourceSet = sourceSets["test"]
    testClassesDirs = testSourceSet.output.classesDirs
    classpath = testSourceSet.runtimeClasspath
    useJUnitPlatform {
        includeTags("integration")
    }
    // A module may have unit tests but no integration tests yet.
    failOnNoDiscoveredTests = false
    shouldRunAfter(tasks.named("test"))
}

// `build`/`check` run unit tests only. Integration tests (Docker, ~5 min) run on demand and in the merge gate:
// `./gradlew build integrationTest`.
