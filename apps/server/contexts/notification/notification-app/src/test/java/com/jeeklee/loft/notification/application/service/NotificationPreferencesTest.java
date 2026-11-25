package com.jeeklee.loft.notification.application.service;

import static org.assertj.core.api.Assertions.*;

import com.jeeklee.loft.notification.application.repository.NotificationPreferenceRepository;
import com.jeeklee.loft.shared.exception.AbstractException;
import java.time.*;
import java.util.*;
import org.junit.jupiter.api.Test;

class NotificationPreferencesTest {
    final Map<UUID, Boolean> stored = new HashMap<>();
    final Map<UUID, Instant> updated = new HashMap<>();
    final Clock clock = Clock.fixed(Instant.parse("2026-11-16T10:00:00Z"), ZoneOffset.UTC);
    final NotificationPreferences preferences = new NotificationPreferences(new NotificationPreferencesTransactions(
            new NotificationPreferenceRepository() {
                @Override
                public boolean friendPerform(UUID user) {
                    return stored.getOrDefault(user, true);
                }

                @Override
                public void setFriendPerform(UUID user, boolean on, Instant at) {
                    stored.put(user, on);
                    updated.put(user, at);
                }

                @Override
                public void delete(UUID user) {
                    stored.remove(user);
                }
            },
            clock));
    final UUID me = UUID.randomUUID();

    @Test
    void friendPerformDefaultsOnAndStoresChangesWithTheTime() {
        assertThat(preferences.get(me).friendPerform()).isTrue();
        assertThat(preferences.update(me, false).friendPerform()).isFalse();
        assertThat(stored).containsEntry(me, false);
        assertThat(updated).containsEntry(me, clock.instant());
        assertThat(preferences.get(me).friendPerform()).isFalse();
    }

    @Test
    void aMissingValueIsNtf003() {
        assertThatThrownBy(() -> preferences.update(me, null))
                .isInstanceOfSatisfying(
                        AbstractException.class,
                        e -> assertThat(e.errorCode().getCode()).isEqualTo("NTF-003"));
        assertThat(stored).isEmpty();
    }
}
