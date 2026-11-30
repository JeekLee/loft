package com.jeeklee.loft.identity.infrastructure.repository;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.jeeklee.loft.identity.application.enums.AuthErrorCode;
import com.jeeklee.loft.shared.exception.AbstractException;
import org.junit.jupiter.api.Test;
import org.springframework.data.redis.core.StringRedisTemplate;

class RedisRefreshFamiliesTest {
    @Test
    void dependencyFailureIsSanitizedAndUnavailable() {
        var template = mock(StringRedisTemplate.class);
        when(template.opsForValue()).thenThrow(new IllegalStateException("private infrastructure details"));
        var families = new RedisRefreshFamilies(template, new ObjectMapper());
        assertThatThrownBy(() -> families.find("family")).isInstanceOfSatisfying(AbstractException.class, e -> {
            assertThat(e.errorCode()).isEqualTo(AuthErrorCode.AUTH_UNAVAILABLE);
            assertThat(e.getCause()).isNull();
            assertThat(e.getMessage()).doesNotContain("private infrastructure details");
        });
    }
}
