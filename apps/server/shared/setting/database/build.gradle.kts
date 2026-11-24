plugins { id("loft.setting") }

// JPA + Flyway for every <bc>-infra module, and every Flyway migration (src/main/resources/db/migration, one global
// version order across BCs).
dependencies {
    api(project(":shared:kernel"))
    implementation(libs.spring.boot.starter.aop)
    testImplementation(libs.spring.boot.starter.test)
    testImplementation(libs.testcontainers.postgresql)
    api(libs.spring.boot.starter.data.jpa)
    api(libs.flyway.core)
    runtimeOnly(libs.flyway.database.postgresql)
    runtimeOnly(libs.postgresql)
}
