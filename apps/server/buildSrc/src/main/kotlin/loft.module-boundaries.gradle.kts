// Explicit exceptions and rule scope: docs/ARCHITECTURE_EXCEPTIONS.md (update together).
// Which loft modules a module may depend on (ADR-0011). Applied to every module by loft.java-conventions, checked
// when the build is configured, so a forbidden edge fails before anything compiles.
//
//   <bc>-domain -> shared:kernel
//   <bc>-app    -> shared:kernel, own domain
//   <bc>-infra  -> shared:kernel, own app/domain, shared:setting:*, shared:support:*, and allowed BC APIs (legacy apps retained)
//   <bc>-api    -> shared:kernel, own app; no production domain or infra; support inbound APIs
//   runnable:*  -> shared:kernel, shared:protocol, every <bc>-api, <bc>-app (the realtime adapter)
//   shared:setting:* -> shared:kernel, shared:setting:*
//   shared:support:* -> shared:kernel, shared:setting:* (only BC infra and runnable:server may use these)
//   other shared:* -> nothing
//
// studio-infra -> social-app (event friends and invitation delivery/redaction); social-infra -> studio-app.
// track-infra -> playback-app, identity-app; playback-infra -> track-app (the CONTEXT_MAP allow-list below is authoritative).
// Cross-BC calls go through a port in the caller's app, implemented in the caller's infra against callee api.internal; legacy app edges remain until migrated.

val API_DOMAIN_FREE_CONTEXTS = setOf("identity", "studio", "social", "notification", "moderation", "bulletin", "playback", "track", "voice", "world")

val bcModule = Regex(":([a-z]+):\\1-(domain|app|api|infra)")

/**
 * The "허용 의존 방향" table of docs/CONTEXT_MAP.md (also ArchUnit's allow-list). A missing file fails the build,
 * unless -Ploft.skipContextMapCheck=true says it is expected (the Docker build context has no docs/); then null and
 * cross-BC edges are not checked.
 */
fun contextMapAllowList(): Map<String, Set<String>>? {
    val file = rootProject.layout.projectDirectory.file("../../docs/CONTEXT_MAP.md").asFile
    if (!file.isFile) {
        if (providers.gradleProperty("loft.skipContextMapCheck").orNull == "true") {
            return null
        }
        throw GradleException(
            "$file not found: the cross-BC module check needs it (pass -Ploft.skipContextMapCheck=true only where " +
                "docs/ is deliberately absent, e.g. the Docker build)")
    }
    val lines = file.readLines()
    val start = lines.indexOf("## 허용 의존 방향")
    if (start < 0) {
        throw GradleException("'## 허용 의존 방향' section missing in $file")
    }
    val bc = Regex("`([a-z]+)`")
    val allowList = mutableMapOf<String, Set<String>>()
    for (line in lines.drop(start + 1)) {
        if (line.startsWith("## ")) break
        val cells = line.split("|")
        if (!line.startsWith("|") || cells.size < 3) continue
        val source = bc.matchEntire(cells[1].trim()) ?: continue
        allowList[source.groupValues[1]] = bc.findAll(cells[2]).map { it.groupValues[1] }.toSet()
    }
    return allowList
}

