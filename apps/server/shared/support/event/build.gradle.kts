plugins {
    `java-library`
    `java-test-fixtures`
    id("loft.java-conventions")
}

dependencies {
    implementation(project(":shared:kernel"))
    implementation(project(":shared:setting:database"))
    api(libs.jackson.databind)
    implementation(libs.spring.boot.starter.actuator)
    testImplementation(libs.spring.boot.starter.test)
    testImplementation(libs.testcontainers.postgresql)
    testFixturesApi(libs.jackson.databind)
    testFixturesImplementation(libs.jspecify)
}
