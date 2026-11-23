package com.jeeklee.loft.notification.domain.model;

import com.jeeklee.loft.notification.domain.model.common.UserId;
import com.jeeklee.loft.notification.domain.model.notification.Notification;
import com.jeeklee.loft.notification.domain.model.notification.NotificationId;
import com.jeeklee.loft.notification.domain.model.notification.NotificationKind;
import com.jeeklee.loft.notification.domain.model.notification.NotificationPayload;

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

    static final String M1 = "0190a000-0000-7000-8000-000000000001",
            M2 = "0190a000-0000-7000-8000-000000000002",
            M3 = "0190a000-0000-7000-8000-000000000003";

    static Notification message(@org.jspecify.annotations.Nullable UserId actor) {
        return new Notification(
                new NotificationId(UUID.randomUUID().toString()),
                new UserId(UUID.randomUUID()),
                NotificationKind.MESSAGE_RECEIVED,
                actor,
                new NotificationPayload.Message("conv-1", 1, "안녕", M1),
                "message:" + M1,
                Instant.parse("2026-11-16T10:00:00Z"),
                null);
    }

    @Test
    void aMessageItemNeedsItsSenderAndAMessagePayload() {
        assertThatThrownBy(() -> message(null)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new NotificationPayload.Message("conv-1", 0, "x", M1))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new Notification(
                        new NotificationId(UUID.randomUUID().toString()),
                        new UserId(UUID.randomUUID()),
                        NotificationKind.FRIEND_REQUEST_ACCEPTED,
                        new UserId(UUID.randomUUID()),
                        new NotificationPayload.Message("conv-1", 1, "x", M1),
                        "bad",
                        Instant.EPOCH,
                        null))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void aNewerMessageCollapsesIntoTheUnreadItemAndBumpsItToTheMessageTime() {
        var item = message(new UserId(UUID.randomUUID()));
        var at = Instant.parse("2026-11-16T10:03:00Z");
        var added = item.addMessage(M2, "conv-1", "두 번째", at);
        assertThat(added.id()).isEqualTo(item.id());
        assertThat(added.dedupeKey()).isEqualTo(item.dedupeKey());
        assertThat(added.payload()).isEqualTo(new NotificationPayload.Message("conv-1", 2, "두 번째", M2));
        assertThat(added.createdAt()).isEqualTo(at);
        assertThat(added.readAt()).isNull();
        assertThat(item.payload()).as("immutable").isEqualTo(new NotificationPayload.Message("conv-1", 1, "안녕", M1));
    }

    @Test
    void anOlderMessageStillCountsButNeverReplacesTheLatestPreviewOrTime() {
        var item = message(new UserId(UUID.randomUUID()))
                .addMessage(M3, "conv-1", "세 번째", Instant.parse("2026-11-16T10:05:00Z"));
        var late = item.addMessage(M2, "conv-1", "두 번째", Instant.parse("2026-11-16T10:03:00Z"));
        assertThat(late.payload()).isEqualTo(new NotificationPayload.Message("conv-1", 3, "세 번째", M3));
        assertThat(late.createdAt()).isEqualTo(Instant.parse("2026-11-16T10:05:00Z"));
    }

    @Test
    void onlyAnUnreadMessageItemCollapses() {
        var item = message(new UserId(UUID.randomUUID()));
        var read = item.markRead(Instant.parse("2026-11-16T11:00:00Z"));
        assertThatThrownBy(() -> read.addMessage(M2, "conv-1", "x", Instant.EPOCH))
                .isInstanceOf(IllegalStateException.class);
        var perform = new Notification(
                new NotificationId(UUID.randomUUID().toString()),
                new UserId(UUID.randomUUID()),
                NotificationKind.FRIEND_PERFORM_STARTED,
                new UserId(UUID.randomUUID()),
                new NotificationPayload.Perform("studio-1", 3, 2, "item-1", true),
                "perform:item-1:x",
                Instant.EPOCH,
                null);
        assertThatThrownBy(() -> perform.addMessage(M2, "conv-1", "x", Instant.EPOCH))
                .isInstanceOf(IllegalStateException.class);
    }
}