fun allowed(target: String, configuration: String, contextMap: Map<String, Set<String>>?): Boolean {
    val self = project.path
    if (target == self) return true // e.g. java-test-fixtures' own dependency on the main source set
    if (self == ":shared:support:event") return target in setOf(":shared:kernel", ":shared:setting:database")
    if (target == ":shared:support:event") return self == ":runnable:server" ||
        bcModule.matchEntire(self)?.groupValues?.get(2) in setOf("api", "infra")
    // Redis is narrower than the general setting/support rules.
    if (self == ":shared:setting:redis") return target == ":shared:kernel"
    if (target == ":shared:setting:redis")
        return self == ":runnable:server" || bcModule.matchEntire(self)?.groupValues?.get(2) == "infra"
    val me = bcModule.matchEntire(self)
    val other = bcModule.matchEntire(target)
    if (me != null) {
        val (bc, layer) = me.destructured
        if (target == ":shared:kernel") return true
        val sameBc = other != null && other.groupValues[1] == bc
        val otherLayer = other?.groupValues?.get(2)
        if (layer == "api" && bc in API_DOMAIN_FREE_CONTEXTS && otherLayer == "domain") {
            // Existing aggregate fixtures may use their own domain in tests only.
            return sameBc && (configuration == "testImplementation" ||
                (bc == "identity" && configuration in setOf("testFixturesApi", "testFixturesImplementation")))
        }
        // PR 11: preserve the typed AFTER_COMMIT listener until PR 12 migrates legacy deletion events.
        // No other API, configuration or foreign application edge is covered by this exception.
        if (self == ":voice:voice-api" && target == ":identity:identity-app" && configuration == "implementation")
            return contextMap == null || "identity" in contextMap[bc].orEmpty()
        return when (layer) {
            "domain" -> false
            "app" -> sameBc && otherLayer == "domain"
            "infra" -> (configuration == "testImplementation" && other != null && otherLayer == "domain" &&
                (contextMap == null || other.groupValues[1] in contextMap[bc].orEmpty())) || (sameBc && otherLayer in setOf("app", "domain")) ||
                target == ":shared:protocol" && bc == "world" || target.startsWith(":shared:setting:") || (target.startsWith(":shared:support:") && target != ":shared:support:security") ||
                (other != null && !sameBc && otherLayer in setOf("app", "api") &&
                    (contextMap == null || other.groupValues[1] in contextMap[bc].orEmpty()))
            // API modules never carry infra; runnable owns runtime assembly.
            "api" -> (target == ":shared:protocol" && bc in setOf("world", "playback", "social", "studio", "notification")) || target in setOf(":shared:support:security", ":shared:support:realtime") || sameBc && otherLayer in setOf("app", "domain")
            else -> false
        }
    }
    if (self.startsWith(":runnable:")) {
        // Realtime wiring regressions construct the real extracted host; production still uses runtimeOnly.
        if (self == ":runnable:server" && target in setOf(":world:world-infra", ":moderation:moderation-infra", ":playback:playback-infra", ":social:social-infra", ":studio:studio-infra", ":notification:notification-infra") && configuration == "testImplementation") return true
        return target == ":shared:kernel" || target == ":shared:protocol" ||
            (self == ":runnable:server" &&
                target in setOf(":shared:setting:storage", ":shared:support:concurrency", ":shared:support:security", ":shared:support:realtime")) ||
            (other != null && ((other.groupValues[2] == "infra" && configuration == "runtimeOnly") || other.groupValues[2] in setOf("api", "app") ||
                (self == ":runnable:server" && other.groupValues[1] in API_DOMAIN_FREE_CONTEXTS && other.groupValues[2] == "domain")))
    }
    if (self == ":shared:support:security" && target == ":shared:support:realtime") return true
    if (self == ":shared:support:realtime" && target == ":shared:protocol") return true
    if (self.startsWith(":shared:setting:") || self.startsWith(":shared:support:"))
        return target == ":shared:kernel" || target.startsWith(":shared:setting:")
    // shared:* (kernel also guarded by loft.shared-kernel): no loft module dependencies.
    return false
}

afterEvaluate {
    val contextMap = contextMapAllowList()
    configurations.forEach { configuration ->
        configuration.dependencies.withType<ProjectDependency>().forEach { dependency ->
            if (!allowed(dependency.path, configuration.name, contextMap)) {
                throw GradleException(
                    "${project.path} must not depend on ${dependency.path} ('${configuration.name}'); " +
                        "module dependency rules: buildSrc/src/main/kotlin/loft.module-boundaries.gradle.kts, ADR-0011")
            }
        }
    }
}
