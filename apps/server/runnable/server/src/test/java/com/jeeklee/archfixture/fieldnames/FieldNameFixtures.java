package com.jeeklee.archfixture.fieldnames;

import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Duration;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.Executor;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.stereotype.Component;
import org.springframework.stereotype.Service;

public final class FieldNameFixtures {
    public static class AccountService {}

    public static class Status {}

    public static class URLParser {}

    @Component
    @Retention(RetentionPolicy.RUNTIME)
    public @interface CustomBean {}

    @Service
    @RequiredArgsConstructor
    public static class Correct {
        private final AccountService accountService;
        private final URLParser URLParser;
        private final Executor executor;
        private final Clock clock;
        private final List<AccountService> accountServices;
        private final Set<Status> statusList;
        private final Collection<URLParser> URLParsers;
        private final ObjectProvider<AccountService> accountServiceProvider;
        private final ObjectProvider<Status> statusProvider;
    }

    @CustomBean
    @RequiredArgsConstructor
    public static class Wrong {
        private final AccountService accounts;
        private final URLParser parser;
        private final Executor io;
        private final Clock time;
        private final List<AccountService> services;
        private final Set<Status> statuses;
        private final Collection<URLParser> parsers;
        private final ObjectProvider<AccountService> provider;
        private final Optional<AccountService> optional;
    }

    @Configuration
    @RequiredArgsConstructor
    public static class WrongConfig {
        private final AccountService service;
    }

    @Component
    @RequiredArgsConstructor
    public static class ValuesAndMultiplicity {
        private final String bucket;
        private final Duration retention;
        private final Path directory;
        private final int capacity;
        private final Boolean enabled;

        @Value("#{null}")
        private final AccountService configuredValue;

        @Qualifier("studioEventClock")
        private final Clock studioEventClock;

        private final Clock systemClock;
        private final List<AccountService> inboundAccountServices;
        private final List<AccountService> outboundAccountServices;
    }

    @Component
    @RequiredArgsConstructor
    public static class WrongMultiplicity {
        private final Clock first;
        private final Clock second;
    }

    @Component
    @RequiredArgsConstructor
    public static class StaticAndMutable {
        private static final AccountService GLOBAL = new AccountService();
        private AccountService cache;
        private final AccountService cachedAccounts = new AccountService();
        private final List<AccountService> recentAccounts = List.of();
        private final Clock lastCheck = Clock.systemUTC();
        private final Clock clock;
    }

    @RequiredArgsConstructor
    public static class NonBean {
        private final AccountService accounts;
    }

    @RequiredArgsConstructor
    public static class Product {
        private final AccountService accounts;
    }

    @Configuration
    public static class Factory {
        @Bean
        Product product(AccountService accountService) {
            return new Product(accountService);
        }
    }
}
