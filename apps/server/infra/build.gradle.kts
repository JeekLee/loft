plugins { id("loft.infra") }

dependencies {
    implementation(project(":shared-kernel"))
    implementation(project(":app"))
    implementation(project(":domain"))

    implementation(libs.spring.boot.starter.data.jpa)
    implementation(libs.flyway.core)
    runtimeOnly(libs.flyway.database.postgresql)
    runtimeOnly(libs.postgresql)
}
