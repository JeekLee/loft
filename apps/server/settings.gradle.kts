rootProject.name = "loft-server"

include(
    "shared-kernel",
    "setting:database",
    "protocol",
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

// Folders: bounded contexts under contexts/, shared modules under shared/, the boot app under runnable/.
// Project paths (":studio:studio-app", ":shared-kernel") stay independent of the folders.
val folders = mapOf("shared-kernel" to "shared/kernel", "protocol" to "shared/protocol", "setting" to "shared/setting", "runnable" to "runnable")
fun relocate(project: ProjectDescriptor, dir: File) {
    project.projectDir = dir
    project.children.forEach { relocate(it, dir.resolve(it.name)) }
}
rootProject.children.forEach { relocate(it, settingsDir.resolve(folders[it.name] ?: "contexts/${it.name}")) }
