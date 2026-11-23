package com.jeeklee.loft.studio.domain.model.studio;

import com.jeeklee.loft.studio.domain.model.common.MemberId;
import com.jeeklee.loft.studio.domain.model.common.StudioIntro;
import com.jeeklee.loft.studio.domain.model.common.StudioName;

import com.jeeklee.loft.shared.annotation.CheckReturnValue;
import com.jeeklee.loft.shared.exception.ExceptionCreator;
import com.jeeklee.loft.studio.domain.exception.StudioErrorCode;
import java.time.Instant;
import java.util.Objects;
import org.jspecify.annotations.Nullable;

/**
 * A studio: one of the ground floor's public studios, or a studio allocated to a user on floor 2 and up (the
 * allocation aggregate). The owner is this single field; who may rename, lock or return a studio and what a door
 * shows derive from it. "One studio per user" and "one studio per slot" are backed by partial unique indexes on
 * active rows.
 *
 * <p>Immutable: every change returns a new {@code Studio}, which the caller saves. An allocated studio ends once
 * (revoked or returned) and its row stays as history; a later allocation of the same slot is a new studio with a
 * new id.
 *
 * @param owner null for a public studio, the user it was allocated to otherwise (kept after it ended)
 * @param lockHash the BCrypt hash of the lock password; null when open. Never shown outside the BC's adapters
 * @param lockVersion bumped by every lock, unlock, revoke and return, so an entry grant checked against an older
 *     lock state is refused
 * @param endedAt when it was revoked or returned; null while active
 * @param version optimistic-lock version of the stored row; null until first saved
 */
