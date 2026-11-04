// Shared kernel: cross-BC primitives only (error model, id/value base types). JDK, Lombok and JSpecify only:
// no Spring at all, no Jakarta, no Jackson. Depends on no other loft module.
plugins {
    id("loft.java-conventions")
    `java-library`
    id("loft.layer-exclusions")
}

// Stricter than the layer exclusions: not even spring-context or jakarta.* (resolvable configurations
// only, so nothing leaks into consumers).
configurations.matching { it.isCanBeResolved }.configureEach {
    exclude(group = "org.springframework")
    exclude(group = "jakarta.annotation")
    exclude(group = "jakarta.validation")
    exclude(group = "jakarta.servlet")
}

// The shared kernel must never depend on another loft module (layer modules depend on it, not the reverse).
afterEvaluate {
    configurations.forEach { configuration ->
        configuration.dependencies.withType<ProjectDependency>().forEach { dependency ->
            throw GradleException(
                "shared-kernel must not depend on other modules, found ${dependency.name} in '${configuration.name}'")
        }
    }
}
