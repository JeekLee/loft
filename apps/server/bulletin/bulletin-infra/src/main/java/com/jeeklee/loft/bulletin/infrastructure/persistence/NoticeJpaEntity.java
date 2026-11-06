package com.jeeklee.loft.bulletin.infrastructure.persistence;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import java.time.Instant;
import org.jspecify.annotations.Nullable;

@Entity
@Table(name = "bulletin_notice")
class NoticeJpaEntity {
    @Id
    @Column(length = 36)
    private String id;

    @Column(nullable = false, length = 60)
    private String title;

    @Column(nullable = false, length = 2000)
    private String body;

    @Column(nullable = false)
    private boolean pinned;

    @Column(name = "author_id", length = 36)
    private @Nullable String authorId;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    @Version
    @Column(nullable = false)
    private @Nullable Long version;

    @SuppressWarnings("NullAway.Init")
    protected NoticeJpaEntity() {}

    NoticeJpaEntity(
            String id,
            String title,
            String body,
            boolean pinned,
            @Nullable String authorId,
            Instant createdAt,
            Instant updatedAt,
            @Nullable Long version) {
        this.id = id;
        this.title = title;
        this.body = body;
        this.pinned = pinned;
        this.authorId = authorId;
        this.createdAt = createdAt;
        this.updatedAt = updatedAt;
        this.version = version;
    }

    String id() {
        return id;
    }

    String title() {
        return title;
    }

    String body() {
        return body;
    }

    boolean pinned() {
        return pinned;
    }

    @Nullable
    String authorId() {
        return authorId;
    }

    Instant createdAt() {
        return createdAt;
    }

    Instant updatedAt() {
        return updatedAt;
    }

    @Nullable
    Long version() {
        return version;
    }
}
