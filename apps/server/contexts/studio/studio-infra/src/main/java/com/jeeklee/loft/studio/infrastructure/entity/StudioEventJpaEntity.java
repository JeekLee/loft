package com.jeeklee.loft.studio.infrastructure.entity;

import com.jeeklee.loft.studio.domain.model.event.CancelReason;
import com.jeeklee.loft.studio.domain.model.event.StudioEventKind;
import jakarta.persistence.*;
import java.time.Instant;
import java.util.UUID;
import org.jspecify.annotations.Nullable;

@Entity
@Table(name = "studio_event")
public class StudioEventJpaEntity {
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

    public StudioEventJpaEntity(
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

    public String id() {
        return id;
    }

    public String studioId() {
        return studioId;
    }

    @Nullable
    public UUID ownerId() {
        return ownerId;
    }

    public UUID createdBy() {
        return createdBy;
    }

    public StudioEventKind kind() {
        return kind;
    }

    public String title() {
        return title;
    }

    public String description() {
        return description;
    }

    public Instant startsAt() {
        return startsAt;
    }

    public Instant endsAt() {
        return endsAt;
    }

    @Nullable
    public Instant endedEarlyAt() {
        return endedEarlyAt;
    }

    @Nullable
    public Instant cancelledAt() {
        return cancelledAt;
    }

    @Nullable
    public CancelReason cancelReason() {
        return cancelReason;
    }

    public boolean notifyFriends() {
        return notifyFriends;
    }

    public int invitedCount() {
        return invitedCount;
    }

    @Nullable
    public UUID clientId() {
        return clientId;
    }

    public int version() {
        return version;
    }

    public Instant createdAt() {
        return createdAt;
    }

    public Instant updatedAt() {
        return updatedAt;
    }
}
