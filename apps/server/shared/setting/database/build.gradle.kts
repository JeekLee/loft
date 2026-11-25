plugins { id("loft.setting") }

// JPA + Flyway for every <bc>-infra module, and every Flyway migration (src/main/resources/db/migration, one global
// version order across BCs).
dependencies {
    api(project(":shared:kernel"))
    api(libs.spring.boot.starter.data.jpa)
    api(libs.flyway.core)
    runtimeOnly(libs.flyway.database.postgresql)
    runtimeOnly(libs.postgresql)
}
