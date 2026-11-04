plugins { id("loft.infra") }

dependencies {
    implementation(project(":loft-shared-kernel"))
    implementation(project(":loft-app"))
    implementation(project(":loft-domain"))

    implementation(libs.spring.boot.starter.data.jpa)
    implementation(libs.flyway.core)
    runtimeOnly(libs.flyway.database.postgresql)
    runtimeOnly(libs.postgresql)
}
