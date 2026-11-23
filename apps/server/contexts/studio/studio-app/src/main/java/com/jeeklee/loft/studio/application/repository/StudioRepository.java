package com.jeeklee.loft.studio.application.repository;

import com.jeeklee.loft.studio.domain.model.common.MemberId;
import com.jeeklee.loft.studio.domain.model.studio.Studio;
import com.jeeklee.loft.studio.domain.model.studio.StudioId;
import java.util.List;
import java.util.Optional;

/** Port for the {@link Studio} aggregate (public and allocated studios, active and ended). */
public interface StudioRepository {

    default long announcementsRevision(StudioId id) {
        return 0;
    }

    default void bumpAnnouncementsRevision(StudioId id) {
        throw new UnsupportedOperationException("Announcement revisions require persistence");
    }

    Optional<Studio> findById(StudioId id);

    default long nextDoorPhotoVersion(long previous) {
        return Math.incrementExact(previous);
    }

    /** Lock the row before allocating a new immutable image version. */
    default Optional<Studio> lockById(StudioId id) {
        return findById(id);
    }

    /** The active allocated studio {@code owner} holds (at most one: partial unique index). */
    Optional<Studio> findActiveByOwner(MemberId owner);

    /** Every active studio, public and allocated, ordered by floor then slot. */
    List<Studio> findActive();

    /**
     * Inserts or updates {@code studio} and flushes, so constraint violations surface here. Updates are
     * optimistic-locked on {@link Studio#version()}: keep using the returned studio.
     *
     * @throws com.jeeklee.loft.shared.exception.ConflictException {@code STU-008} when the owner already holds an
     *     active studio; {@code COM-409} for a stale copy or a slot already held by another active studio. Any other
     *     constraint violation is a bug and propagates untranslated (500)
     */
    Studio save(Studio studio);
}
