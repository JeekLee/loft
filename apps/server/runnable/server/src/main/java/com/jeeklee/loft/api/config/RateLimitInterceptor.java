package com.jeeklee.loft.api.config;

import com.jeeklee.loft.shared.exception.CommonErrorCode;
import com.jeeklee.loft.shared.exception.ExceptionCreator;
import com.jeeklee.loft.shared.ratelimit.RateLimited;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.time.Duration;
import java.util.Optional;
import org.springframework.security.authentication.AuthenticationTrustResolver;
import org.springframework.security.authentication.AuthenticationTrustResolverImpl;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.method.HandlerMethod;
import org.springframework.web.servlet.HandlerInterceptor;

/**
 * Enforces {@link RateLimited} on controller methods (on the method or the {@code XxxApi} interface method it
 * implements) for the logged-in user (principal name = {@code UserId}). Over the limit it throws {@code COM-429}
 * with the wait, which {@code GlobalExceptionHandler} answers as {@code 429} + {@code Retry-After} in the common
 * error body. Runs after the security chain, so anonymous calls have already been answered with 401; a call without
 * a logged-in user is left alone.
 */
final class RateLimitInterceptor implements HandlerInterceptor {

    private final HttpRateLimiter limiter;
    private final AuthenticationTrustResolver trustResolver = new AuthenticationTrustResolverImpl();

    RateLimitInterceptor(HttpRateLimiter limiter) {
        this.limiter = limiter;
    }

    @Override
    public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler) {
        if (!(handler instanceof HandlerMethod method)) {
            return true;
        }
        RateLimited limit = method.getMethodAnnotation(RateLimited.class);
        if (limit == null) {
            return true;
        }
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        if (authentication == null || !authentication.isAuthenticated() || trustResolver.isAnonymous(authentication)) {
            return true;
        }
        Optional<Duration> wait = limiter.acquire(
                authentication.getName(), limit.key(), limit.permits(), Duration.ofSeconds(limit.windowSeconds()));
        if (wait.isPresent()) {
            throw ExceptionCreator.tooManyRequests(CommonErrorCode.TOO_MANY_REQUESTS, wait.get());
        }
        return true;
    }
}
