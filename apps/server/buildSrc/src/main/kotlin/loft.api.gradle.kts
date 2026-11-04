// Executable Spring Boot application: web/WebSocket entry points.
plugins {
    id("loft.java-conventions")
    id("org.springframework.boot")
}

springBoot {
    mainClass = "dev.jeeklee.loft.api.LoftApplication"
}
