package com.jeeklee.loft.api.config;

import java.time.Clock;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

/**
 * Registers the {@link com.jeeklee.loft.shared.ratelimit.RateLimited} interceptor for {@code /api/**} (ruling R11).
 * One in-memory limiter for the single server instance (ADR-0002); budgets reset on restart.
 */
@Configuration(proxyBeanMethods = false)
public class RateLimitConfig implements WebMvcConfigurer {

    /** At most this many (user, budget) windows are held; far above 50 users times a handful of budgets. */
    static final int MAX_TRACKED_KEYS = 10_000;

    private final HttpRateLimiter limiter;
    private final RateLimitInterceptor interceptor;

    public RateLimitConfig(Clock clock) {
        this.limiter = new HttpRateLimiter(clock, MAX_TRACKED_KEYS);
        this.interceptor = new RateLimitInterceptor(limiter);
    }

    /**
     * Forgets every user's budgets. For tests only: the integration test harness calls it after each test
     * ({@code DatabaseCleaner}), so calls of one test never count against the next (KI-024).
     */
    public void resetBudgets() {
        limiter.clear();
    }

    @Override
    public void addInterceptors(InterceptorRegistry registry) {
        registry.addInterceptor(interceptor).addPathPatterns("/api/**");
    }
}
