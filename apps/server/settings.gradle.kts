rootProject.name = "loft-server"

include(
    "shared:kernel",
    "shared:setting:storage",
    "shared:setting:redis",
    "shared:support:concurrency",
    "shared:support:security",
    "shared:support:event",
    "shared:support:realtime",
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
    "bulletin:bulletin-domain",
    "bulletin:bulletin-app",
    "bulletin:bulletin-infra",
    "bulletin:bulletin-api",
    "track:track-domain",
    "track:track-app",
    "track:track-infra",
    "track:track-api",
    "social:social-domain",
    "social:social-app",
    "social:social-infra",
    "social:social-api",
    "notification:notification-domain",
    "notification:notification-app",
    "notification:notification-api",
    "notification:notification-infra",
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
