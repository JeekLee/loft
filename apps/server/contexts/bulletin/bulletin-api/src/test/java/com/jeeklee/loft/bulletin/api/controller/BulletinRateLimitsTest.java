package com.jeeklee.loft.bulletin.api.controller;

import static org.assertj.core.api.Assertions.*;

import com.jeeklee.loft.bulletin.api.api.AdminNoticeApi;
import com.jeeklee.loft.bulletin.api.api.NoticeApi;
import com.jeeklee.loft.shared.ratelimit.RateLimited;
import org.junit.jupiter.api.Test;

class BulletinRateLimitsTest {
    @Test
    void memberLimitsAreDeclaredOnApiMethods() {
        for (var method : NoticeApi.class.getDeclaredMethods()) {
            var limit = method.getAnnotation(RateLimited.class);
            assertThat(limit).isNotNull();
            assertThat(limit.windowSeconds()).isEqualTo(60);
            assertThat(limit.permits()).isEqualTo(method.getName().equals("listNotices") ? 60 : 30);
        }
    }

    @Test
    void adminWritesShareOneBudget() {
        for (var method : AdminNoticeApi.class.getDeclaredMethods()) {
            if (method.getName().equals("listAdminNotices")) continue;
            var limit = method.getAnnotation(RateLimited.class);
            assertThat(limit).isNotNull();
            assertThat(limit.key()).isEqualTo("bulletin-admin-write");
            assertThat(limit.permits()).isEqualTo(30);
            assertThat(limit.windowSeconds()).isEqualTo(60);
        }
    }
}
