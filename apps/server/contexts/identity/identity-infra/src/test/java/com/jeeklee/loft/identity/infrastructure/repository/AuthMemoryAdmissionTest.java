package com.jeeklee.loft.identity.infrastructure.repository;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

import com.jeeklee.loft.shared.exception.AbstractException;
import java.util.Properties;
import org.junit.jupiter.api.Test;
import org.springframework.data.redis.core.RedisCallback;
import org.springframework.data.redis.core.StringRedisTemplate;

class AuthMemoryAdmissionTest {
    @Test
    void admitsBelowThresholdAndRejectsAtThresholdWithoutExposingRedisFailure() {
        var redis = mock(StringRedisTemplate.class);
        var info = new Properties();
        info.setProperty("maxmemory", "10000");
        info.setProperty("used_memory", "8499");
        when(redis.execute(any(RedisCallback.class))).thenReturn(info);
        var admission = new AuthMemoryAdmission(redis);
        assertThatCode(admission::requireCapacity).doesNotThrowAnyException();
        info.setProperty("used_memory", "8500");
        assertUnavailable(admission);
        info.setProperty("maxmemory", "0");
        assertUnavailable(admission);
        when(redis.execute(any(RedisCallback.class))).thenReturn(null);
        assertUnavailable(admission);
        when(redis.execute(any(RedisCallback.class))).thenThrow(new IllegalStateException("private diagnostic"));
        assertUnavailable(admission);
    }

    private static void assertUnavailable(AuthMemoryAdmission admission) {
        assertThatThrownBy(admission::requireCapacity).isInstanceOfSatisfying(AbstractException.class, failure -> {
            assertThat(failure.errorCode().getCode()).isEqualTo("IDN-905");
            assertThat(failure.getCause()).isNull();
            assertThat(failure.toString()).doesNotContain("private diagnostic");
        });
    }
}