@CheckReturnValue
public record Studio(
        StudioId id,
        StudioKind kind,
        FloorSlot location,
        StudioName name,
        StudioIntro intro,
        @Nullable MemberId owner,
        @Nullable String lockHash,
        long lockVersion,
        StudioStatus status,
        Instant allocatedAt,
        @Nullable Instant endedAt,
        @Nullable Long version,
        @Nullable DoorPlateColor plateColor,
        DoorIntro doorIntro,
        @Nullable DoorPhoto doorPhoto,
        long doorPhotoVersion,
        StudioDesign design) {

    public Studio(
            StudioId id,
            StudioKind kind,
            FloorSlot location,
            StudioName name,
            StudioIntro intro,
            @Nullable MemberId owner,
            @Nullable String lockHash,
            long lockVersion,
            StudioStatus status,
            Instant allocatedAt,
            @Nullable Instant endedAt,
            @Nullable Long version,
            @Nullable DoorPlateColor plateColor,
            DoorIntro doorIntro,
            @Nullable DoorPhoto doorPhoto,
            long doorPhotoVersion) {
        this(
                id,
                kind,
                location,
                name,
                intro,
                owner,
                lockHash,
                lockVersion,
                status,
                allocatedAt,
                endedAt,
                version,
                plateColor,
                doorIntro,
                doorPhoto,
                doorPhotoVersion,
                StudioDesign.DEFAULT);
    }

    public Studio(
            StudioId id,
            StudioKind kind,
            FloorSlot location,
            StudioName name,
            StudioIntro intro,
            @Nullable MemberId owner,
            @Nullable String lockHash,
            long lockVersion,
            StudioStatus status,
            Instant allocatedAt,
            @Nullable Instant endedAt,
            @Nullable Long version) {
        this(
                id,
                kind,
                location,
                name,
                intro,
                owner,
                lockHash,
                lockVersion,
                status,
                allocatedAt,
                endedAt,
                version,
                null,
                DoorIntro.of(""),
                null,
                0);
    }

    public Studio {
        Objects.requireNonNull(design, "design");
        Objects.requireNonNull(id, "id");
        Objects.requireNonNull(kind, "kind");
        Objects.requireNonNull(location, "location");
        Objects.requireNonNull(name, "name");
        Objects.requireNonNull(intro, "intro");
        Objects.requireNonNull(doorIntro, "doorIntro");
        if (doorPhotoVersion < 0 || (doorPhoto != null && doorPhoto.version() != doorPhotoVersion)) {
            throw new IllegalArgumentException("Invalid door photo version");
        }
        if (kind == StudioKind.PUBLIC
                && (plateColor != null || !doorIntro.value().isEmpty() || doorPhoto != null)) {
            throw new IllegalArgumentException("Public studios have no door customization");
        }
        Objects.requireNonNull(status, "status");
        Objects.requireNonNull(allocatedAt, "allocatedAt");
        if ((kind == StudioKind.PUBLIC) != (owner == null)) {
            throw new IllegalArgumentException("A public studio has no owner; an allocated one has one");
        }
        if ((kind == StudioKind.ALLOCATED) != location.floor().allocatable()) {
            throw new IllegalArgumentException("Public studios are on the ground floor, allocated ones above it");
        }
    }

    /** A new studio allocated to {@code owner} at {@code location} (floor 2 and up), open. */
    public static Studio allocate(
            StudioId id, FloorSlot location, StudioName name, StudioIntro intro, MemberId owner, Instant now) {
        return new Studio(
                id,
                StudioKind.ALLOCATED,
                location,
                name,
                intro,
                owner,
                null,
                0,
                StudioStatus.ALLOCATED,
                now,
                null,
                null);
    }

    /** Rebuilds a stored studio (persistence adapters only). */
    public static Studio restore(
            StudioId id,
            StudioKind kind,
            FloorSlot location,
            StudioName name,
            StudioIntro intro,
            @Nullable MemberId owner,
            @Nullable String lockHash,
            long lockVersion,
            StudioStatus status,
            Instant allocatedAt,
            @Nullable Instant endedAt,
            long version) {
        return new Studio(
                id, kind, location, name, intro, owner, lockHash, lockVersion, status, allocatedAt, endedAt, version);
    }

    /** True while the studio is open for use: every public studio, and an allocated one not revoked or returned. */
    public boolean active() {
        return status == StudioStatus.ALLOCATED;
    }

    public boolean locked() {
        return lockHash != null;
    }

    /**
     * Renames an active allocated studio.
     *
     * @throws com.jeeklee.loft.shared.exception.ConflictException {@code STU-013} for a public or ended studio
     */
    public Studio rename(StudioName newName) {
        requireActiveAllocated();
        return new Studio(
                id,
                kind,
                location,
                newName,
                intro,
                owner,
                lockHash,
                lockVersion,
                status,
                allocatedAt,
                endedAt,
                version,
                plateColor,
                doorIntro,
                doorPhoto,
                doorPhotoVersion,
                design);
    }

    /**
     * Locks with (or changes the lock to) {@code newLockHash}, invalidating grants checked against the old lock.
     *
     * @throws com.jeeklee.loft.shared.exception.ConflictException {@code STU-013} for a public or ended studio
     */
    public Studio lock(String newLockHash) {
        requireActiveAllocated();
        Objects.requireNonNull(newLockHash, "newLockHash");
        return new Studio(
                id,
                kind,
                location,
                name,
                intro,
                owner,
                newLockHash,
                lockVersion + 1,
                status,
                allocatedAt,
                endedAt,
                version,
                plateColor,
                doorIntro,
                doorPhoto,
                doorPhotoVersion,
                design);
    }

    /**
     * Opens the lock; an open studio is returned unchanged.
     *
     * @throws com.jeeklee.loft.shared.exception.ConflictException {@code STU-013} for a public or ended studio
     */
    public Studio unlock() {
        requireActiveAllocated();
        if (!locked()) {
            return this;
        }
        return new Studio(
                id,
                kind,
                location,
                name,
                intro,
                owner,
                null,
                lockVersion + 1,
                status,
                allocatedAt,
                endedAt,
                version,
                plateColor,
                doorIntro,
                doorPhoto,
                doorPhotoVersion,
                design);
    }

    /**
     * An admin takes the studio back: it ends, its lock is cleared and its slot becomes free.
     *
     * @throws com.jeeklee.loft.shared.exception.ConflictException {@code STU-013} unless an active allocated studio
     */
    public Studio revoke(Instant now) {
        return end(StudioStatus.REVOKED, now);
    }

    /**
     * The owner gives the studio back: it ends, its lock is cleared and its slot becomes free.
     *
     * @throws com.jeeklee.loft.shared.exception.ConflictException {@code STU-013} unless an active allocated studio
     */
    public Studio returnStudio(Instant now) {
        return end(StudioStatus.RETURNED, now);
    }

    private Studio end(StudioStatus ended, Instant now) {
        requireActiveAllocated();
        return new Studio(
                id,
                kind,
                location,
                name,
                intro,
                owner,
                null,
                lockVersion + 1,
                ended,
                allocatedAt,
                now,
                version,
                plateColor,
                doorIntro,
                null,
                doorPhotoVersion,
                StudioDesign.DEFAULT);
    }

    public Studio changePlateColor(@Nullable DoorPlateColor color) {
        requireActiveAllocated();
        return withDoor(color, doorIntro, doorPhoto, doorPhotoVersion);
    }

    public Studio changeDoorIntro(DoorIntro text) {
        requireActiveAllocated();
        return withDoor(plateColor, text, doorPhoto, doorPhotoVersion);
    }

    public Studio replaceDoorPhoto(String key) {
        return replaceDoorPhoto(key, Math.incrementExact(doorPhotoVersion));
    }

    public Studio replaceDoorPhoto(String key, long next) {
        requireActiveAllocated();
        if (next <= doorPhotoVersion) throw new IllegalArgumentException("Photo version must increase");
        return withDoor(plateColor, doorIntro, new DoorPhoto(key, next), next);
    }

    public Studio removeDoorPhoto() {
        requireActiveAllocated();
        return withDoor(plateColor, doorIntro, null, doorPhotoVersion);
    }

    private Studio withDoor(@Nullable DoorPlateColor color, DoorIntro text, @Nullable DoorPhoto photo, long counter) {
        return new Studio(
                id,
                kind,
                location,
                name,
                intro,
                owner,
                lockHash,
                lockVersion,
                status,
                allocatedAt,
                endedAt,
                version,
                color,
                text,
                photo,
                counter,
                design);
    }

    public Studio changeDesign(MemberId actor, StudioDesign next) {
        requireActiveAllocated();
        if (!actor.equals(owner)) throw ExceptionCreator.create(StudioErrorCode.NOT_STUDIO_OWNER);
        return withDesign(next);
    }

    public Studio changeDesignAsAdmin(StudioDesign next) {
        if (kind != StudioKind.PUBLIC) throw ExceptionCreator.create(StudioErrorCode.DESIGN_PUBLIC_ONLY);
        if (!active()) throw ExceptionCreator.create(StudioErrorCode.INVALID_STATE);
        return withDesign(next);
    }

    private Studio withDesign(StudioDesign next) {
        return new Studio(
                id,
                kind,
                location,
                name,
                intro,
                owner,
                lockHash,
                lockVersion,
                status,
                allocatedAt,
                endedAt,
                version,
                plateColor,
                doorIntro,
                doorPhoto,
                doorPhotoVersion,
                next);
    }

    private void requireActiveAllocated() {
        if (kind != StudioKind.ALLOCATED || !active()) {
            throw ExceptionCreator.create(StudioErrorCode.INVALID_STATE);
        }
    }

    /** Never includes the lock hash. */
    @Override
    public String toString() {
        return "Studio[id=" + id + ", kind=" + kind + ", location=" + location + ", status=" + status + ", locked="
                + locked() + ", lockVersion=" + lockVersion + ", version=" + version + "]";
    }
}
