package com.jeeklee.loft.identity.infrastructure.repository;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

import com.jeeklee.loft.identity.application.enums.AuthErrorCode;
import com.jeeklee.loft.shared.exception.AbstractException;
import org.junit.jupiter.api.Test;
import org.springframework.data.redis.core.StringRedisTemplate;

class RedisOAuthContextsTest {
    @Test
    void boundedInputsDoNotReachRedis() {
        var redis = mock(StringRedisTemplate.class);
        var contexts = new RedisOAuthContexts(
                redis,
                org.springframework.http.converter.json.Jackson2ObjectMapperBuilder.json()
                        .build());
        assertThat(contexts.consume("raw state".repeat(10000), "b".repeat(64))).isEmpty();
        verifyNoInteractions(redis);
    }

    @Test
    void failuresAreSanitized() {
        var redis = mock(StringRedisTemplate.class);
        var contexts = new RedisOAuthContexts(
                redis,
                org.springframework.http.converter.json.Jackson2ObjectMapperBuilder.json()
                        .build());
        when(redis.execute(
                        any(org.springframework.data.redis.core.script.RedisScript.class),
                        anyList(),
                        any(Object[].class)))
                .thenThrow(new IllegalStateException("secret verifier"));
        assertThatThrownBy(() -> contexts.consume("a".repeat(64), "b".repeat(64)))
                .isInstanceOfSatisfying(AbstractException.class, e -> {
                    assertThat(e.errorCode()).isEqualTo(AuthErrorCode.AUTH_UNAVAILABLE);
                    assertThat(e.getCause()).isNull();
                    assertThat(e.getMessage()).doesNotContain("secret verifier");
                });
    }
}
