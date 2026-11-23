package com.jeeklee.loft.studio.infrastructure.persistence;

import com.jeeklee.loft.studio.domain.model.event.CancelReason;
import com.jeeklee.loft.studio.domain.model.event.StudioEventKind;
import jakarta.persistence.*;
import java.time.Instant;
import java.util.UUID;
import org.jspecify.annotations.Nullable;

@Entity
@Table(name = "studio_event")
class StudioEventJpaEntity {
    @Id
    @Column(name = "id", nullable = false, length = 36)
    private String id;

    @Column(name = "studio_id", nullable = false, length = 36)
    private String studioId;

    @Column(name = "owner_id", nullable = true)
    private @Nullable UUID ownerId;

    @Column(name = "created_by", nullable = false)
    private UUID createdBy;

    @Enumerated(EnumType.STRING)
    @Column(name = "kind", nullable = false, length = 16)
    private StudioEventKind kind;

    @Column(name = "title", nullable = false, length = 160)
    private String title;

    @Column(name = "description", nullable = false, length = 1200)
    private String description;

    @Column(name = "starts_at", nullable = false)
    private Instant startsAt;

    @Column(name = "ends_at", nullable = false)
    private Instant endsAt;

    @Column(name = "ended_early_at", nullable = true)
    private @Nullable Instant endedEarlyAt;

    @Column(name = "cancelled_at", nullable = true)
    private @Nullable Instant cancelledAt;

    @Enumerated(EnumType.STRING)
    @Column(name = "cancel_reason", nullable = true, length = 16)
    private @Nullable CancelReason cancelReason;

    @Column(name = "notify_friends", nullable = false)
    private boolean notifyFriends;

    @Column(name = "invited_count", nullable = false)
    private int invitedCount;

    @Column(name = "client_id", nullable = true)
    private @Nullable UUID clientId;

    @Column(name = "version", nullable = false)
    private int version;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    @SuppressWarnings("NullAway.Init")
    protected StudioEventJpaEntity() {}

    StudioEventJpaEntity(
            String id,
            String studioId,
            @Nullable UUID ownerId,
            UUID createdBy,
            StudioEventKind kind,
            String title,
            String description,
            Instant startsAt,
            Instant endsAt,
            @Nullable Instant endedEarlyAt,
            @Nullable Instant cancelledAt,
            @Nullable CancelReason cancelReason,
            boolean notifyFriends,
            int invitedCount,
            @Nullable UUID clientId,
            int version,
            Instant createdAt,
            Instant updatedAt) {
        this.id = id;
        this.studioId = studioId;
        this.ownerId = ownerId;
        this.createdBy = createdBy;
        this.kind = kind;
        this.title = title;
        this.description = description;
        this.startsAt = startsAt;
        this.endsAt = endsAt;
        this.endedEarlyAt = endedEarlyAt;
        this.cancelledAt = cancelledAt;
        this.cancelReason = cancelReason;
        this.notifyFriends = notifyFriends;
        this.invitedCount = invitedCount;
        this.clientId = clientId;
        this.version = version;
        this.createdAt = createdAt;
        this.updatedAt = updatedAt;
    }

    String id() {
        return id;
    }

    String studioId() {
        return studioId;
    }

    @Nullable
    UUID ownerId() {
        return ownerId;
    }

    UUID createdBy() {
        return createdBy;
    }

    StudioEventKind kind() {
        return kind;
    }

    String title() {
        return title;
    }

    String description() {
        return description;
    }

    Instant startsAt() {
        return startsAt;
    }

    Instant endsAt() {
        return endsAt;
    }

    @Nullable
    Instant endedEarlyAt() {
        return endedEarlyAt;
    }

    @Nullable
    Instant cancelledAt() {
        return cancelledAt;
    }

    @Nullable
    CancelReason cancelReason() {
        return cancelReason;
    }

    boolean notifyFriends() {
        return notifyFriends;
    }

    int invitedCount() {
        return invitedCount;
    }

    @Nullable
    UUID clientId() {
        return clientId;
    }

    int version() {
        return version;
    }

    Instant createdAt() {
        return createdAt;
    }

    Instant updatedAt() {
        return updatedAt;
    }
}
