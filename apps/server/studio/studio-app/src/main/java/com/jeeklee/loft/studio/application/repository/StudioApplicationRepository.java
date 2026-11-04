package com.jeeklee.loft.studio.application.repository;

import com.jeeklee.loft.studio.domain.model.ApplicationId;
import com.jeeklee.loft.studio.domain.model.MemberId;
import com.jeeklee.loft.studio.domain.model.StudioApplication;
import java.util.List;
import java.util.Optional;

/** Port for the {@link StudioApplication} aggregate. */
public interface StudioApplicationRepository {

    Optional<StudioApplication> findById(ApplicationId id);

    /** The pending application of {@code applicant} (at most one: partial unique index). */
    Optional<StudioApplication> findPendingByApplicant(MemberId applicant);

    /** Every pending application, oldest first. */
    List<StudioApplication> findPending();

    /**
     * Inserts or updates {@code application} and flushes. Updates are optimistic-locked.
     *
     * @throws com.jeeklee.loft.shared.exception.ConflictException {@code STU-008} when the applicant already has
     *     a pending application; {@code COM-409} for a stale copy
     */
    StudioApplication save(StudioApplication application);
}
