// Explicit exceptions and rule scope: docs/ARCHITECTURE_EXCEPTIONS.md (update together).
// Shared by loft.shared-kernel, loft.domain and loft.app: keep Spring Boot, web, data/JPA and Jackson off the classpath.
// Applied to resolvable configurations only, so the excludes never leak into consumers (e.g. api).
configurations.matching { it.isCanBeResolved }.configureEach {
    exclude(group = "org.springframework.boot")
    exclude(group = "org.springframework", module = "spring-web")
    exclude(group = "org.springframework", module = "spring-webmvc")
    exclude(group = "org.springframework", module = "spring-webflux")
    exclude(group = "org.springframework", module = "spring-websocket")
    exclude(group = "org.springframework.data")
    exclude(group = "jakarta.persistence")
    exclude(group = "org.hibernate.orm")
    exclude(group = "com.fasterxml.jackson.core")
    exclude(group = "com.fasterxml.jackson.datatype")
    exclude(group = "com.fasterxml.jackson.module")
    exclude(group = "com.fasterxml.jackson.dataformat")
}
