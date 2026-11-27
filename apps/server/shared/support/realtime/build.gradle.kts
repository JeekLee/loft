plugins {
    `java-library`
    id("loft.java-conventions")
}
dependencies {
    implementation(project(":shared:kernel"))
    api(project(":shared:protocol"))
    api(libs.spring.boot.starter.websocket)
    testImplementation(libs.spring.boot.starter.test)
}
