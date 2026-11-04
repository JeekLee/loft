// Executable Spring Boot application (runnable:server): composition root, global config, realtime adapter.
plugins {
    id("loft.java-conventions")
    id("org.springframework.boot")
}

springBoot {
    mainClass = "dev.jeeklee.loft.api.LoftApplication"
}
