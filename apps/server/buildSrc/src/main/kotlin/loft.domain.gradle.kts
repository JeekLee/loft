// Pure domain: JDK, Lombok, spring-context (@Service on domain services) and shared-kernel only.
plugins {
    `java-library`
    id("loft.java-conventions")
    id("loft.layer-exclusions")
}
