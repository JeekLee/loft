plugins {
    `java-library`
    id("loft.java-conventions")
}

dependencies {
    api("org.springframework.security:spring-security-oauth2-jose")
    implementation(project(":shared:kernel"))
    implementation(project(":shared:support:realtime"))
    implementation(libs.spring.session.core)
    api(libs.spring.boot.starter.security)
    implementation(libs.spring.boot.starter.web)
    implementation(libs.spring.boot.starter.aop)
    implementation(libs.springdoc.openapi.starter.webmvc.ui)
    testImplementation(libs.spring.boot.starter.test)
}
