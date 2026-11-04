// Application layer: domain, shared-kernel, spring-context, spring-tx and Lombok only. No web, JPA or data.
plugins {
    `java-library`
    id("loft.java-conventions")
    id("loft.layer-exclusions")
}
