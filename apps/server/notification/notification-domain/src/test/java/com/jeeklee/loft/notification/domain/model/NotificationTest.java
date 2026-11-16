package com.jeeklee.loft.notification.domain.model;

import static org.assertj.core.api.Assertions.*;

import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class NotificationTest {
    @Test
    void readIsImmutableAndIdempotent() {
        var now = Instant.parse("2026-11-12T00:00:00Z");
        var item = new Notification(
                new NotificationId(UUID.randomUUID().toString()),
                new UserId(UUID.randomUUID()),
                NotificationKind.STUDIO_APPROVED,
                null,
                new NotificationPayload.Studio("Music", 2, 1, null),
                "studio-notice:one",
                now,
                null);
        var read = item.markRead(now.plusSeconds(1));
        assertThat(item.readAt()).isNull();
        assertThat(read.markRead(now.plusSeconds(2))).isEqualTo(read);
    }

    @Test
    void kindAndPayloadMustMatch() {
        assertThatThrownBy(() -> new Notification(
                        new NotificationId(UUID.randomUUID().toString()),
                        new UserId(UUID.randomUUID()),
                        NotificationKind.FRIEND_REQUEST_RECEIVED,
                        new UserId(UUID.randomUUID()),
                        new NotificationPayload.Studio("Music", 2, 1, null),
                        "bad",
                        Instant.EPOCH,
                        null))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void friendPerformNeedsAnActorAndAPerformPayloadThatEndsWithoutForgettingWhere() {
        var payload = new NotificationPayload.Perform("studio-1", 3, 2, "item-1", true);
        assertThatThrownBy(() -> new Notification(
                        new NotificationId(UUID.randomUUID().toString()),
                        new UserId(UUID.randomUUID()),
                        NotificationKind.FRIEND_PERFORM_STARTED,
                        null,
                        payload,
                        "perform:item-1:x",
                        Instant.EPOCH,
                        null))
                .isInstanceOf(IllegalArgumentException.class);
        assertThat(payload.ended()).isEqualTo(new NotificationPayload.Perform("studio-1", 3, 2, "item-1", false));
        assertThatThrownBy(() -> new NotificationPayload.Perform("studio-1", 0, 2, "item-1", true))
                .isInstanceOf(IllegalArgumentException.class);
    }
}
