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
    "runnable:server",
)
