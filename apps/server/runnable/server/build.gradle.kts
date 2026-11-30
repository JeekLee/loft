import java.util.zip.ZipFile
import java.util.zip.ZipInputStream
import org.springframework.boot.gradle.tasks.bundling.BootJar

plugins {
    id("loft.boot")
}

dependencies {
    testImplementation(project(":studio:studio-infra"))
    testImplementation(project(":notification:notification-infra"))
    testImplementation(project(":social:social-infra"))
    implementation(project(":identity:identity-domain"))
    implementation(project(":studio:studio-domain"))
    // ADR-0049: explicit realtime domain dependencies, no longer exported by app modules.
    implementation(project(":playback:playback-domain"))
    implementation(project(":world:world-domain"))
    implementation(project(":voice:voice-domain"))
    // Track test fixtures and integration test seeds use track aggregates.
    testImplementation(project(":track:track-domain"))
    implementation(project(":shared:support:concurrency"))
    implementation(project(":shared:support:security"))
    implementation(project(":shared:support:event"))
    testImplementation(testFixtures(project(":shared:support:event")))
    implementation(project(":shared:support:realtime"))
    implementation(project(":shared:kernel"))
    implementation(project(":shared:setting:storage"))
    implementation(project(":shared:setting:redis"))
    // Runnable alone assembles every BC infrastructure adapter at runtime.
    runtimeOnly(project(":identity:identity-infra"))
    runtimeOnly(project(":studio:studio-infra"))
    runtimeOnly(project(":social:social-infra"))
    runtimeOnly(project(":notification:notification-infra"))
    runtimeOnly(project(":moderation:moderation-infra"))
    runtimeOnly(project(":bulletin:bulletin-infra"))
    runtimeOnly(project(":playback:playback-infra"))
    runtimeOnly(project(":track:track-infra"))
    runtimeOnly(project(":voice:voice-infra"))
    runtimeOnly(project(":world:world-infra"))
    // Real host lifecycle/mailbox wiring regressions only; production depends on the app facade.
    testImplementation(project(":world:world-infra"))
    testImplementation(project(":playback:playback-infra"))
    testImplementation(project(":moderation:moderation-infra"))

    implementation(project(":identity:identity-api"))
    // Remaining world profile/delete bridges still consume identity app events; login policy lives in identity API.
    implementation(project(":identity:identity-app"))
    // The world actor (W2); the realtime adapter (W5) drives it. Also puts world classes under ArchUnit.
    implementation(project(":world:world-app"))
    // Realtime composition root wires studio's announcement audience to the world's published audience.
    implementation(project(":studio:studio-app"))
    // World entry points; its infra is assembled explicitly above.
    implementation(project(":world:world-api"))
    // Studios and allocation (M4)
    implementation(project(":studio:studio-api"))
    // Reports and the admin report list
    implementation(project(":moderation:moderation-api"))
    // The realtime adapter adds world location to report contexts (M3 V5).
    implementation(project(":moderation:moderation-app"))
    // Voice (M3): POST /api/voice/token
    implementation(project(":voice:voice-api"))
    // Cross-context deletion delivery regression constructs the voice application boundary.
    testImplementation(project(":voice:voice-app"))
    // Playback (M5): queues, the hall playlist and the timeline
    implementation(project(":playback:playback-api"))
    // The realtime adapter (api.realtime) publishes PlaybackState and answers RequestPlayback over playback-app (M5 P6).
    implementation(project(":playback:playback-app"))
    implementation(project(":bulletin:bulletin-api"))
    implementation(project(":track:track-api"))
    implementation(project(":social:social-api"))
    implementation(project(":social:social-app"))
    implementation(project(":notification:notification-api"))
    implementation(project(":notification:notification-app"))
    // ADR-0049: api.realtime composition adapters explicitly use these BC internals.
    implementation(project(":social:social-domain"))
    implementation(project(":notification:notification-domain"))
    implementation(project(":moderation:moderation-domain"))
    // Domain fixtures and persistence regressions in runnable tests.
    testImplementation(project(":bulletin:bulletin-domain"))
    // Generated loft.v1 classes for the realtime adapter.
    implementation(project(":shared:protocol"))

    // Boot, actuator and the integration test harness (Testcontainers PostgreSQL).
    implementation(libs.spring.boot.starter.web)
    implementation(libs.spring.boot.starter.validation)
    implementation(libs.spring.boot.starter.actuator)
    implementation(libs.spring.boot.starter.aop)
    implementation(libs.spring.boot.starter.websocket)
    implementation(libs.spring.boot.starter.security)
    implementation(libs.spring.boot.starter.oauth2.client)
    // HTTP sessions stored in PostgreSQL (schema from Flyway V3, never auto-initialized).
    // OpenAPI description of the REST API (dev profile only); the web's TS types are generated from it.
    implementation(libs.springdoc.openapi.starter.webmvc.ui)
    testImplementation(testFixtures(project(":identity:identity-api")))
    // Bulletin persistence regressions exercise the real application ports.
    testImplementation(project(":bulletin:bulletin-app"))
    // Upload ITs seed rows and race uploads through track-app's service, with generated mp3s (no binaries).
    testImplementation(project(":track:track-app"))
    testImplementation(testFixtures(project(":track:track-app")))
    testImplementation(libs.spring.boot.starter.test)
    testImplementation(libs.spring.security.test)
    testImplementation(libs.spring.boot.testcontainers)
    testImplementation(libs.testcontainers.postgresql)
    // VoiceLiveKitIT: a real LiveKit server (GenericContainer) and its RoomService through the SDK.
    testImplementation(libs.testcontainers)
    testImplementation(libs.livekit.server)
    // SessionWipeMigrationIT runs the real migrations step by step on a scratch database.
    testImplementation(libs.flyway.core)

    // Architecture rules (ArchUnit) and the JPA annotations their violation fixtures use.
    testImplementation(libs.archunit)
    testImplementation(libs.jakarta.persistence.api)
    testCompileOnly(libs.spring.data.jpa)
    // Negative ArchUnit fixtures only; QueryDSL remains absent from production API/app classpaths.
    testImplementation(libs.querydsl.jpa)
}

