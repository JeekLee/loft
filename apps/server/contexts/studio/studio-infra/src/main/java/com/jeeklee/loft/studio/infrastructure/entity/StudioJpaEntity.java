package com.jeeklee.loft.studio.infrastructure.entity;

import com.jeeklee.loft.studio.domain.model.studio.DoorPlateColor;
import com.jeeklee.loft.studio.domain.model.studio.StudioDesign;
import com.jeeklee.loft.studio.domain.model.studio.StudioKind;
import com.jeeklee.loft.studio.domain.model.studio.StudioStatus;
import com.jeeklee.loft.studio.infrastructure.mapper.StudioEntityMapper;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import java.time.Instant;
import org.jspecify.annotations.Nullable;

/** Row of {@code loft.studio}. Converted to and from the domain {@code Studio} by {@link StudioEntityMapper}. */
@Entity
@Table(name = "studio")
public class StudioJpaEntity {

    @Id
    @Column(name = "id", length = 36)
    private String id;

    @Enumerated(EnumType.STRING)
    @Column(name = "kind", nullable = false, length = 16, updatable = false)
    private StudioKind kind;

    @Column(name = "floor", nullable = false, updatable = false)
    private int floor;

    @Column(name = "slot", nullable = false, updatable = false)
    private int slot;

    @Column(name = "name", nullable = false, length = 20)
    private String name;

    @Column(name = "intro", nullable = false, length = 200)
    private String intro;

    @Column(name = "owner_id", length = 36, updatable = false)
    private @Nullable String ownerId;

    @Column(name = "lock_hash", length = 72)
    private @Nullable String lockHash;

    @Column(name = "lock_version", nullable = false)
    private long lockVersion;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 16)
    private StudioStatus status;

    @Column(name = "allocated_at", nullable = false, updatable = false)
    private Instant allocatedAt;

    @Column(name = "ended_at")
    private @Nullable Instant endedAt;

    @Enumerated(EnumType.STRING)
    @Column(name = "plate_color", length = 16)
    private @Nullable DoorPlateColor plateColor;

    @Column(name = "door_intro", nullable = false, length = 80)
    private String doorIntro;

    @Column(name = "door_photo_key", length = 255)
    private @Nullable String doorPhotoKey;

    @Column(name = "door_photo_version", nullable = false)
    private long doorPhotoVersion;

    @Enumerated(EnumType.STRING)
    @Column(name = "design", nullable = false, length = 16)
    private StudioDesign design;

    public StudioDesign design() {
        return design;
    }

    /** Null for a studio never saved: Spring Data then persists instead of merging. */
    @Version
    @Column(name = "version", nullable = false)
    private @Nullable Long version;

    @SuppressWarnings("NullAway.Init") // JPA only
    protected StudioJpaEntity() {}

    @SuppressWarnings("TooManyParameters")
    public StudioJpaEntity(
            String id,
            StudioKind kind,
            int floor,
            int slot,
            String name,
            String intro,
            @Nullable String ownerId,
            @Nullable String lockHash,
            long lockVersion,
            StudioStatus status,
            Instant allocatedAt,
            @Nullable Instant endedAt,
            @Nullable Long version,
            @Nullable DoorPlateColor plateColor,
            String doorIntro,
            @Nullable String doorPhotoKey,
            long doorPhotoVersion,
            StudioDesign design) {
        this.design = design;
        this.id = id;
        this.kind = kind;
        this.floor = floor;
        this.slot = slot;
        this.name = name;
        this.intro = intro;
        this.ownerId = ownerId;
        this.lockHash = lockHash;
        this.lockVersion = lockVersion;
        this.status = status;
        this.allocatedAt = allocatedAt;
        this.endedAt = endedAt;
        this.version = version;
        this.plateColor = plateColor;
        this.doorIntro = doorIntro;
        this.doorPhotoKey = doorPhotoKey;
        this.doorPhotoVersion = doorPhotoVersion;
    }

    @Nullable
    public DoorPlateColor plateColor() {
        return plateColor;
    }

    public String doorIntro() {
        return doorIntro;
    }

    @Nullable
    public String doorPhotoKey() {
        return doorPhotoKey;
    }

    public long doorPhotoVersion() {
        return doorPhotoVersion;
    }

    public String id() {
        return id;
    }

    public StudioKind kind() {
        return kind;
    }

    public int floor() {
        return floor;
    }

    public int slot() {
        return slot;
    }

    public String name() {
        return name;
    }

    public String intro() {
        return intro;
    }

    @Nullable
    public String ownerId() {
        return ownerId;
    }

    @Nullable
    public String lockHash() {
        return lockHash;
    }

    public long lockVersion() {
        return lockVersion;
    }

    public StudioStatus status() {
        return status;
    }

    public Instant allocatedAt() {
        return allocatedAt;
    }

    @Nullable
    public Instant endedAt() {
        return endedAt;
    }

    @Nullable
    public Long version() {
        return version;
    }
}
