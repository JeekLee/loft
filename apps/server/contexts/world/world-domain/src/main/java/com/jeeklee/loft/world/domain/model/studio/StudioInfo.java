package com.jeeklee.loft.world.domain.model.studio;

import com.jeeklee.loft.shared.annotation.CheckReturnValue;
import com.jeeklee.loft.world.domain.model.common.ParticipantId;
import com.jeeklee.loft.world.domain.model.floor.FloorId;
import lombok.NonNull;
import org.jspecify.annotations.Nullable;

/**
 * A studio as the world shows it (the world's own view; world-domain does not know the studio BC). {@code floor} and
 * {@code slot} place its door: on floor 1 the hall door {@code public-studio:slot}, above it the floor template door
 * {@code studio:slot}. {@code owner} is null for public studios.
 */
@CheckReturnValue
public record StudioInfo(
        @NonNull String studioId,
        @NonNull String name,
        @Nullable ParticipantId owner,
        boolean locked,
        @NonNull FloorId floor,
        int slot,
        @NonNull StudioKind kind,
        @NonNull String plateColor,
        @NonNull String intro,
        long photoVersion,
        @NonNull String design,
        long announcementsRevision) {
    public StudioInfo(
            String studioId,
            String name,
            @Nullable ParticipantId owner,
            boolean locked,
            FloorId floor,
            int slot,
            StudioKind kind,
            String plateColor,
            String intro,
            long photoVersion,
            String design) {
        this(studioId, name, owner, locked, floor, slot, kind, plateColor, intro, photoVersion, design, 0);
    }

    public StudioInfo(
            String studioId,
            String name,
            @Nullable ParticipantId owner,
            boolean locked,
            FloorId floor,
            int slot,
            StudioKind kind) {
        this(studioId, name, owner, locked, floor, slot, kind, "", "", 0);
    }

    public StudioInfo(
            String studioId,
            String name,
            @Nullable ParticipantId owner,
            boolean locked,
            FloorId floor,
            int slot,
            StudioKind kind,
            String plateColor,
            String intro,
            long photoVersion) {
        this(studioId, name, owner, locked, floor, slot, kind, plateColor, intro, photoVersion, "default");
    }

    public StudioInfo {
        if (studioId.isBlank()) {
            throw new IllegalArgumentException("Studio id must not be blank");
        }
        if (slot < 1) {
            throw new IllegalArgumentException("Studio slot starts at 1");
        }
    }

    public StudioInfo withAnnouncementsRevision(long revision) {
        return new StudioInfo(
                studioId, name, owner, locked, floor, slot, kind, plateColor, intro, photoVersion, design, revision);
    }

    /** The map door target of this studio's door. */
    public String doorTarget() {
        return (kind == StudioKind.PUBLIC ? "public-studio:" : "studio:") + slot;
    }

    public boolean ownedBy(ParticipantId participant) {
        return participant.equals(owner);
    }
}
