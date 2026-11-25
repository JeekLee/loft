package com.jeeklee.archfixture.apilayout.studio.api.controller;

@org.springframework.boot.context.properties.ConfigurationProperties("fixture")
public record WrongProperties(String value) {}
