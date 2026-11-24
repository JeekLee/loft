package com.jeeklee.loft.playback.infrastructure.entity;

import com.jeeklee.loft.playback.domain.model.channel.ItemId;
import com.jeeklee.loft.playback.domain.model.channel.QueuePolicy;
import com.jeeklee.loft.playback.domain.model.channel.Timeline;
import com.jeeklee.loft.playback.domain.model.channel.Timeline.Cursor;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.util.UUID;
import org.jspecify.annotations.Nullable;

/** Row of {@code loft.playback_channel} (Flyway V8, renumbered at merge). */
@Entity
@Table(name = "playback_channel")
public class PlaybackChannelJpaEntity {

    @Column(name = "playlist_cursor_item_id")
    private @Nullable UUID playlistCursorItemId;

    @Column(name = "playlist_cursor_position")
    private @Nullable Long playlistCursorPosition;

    @Nullable
    public Cursor playlistCursor() {
        UUID id = playlistCursorItemId;
        Long position = playlistCursorPosition;
        return id == null || position == null ? null : new Timeline.Cursor(ItemId.of(id), position);
    }

    public void changePlaylistCursor(@Nullable Cursor value) {
        playlistCursorItemId = value == null ? null : value.itemId().uuid();
        playlistCursorPosition = value == null ? null : value.position();
    }

    @Id
    @Column(name = "channel_id", nullable = false, updatable = false, length = 48)
    private String channelId;

    @Column(name = "listener_delay_ms", nullable = false)
    private int listenerDelayMs;

    @Enumerated(EnumType.STRING)
    @Column(name = "queue_policy", nullable = false)
    private QueuePolicy queuePolicy = QueuePolicy.ANYONE;

    public QueuePolicy queuePolicy() {
        return queuePolicy;
    }

    public void changeQueuePolicy(QueuePolicy policy) {
        queuePolicy = policy;
    }

    @SuppressWarnings("NullAway.Init") // JPA only
    protected PlaybackChannelJpaEntity() {}

    public String channelId() {
        return channelId;
    }

    public int listenerDelayMs() {
        return listenerDelayMs;
    }

    public void changeListenerDelayMs(int value) {
        listenerDelayMs = value;
    }
}
