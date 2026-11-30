package com.jeeklee.loft.api.config;

import com.jeeklee.loft.shared.exception.AbstractException;
import com.jeeklee.loft.shared.support.security.spi.SecurityExceptionObserver;
import io.micrometer.core.instrument.MeterRegistry;
import java.time.Duration;
import org.aspectj.lang.ProceedingJoinPoint;
import org.aspectj.lang.annotation.Around;
import org.aspectj.lang.annotation.Aspect;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/** Fixed-label observations at the composition boundary, without exposing account/token data. */
@Configuration(proxyBeanMethods = false)
public class AuthObservationConfig {
    @Bean
    com.jeeklee.loft.shared.support.realtime.AuthCleanupObserver authCleanupObserver(AuthMetrics metrics) {
        return result -> metrics.cleanupRetry(AuthMetrics.CleanupRetryResult.valueOf(result.name()));
    }

    @Bean
    org.springframework.boot.web.servlet.FilterRegistrationBean<org.springframework.web.filter.OncePerRequestFilter>
            oauthObservations(AuthMetrics metrics) {
        var filter = new org.springframework.web.filter.OncePerRequestFilter() {
            @Override
            protected void doFilterInternal(
                    jakarta.servlet.http.HttpServletRequest request,
                    jakarta.servlet.http.HttpServletResponse response,
                    jakarta.servlet.FilterChain chain)
                    throws java.io.IOException, jakarta.servlet.ServletException {
                String path = new org.springframework.web.util.UrlPathHelper().getPathWithinApplication(request);
                boolean oauth = request.getMethod().equals("GET")
                        && (path.equals("/oauth2/authorization/google") || path.equals("/login/oauth2/code/google"));
                if (!oauth) {
                    chain.doFilter(request, response);
                    return;
                }
                long started = System.nanoTime();
                try {
                    chain.doFilter(request, response);
                } finally {
                    Object result = request.getAttribute("loft.oauthResult");
                    AuthMetrics.OauthResult outcome = AuthMetrics.OauthResult.OK;
                    if (result instanceof String label) {
                        try {
                            outcome = AuthMetrics.OauthResult.valueOf(label);
                        } catch (IllegalArgumentException ignored) {
                            outcome = AuthMetrics.OauthResult.MISSING;
                        }
                    } else if (response.getStatus() >= 500) outcome = AuthMetrics.OauthResult.DEPENDENCY_ERROR;
                    metrics.oauth(outcome, Duration.ofNanos(System.nanoTime() - started));
                }
            }
        };
        var registration = new org.springframework.boot.web.servlet.FilterRegistrationBean<
                org.springframework.web.filter.OncePerRequestFilter>(filter);
        registration.setOrder(-103);
        return registration;
    }

    @Bean
    AuthMetrics authMetrics(MeterRegistry registry) {
        return new AuthMetrics(registry);
    }

    @Bean
    AuthOperationObservations authOperationObservations(
            AuthMetrics metrics,
            org.springframework.beans.factory.ObjectProvider<
                            com.jeeklee.loft.shared.support.realtime.RealtimeConnections>
                    connections) {
        return new AuthOperationObservations(metrics, connections);
    }

    @Bean
    SecurityExceptionObserver authJwtFailures(AuthMetrics metrics) {
        return (request, exception) -> {
            String code = exception.errorCode().getCode();
            AuthMetrics.Kind kind = code.equals("SEC-907") || code.equals("SEC-908") || code.equals("SEC-909")
                    ? AuthMetrics.Kind.TEMP
                    : AuthMetrics.Kind.ACCESS;
            AuthMetrics.JwtResult result = switch (code) {
                case "SEC-901", "SEC-907" -> AuthMetrics.JwtResult.MISSING;
                case "SEC-902", "SEC-908" -> AuthMetrics.JwtResult.INVALID;
                case "SEC-903", "SEC-909" -> AuthMetrics.JwtResult.EXPIRED;
                default -> null;
            };
            if (result != null) {
                Object start = request.getAttribute("loft.jwtVerifyStarted");
                metrics.jwt(
                        kind,
                        result,
                        start instanceof Long time
                                ? Duration.ofNanos(Math.max(0, System.nanoTime() - time))
                                : Duration.ZERO);
            }
        };
    }

    @Aspect
    public static class AuthOperationObservations {
        private final AuthMetrics authMetrics;

        private final org.springframework.beans.factory.ObjectProvider<
                        com.jeeklee.loft.shared.support.realtime.RealtimeConnections>
                objectProvider;

        public AuthOperationObservations(
                AuthMetrics authMetrics,
                org.springframework.beans.factory.ObjectProvider<
                                com.jeeklee.loft.shared.support.realtime.RealtimeConnections>
                        connections) {
            this.authMetrics = authMetrics;
            this.objectProvider = connections;
        }

