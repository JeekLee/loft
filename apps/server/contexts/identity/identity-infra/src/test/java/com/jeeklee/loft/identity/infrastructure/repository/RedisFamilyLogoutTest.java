package com.jeeklee.loft.identity.infrastructure.repository;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.jeeklee.loft.identity.application.enums.AuthErrorCode;
import com.jeeklee.loft.shared.exception.AbstractException;
import org.junit.jupiter.api.Test;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.RedisScript;

class RedisFamilyLogoutTest {
    @Test
    void uncertainRedisDeletionIsUnavailableAndNeverSuccess() {
        var redis = mock(StringRedisTemplate.class);
        when(redis.execute(any(RedisScript.class), anyList(), any(Object[].class)))
                .thenThrow(new IllegalStateException("private token detail"));
        var families = new RedisRefreshFamilies(redis, new ObjectMapper());
        assertThatThrownBy(() -> families.revokeBearer("family", 0, "digest"))
                .isInstanceOfSatisfying(AbstractException.class, e -> {
                    assertThat(e.errorCode()).isEqualTo(AuthErrorCode.AUTH_UNAVAILABLE);
                    assertThat(e.getCause()).isNull();
                    assertThat(e.getMessage()).doesNotContain("private token detail");
                });
    }
}
