package com.jeeklee.archfixture.applayout.example.application.service;

@org.springframework.context.annotation.Configuration
public class FactoryConfig {
    @org.springframework.context.annotation.Bean
    FactoryBean factoryBean() {
        return new FactoryBean();
    }
}
