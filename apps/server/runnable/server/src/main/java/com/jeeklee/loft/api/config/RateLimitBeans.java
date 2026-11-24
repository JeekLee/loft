package com.jeeklee.loft.api.config;

@org.springframework.context.annotation.Configuration(proxyBeanMethods = false)
class RateLimitBeans {
    @org.springframework.context.annotation.Bean
    HttpRateLimiter httpRateLimiter(java.time.Clock clock) {
        return new HttpRateLimiter(clock, RateLimitConfig.MAX_TRACKED_KEYS);
    }

    @org.springframework.context.annotation.Bean
    RateLimitInterceptor rateLimitInterceptor(HttpRateLimiter limiter) {
        return new RateLimitInterceptor(limiter);
    }
}
