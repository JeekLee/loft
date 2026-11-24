package com.jeeklee.loft.bulletin.infrastructure.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import org.jspecify.annotations.Nullable;

@Entity
@Table(name = "bulletin_reader")
public class NoticeReaderJpaEntity {
    @Id
    @Column(name = "user_id", length = 36)
    private String userId;

    @Column(name = "last_seen_at")
    private @Nullable Instant lastSeenAt;

    @SuppressWarnings("NullAway.Init")
    protected NoticeReaderJpaEntity() {}

    public String userId() {
        return userId;
    }

    @Nullable
    public Instant lastSeenAt() {
        return lastSeenAt;
    }
}