        @Around(
                "execution(public boolean com.jeeklee.loft.shared.support.realtime.RealtimeConnections.registerAuthenticated(..))")
        public Object socketRegistration(ProceedingJoinPoint call) throws Throwable {
            long start = System.nanoTime();
            var outcome = AuthMetrics.WsReconnectResult.DEPENDENCY_ERROR;
            try {
                Object registered = call.proceed();
                outcome = Boolean.TRUE.equals(registered)
                        ? AuthMetrics.WsReconnectResult.OK
                        : AuthMetrics.WsReconnectResult.REJECTED;
                return registered;
            } finally {
                authMetrics.wsReconnect(outcome, Duration.ofNanos(System.nanoTime() - start));
            }
        }

        @Around(
                "execution(public void com.jeeklee.loft.shared.support.realtime.RealtimeWebSocketHandler.afterConnectionClosed(..))")
        public Object socketClosed(ProceedingJoinPoint call) throws Throwable {
            var status = (org.springframework.web.socket.CloseStatus) call.getArgs()[1];
            authMetrics.wsClose(
                    switch (status.getCode()) {
                        case 4410 -> AuthMetrics.WsCloseResult.EXPIRED;
                        case 4401 ->
                            objectProvider.getObject().closeCause((org.springframework.web.socket.WebSocketSession)
                                                    call.getArgs()[0])
                                            == com.jeeklee.loft.shared.support.realtime.RealtimeConnections.CloseCause
                                                    .SUBJECT_REMOVED
                                    ? AuthMetrics.WsCloseResult.DELETED
                                    : AuthMetrics.WsCloseResult.LOGOUT;
                        case 4409 -> AuthMetrics.WsCloseResult.REPLACED;
                        case 1013 -> AuthMetrics.WsCloseResult.OVERLOAD;
                        default -> AuthMetrics.WsCloseResult.OTHER;
                    });
            return call.proceed();
        }

        @Around(
                "execution(public * com.jeeklee.loft.identity.application.service.TokenIssuance.*(..)) && !execution(public static * *(..))")
        public Object tokens(ProceedingJoinPoint call) throws Throwable {
            long started = System.nanoTime();
            String method = call.getSignature().getName();
            String code = "ok";
            Object result = null;
            try {
                result = call.proceed();
                return result;
            } catch (AbstractException failure) {
                code = failure.errorCode().toString().equals("REFRESH_VERSION_MISMATCH")
                        ? "version_mismatch"
                        : failure.errorCode().getCode();
                throw failure;
            } catch (RuntimeException failure) {
                code = "IDN-905";
                throw failure;
            } finally {
                Duration elapsed = Duration.ofNanos(System.nanoTime() - started);
                if (method.equals("refresh"))
                    authMetrics.refresh(
                            switch (code) {
                                case "ok" -> AuthMetrics.RefreshResult.OK;
                                case "version_mismatch" -> AuthMetrics.RefreshResult.VERSION_MISMATCH;
                                case "IDN-902" -> AuthMetrics.RefreshResult.EXPIRED;
                                case "IDN-903" -> AuthMetrics.RefreshResult.RACE;
                                case "IDN-904" -> AuthMetrics.RefreshResult.REUSED;
                                case "IDN-905" -> AuthMetrics.RefreshResult.DEPENDENCY_ERROR;
                                default -> AuthMetrics.RefreshResult.INVALID;
                            },
                            elapsed);
                else if (method.equals("logout"))
                    authMetrics.revoke(
                            switch (code) {
                                case "ok" -> AuthMetrics.RevokeResult.OK;
                                case "IDN-903" -> AuthMetrics.RevokeResult.RACE;
                                case "IDN-904" -> AuthMetrics.RevokeResult.REUSED;
                                case "IDN-905" -> AuthMetrics.RevokeResult.DEPENDENCY_ERROR;
                                default -> AuthMetrics.RevokeResult.INVALID;
                            },
                            elapsed);
                else if (method.equals("issue")
                        || method.equals("temporary")
                        || (method.equals("completeAvatar")
                                && Boolean.TRUE.equals(call.getArgs()[2])
                                && (!code.equals("ok")
                                        || (result != null
                                                && com.jeeklee.loft.identity.api.auth.AuthIssuanceOutcome.issued(
                                                        result))))) {
                    authMetrics.issue(
                            method.equals("temporary") ? AuthMetrics.Kind.TEMP : AuthMetrics.Kind.ACCESS,
                            code.equals("ok")
                                    ? AuthMetrics.IssueResult.OK
                                    : code.equals("IDN-905")
                                            ? AuthMetrics.IssueResult.DEPENDENCY_ERROR
                                            : AuthMetrics.IssueResult.INVALID,
                            elapsed);
                }
            }
        }
    }
}