// ArchitectureTest checks its hardcoded BC allow-list against docs/CONTEXT_MAP.md.
// Declared as an input so editing the table re-runs the tests instead of reusing a cached result.
val contextMap = rootProject.layout.projectDirectory.file("../../docs/CONTEXT_MAP.md")
// OpenApiDevIT compares the served API description with this committed file (the web generates its TS types
// from it). An input too, so editing the file re-runs the check.
val openApiSpec = layout.projectDirectory.file("openapi/loft-api.json")
// R45 rollback compatibility boots the pre-fix YAML with the retained compose probe environment.
val prodCompose = rootProject.layout.projectDirectory.file("../../infra/compose.prod.yml")
tasks.withType<Test>().configureEach {
    // Include package-only descriptors even when javac emits no package-info.class (ADR-0050).
    inputs.files(rootProject.fileTree(rootProject.projectDir.resolve("../..")) {
        include("**/src/main/java/com/jeeklee/loft/**/*.java")
        exclude("**/build/**", "**/node_modules/**", "**/.gradle/**", "**/com/jeeklee/loft/protocol/**")
    }).withPathSensitivity(PathSensitivity.RELATIVE).withPropertyName("productionJavaSources")
    inputs.file(contextMap).withPathSensitivity(PathSensitivity.RELATIVE).withPropertyName("contextMap")
    systemProperty("loft.contextMap", contextMap.asFile.absolutePath)
    inputs.file(openApiSpec).withPathSensitivity(PathSensitivity.RELATIVE).withPropertyName("openApiSpec")
    systemProperty("loft.openapiSpec", openApiSpec.asFile.absolutePath)
    inputs.file(prodCompose).withPathSensitivity(PathSensitivity.RELATIVE).withPropertyName("prodCompose")
    systemProperty("loft.prodCompose", prodCompose.asFile.absolutePath)
}

// Rewrites openapi/loft-api.json from the running app (dev profile, Testcontainers PostgreSQL; needs Docker, no
// manually started server). Then: corepack pnpm --filter @loft/web gen:api
tasks.register<Test>("openApiSpec") {
    description = "Writes the dev profile's /v3/api-docs to openapi/loft-api.json (needs Docker)."
    group = "documentation"
    val testSourceSet = sourceSets["test"]
    testClassesDirs = testSourceSet.output.classesDirs
    classpath = testSourceSet.runtimeClasspath
    useJUnitPlatform { includeTags("integration") }
    filter { includeTestsMatching("com.jeeklee.loft.api.openapi.OpenApiDevIT") }
    systemProperty("loft.openapi.write", "true")
    outputs.upToDateWhen { false }
}

// The avatar manifest (ruling R8) must reach the runnable jar: identity-infra copies it onto its classpath and the
// boot jar nests identity-infra under BOOT-INF/lib. Part of `check`, so `./gradlew build` fails if it goes missing.
val verifyBootJarAvatarManifest = tasks.register("verifyBootJarAvatarManifest") {
    description = "Checks that the boot jar contains loft/avatar/avatar-manifest.json (inside identity-infra)."
    group = "verification"
    val bootJar = tasks.named<BootJar>("bootJar")
    val jar = bootJar.flatMap { it.archiveFile }
    inputs.file(jar)
    doLast {
        val manifest = "loft/avatar/avatar-manifest.json"
        ZipFile(jar.get().asFile).use { boot ->
            val infra = boot.entries().asSequence().firstOrNull {
                it.name.startsWith("BOOT-INF/lib/") && it.name.contains("identity-infra") && it.name.endsWith(".jar")
            } ?: throw GradleException("identity-infra is not in the boot jar")
            ZipInputStream(boot.getInputStream(infra)).use { nested ->
                val found = generateSequence { nested.nextEntry }.any { it.name == manifest }
                if (!found) {
                    throw GradleException("$manifest missing from ${infra.name} in the boot jar")
                }
            }
        }
    }
}
tasks.named("check") { dependsOn(verifyBootJarAvatarManifest) }

// Full integration runs retain many Boot/JPA contexts; the additional notification BC exceeds Gradle's 512m default.
tasks.named<Test>("integrationTest") {
    maxHeapSize = "1g"
}
