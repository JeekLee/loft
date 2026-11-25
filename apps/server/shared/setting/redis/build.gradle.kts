plugins { id("loft.setting") }
dependencies {
    api(project(":shared:kernel"))
    api(libs.spring.boot.starter.data.redis)
    testImplementation(libs.spring.boot.starter.test)
    testImplementation(libs.spring.boot.starter.actuator)
    testImplementation(libs.testcontainers)
}
