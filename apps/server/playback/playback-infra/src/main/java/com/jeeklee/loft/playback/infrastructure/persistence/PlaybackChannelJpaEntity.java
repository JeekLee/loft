package com.jeeklee.loft.playback.infrastructure.persistence;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

/** Row of {@code loft.playback_channel} (Flyway V902, renumbered at merge). */
@Entity
@Table(name = "playback_channel")
class PlaybackChannelJpaEntity {

    @Id
    @Column(name = "channel_id", nullable = false, updatable = false, length = 48)
    private String channelId;

    @Column(name = "listener_delay_ms", nullable = false)
    private int listenerDelayMs;

    @SuppressWarnings("NullAway.Init") // JPA only
    protected PlaybackChannelJpaEntity() {}

    String channelId() {
        return channelId;
    }

    int listenerDelayMs() {
        return listenerDelayMs;
    }

    void changeListenerDelayMs(int value) {
        listenerDelayMs = value;
    }
}
