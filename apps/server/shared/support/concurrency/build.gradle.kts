plugins {
    `java-library`
    id("loft.java-conventions")
}

dependencies {
    implementation(project(":shared:kernel"))
    implementation(project(":shared:setting:database"))
    implementation(libs.spring.boot.starter.aop)
    testImplementation(libs.spring.boot.starter.test)
    testImplementation(libs.testcontainers.postgresql)
}
