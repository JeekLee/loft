// Build logic lives in buildSrc convention plugins (loft.java-conventions, loft.shared-kernel, loft.setting, loft.domain,
// loft.app, loft.infra, loft.bc-api, loft.boot). Versions live only in gradle/libs.versions.toml.


val verifyProjectDependencyCycles = tasks.register("verifyProjectDependencyCycles") {
    group = "verification"
    description = "Rejects project SCCs across all configurations, including runtime and tests."
    doLast {
        val graph = allprojects.associate { it.path to mutableSetOf<String>() }
        allprojects.forEach { source ->
            source.configurations.forEach { configuration ->
                configuration.dependencies.withType<ProjectDependency>().forEach { dependency ->
                    // java-test-fixtures adds an own-main dependency and an own-fixtures consumer.
                    val selfFixture = source.path == dependency.path &&
                        (configuration.name == "testFixturesApi" ||
                            dependency.requestedCapabilities.any { it.name.endsWith("-test-fixtures") })
                    if (!selfFixture) graph.getValue(source.path).add(dependency.path)
                }
            }
        }
        var next = 0
        val indices = mutableMapOf<String, Int>()
        val low = mutableMapOf<String, Int>()
        val stack = mutableListOf<String>()
        val active = mutableSetOf<String>()
        val cycles = mutableListOf<List<String>>()
        fun visit(node: String) {
            indices[node] = next
            low[node] = next++
            stack.add(node)
            active.add(node)
            graph.getValue(node).sorted().forEach { target ->
                if (target !in indices) {
                    visit(target)
                    low[node] = minOf(low.getValue(node), low.getValue(target))
                } else if (target in active) {
                    low[node] = minOf(low.getValue(node), indices.getValue(target))
                }
            }
            if (low.getValue(node) == indices.getValue(node)) {
                val component = mutableListOf<String>()
                do {
                    val member = stack.removeAt(stack.lastIndex)
                    active.remove(member)
                    component.add(member)
                } while (member != node)
                if (component.size > 1 || node in graph.getValue(node)) cycles.add(component.sorted())
            }
        }
        graph.keys.sorted().forEach { if (it !in indices) visit(it) }
        if (cycles.isNotEmpty()) throw GradleException("Project dependency SCCs: " + cycles.joinToString())
    }
}
gradle.projectsEvaluated {
    allprojects.forEach { project ->
        project.tasks.matching { it.name == "check" }.configureEach {
            dependsOn(verifyProjectDependencyCycles)
        }
    }
}
