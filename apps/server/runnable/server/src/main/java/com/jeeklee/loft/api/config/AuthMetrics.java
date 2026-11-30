package com.jeeklee.loft.api.config;

import io.micrometer.core.instrument.MeterRegistry;
import java.time.Duration;
import java.util.Locale;
import java.util.concurrent.TimeUnit;

/** Dormant, constructor-created only: fixed enums are the entire public label vocabulary. */
public final class AuthMetrics {
    public enum Kind {
        ACCESS,
        TEMP,
        REFRESH
    }

    public enum RefreshResult {
        OK,
        RACE,
        REUSED,
        EXPIRED,
        INVALID,
        VERSION_MISMATCH,
        DEPENDENCY_ERROR
    }

    public enum IssueResult {
        OK,
        INVALID,
        DEPENDENCY_ERROR
    }

    public enum RevokeResult {
        OK,
        INVALID,
        REUSED,
        DEPENDENCY_ERROR
    }

    public enum OauthResult {
        OK,
        MISSING,
        BINDING,
        STATE,
        NONCE,
        PKCE,
        EXPIRED,
        DEPENDENCY_ERROR
    }

    public enum JwtResult {
        INVALID,
        EXPIRED,
        MISSING
    }

    public enum WsCloseResult {
        EXPIRED,
        LOGOUT,
        DELETED,
        REPLACED,
        OVERLOAD,
        OTHER
    }

    public enum WsReconnectResult {
        OK,
        REJECTED,
        DEPENDENCY_ERROR,
        TIMEOUT
    }

    public enum CleanupRetryResult {
        OK,
        FAILED,
        EXHAUSTED
    }

    private final MeterRegistry meterRegistry;

    public AuthMetrics(MeterRegistry meterRegistry) {
        this.meterRegistry = meterRegistry;
    }

    public void refresh(RefreshResult result, Duration elapsed) {
        meterRegistry.counter("auth_refresh_total", "result", label(result)).increment();
        meterRegistry
                .timer("auth_refresh_duration_seconds", "result", label(result))
                .record(elapsed.toNanos(), TimeUnit.NANOSECONDS);
    }

    public void issue(Kind kind, IssueResult result, Duration elapsed) {
        meterRegistry
                .counter("auth_issue_total", "kind", label(kind), "result", label(result))
                .increment();
        meterRegistry
                .timer("auth_issue_duration_seconds", "kind", label(kind), "result", label(result))
                .record(elapsed.toNanos(), TimeUnit.NANOSECONDS);
    }

    public void revoke(RevokeResult result, Duration elapsed) {
        meterRegistry.counter("auth_revoke_total", "result", label(result)).increment();
        meterRegistry
                .timer("auth_revoke_duration_seconds", "result", label(result))
                .record(elapsed.toNanos(), TimeUnit.NANOSECONDS);
    }

    public void oauth(OauthResult result, Duration elapsed) {
        meterRegistry
                .counter("auth_oauth_context_total", "result", label(result))
                .increment();
        meterRegistry
                .timer("auth_oauth_duration_seconds", "result", label(result))
                .record(elapsed.toNanos(), TimeUnit.NANOSECONDS);
    }

    public void jwt(Kind kind, JwtResult result, Duration elapsed) {
        meterRegistry
                .counter("auth_jwt_total", "kind", label(kind), "result", label(result))
                .increment();
        meterRegistry
                .timer("auth_jwt_verify_duration_seconds", "kind", label(kind), "result", label(result))
                .record(elapsed.toNanos(), TimeUnit.NANOSECONDS);
    }

    public void wsClose(WsCloseResult result) {
        meterRegistry.counter("auth_ws_close_total", "reason", label(result)).increment();
    }

    public void wsReconnect(WsReconnectResult result, Duration elapsed) {
        meterRegistry
                .counter("auth_ws_reconnect_total", "result", label(result))
                .increment();
        meterRegistry
                .timer("auth_ws_reauth_duration_seconds", "result", label(result))
                .record(elapsed.toNanos(), TimeUnit.NANOSECONDS);
    }

    public void cleanupRetry(CleanupRetryResult result) {
        meterRegistry
                .counter("auth_cleanup_retry_total", "result", label(result))
                .increment();
    }

    private static String label(Enum<?> value) {
        return value.name().toLowerCase(Locale.ROOT);
    }
}
