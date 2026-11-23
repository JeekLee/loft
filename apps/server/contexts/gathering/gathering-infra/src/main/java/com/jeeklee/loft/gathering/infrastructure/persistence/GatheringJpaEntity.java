package com.jeeklee.loft.gathering.infrastructure.persistence;

import com.jeeklee.loft.gathering.domain.model.gathering.CancelReason;
import com.jeeklee.loft.gathering.domain.model.gathering.GatheringKind;

import jakarta.persistence.*;
import java.time.Instant;
import java.util.UUID;
import org.jspecify.annotations.Nullable;

@Entity
@Table(name = "gathering")
class GatheringJpaEntity {
    @Id
    @Column(name = "id", nullable = false, length = 36)
    private String id;

    @Column(name = "venue_kind", nullable = false, length = 8)
    private String venueKind;

    @Column(name = "venue_key", nullable = false, length = 64)
    private String venueKey;

    @Column(name = "studio_id", nullable = true, length = 36)
    private @Nullable String studioId;

    @Column(name = "owner_id", nullable = true)
    private @Nullable UUID ownerId;

    @Column(name = "created_by", nullable = false)
    private UUID createdBy;

    @Enumerated(EnumType.STRING)
    @Column(name = "kind", nullable = false, length = 16)
    private GatheringKind kind;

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
    protected GatheringJpaEntity() {}

    GatheringJpaEntity(
            String id,
            String venueKind,
            String venueKey,
            @Nullable String studioId,
            @Nullable UUID ownerId,
            UUID createdBy,
            GatheringKind kind,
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
        this.venueKind = venueKind;
        this.venueKey = venueKey;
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

    String venueKind() {
        return venueKind;
    }

    String venueKey() {
        return venueKey;
    }

    @Nullable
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

    GatheringKind kind() {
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
