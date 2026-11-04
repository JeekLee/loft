package dev.jeeklee.loft.api;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;

@SpringBootApplication(scanBasePackages = "dev.jeeklee.loft")
public class LoftApplication {

    public static void main(String[] args) {
        SpringApplication.run(LoftApplication.class, args);
    }
}
