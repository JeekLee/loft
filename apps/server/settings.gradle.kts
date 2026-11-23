rootProject.name = "loft-server"

include(
    "shared:kernel",
    "shared:setting:database",
    "shared:protocol",
    "identity:identity-domain",
    "identity:identity-app",
    "identity:identity-api",
    "identity:identity-infra",
    "world:world-domain",
    "world:world-app",
    "world:world-infra",
    "world:world-api",
    "studio:studio-domain",
    "studio:studio-app",
    "studio:studio-infra",
    "studio:studio-api",
    "moderation:moderation-domain",
    "moderation:moderation-app",
    "moderation:moderation-infra",
    "moderation:moderation-api",
    "voice:voice-domain",
    "voice:voice-app",
    "voice:voice-infra",
    "voice:voice-api",
    "playback:playback-domain",
    "playback:playback-app",
    "playback:playback-infra",
    "playback:playback-api",
    "upload:upload-domain",
    "upload:upload-app",
    "upload:upload-infra",
    "upload:upload-api",
    "bulletin:bulletin-domain",
    "bulletin:bulletin-app",
    "bulletin:bulletin-infra",
    "bulletin:bulletin-api",
    "library:library-domain",
    "library:library-app",
    "library:library-infra",
    "library:library-api",
    "social:social-domain",
    "social:social-app",
    "social:social-infra",
    "social:social-api",
    "notification:notification-domain",
    "notification:notification-app",
    "notification:notification-api",
    "notification:notification-infra",
    "message:message-domain",
    "message:message-app",
    "message:message-api",
    "message:message-infra",
    "gathering:gathering-domain",
    "gathering:gathering-app",
    "gathering:gathering-infra",
    "gathering:gathering-api",
    "runnable:server",
)

// Bounded contexts live under contexts/ while their project paths stay short (":studio:studio-app"). shared/ and
// runnable/ use Gradle's default folders.
fun relocate(project: ProjectDescriptor, dir: File) {
    project.projectDir = dir
    project.children.forEach { relocate(it, dir.resolve(it.name)) }
}
rootProject.children
    .filter { it.name !in setOf("shared", "runnable") }
    .forEach { relocate(it, settingsDir.resolve("contexts/${it.name}")) }
