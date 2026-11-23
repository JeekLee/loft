plugins {
    `java-library`
    id("loft.java-conventions")
}

dependencies {
    implementation(project(":shared:kernel"))
    implementation(project(":shared:setting:database"))
    implementation(libs.spring.boot.starter.web)
    implementation(libs.spring.boot.starter.actuator)
    implementation(libs.springdoc.openapi.starter.webmvc.ui)
    implementation(libs.oci.sdk.objectstorage)
    runtimeOnly(libs.oci.sdk.httpclient.jersey3)
    testImplementation(libs.spring.boot.starter.test)
}
