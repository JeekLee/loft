package com.jeeklee.loft.studio.application.repository;

import com.jeeklee.loft.studio.domain.model.common.MemberId;
import com.jeeklee.loft.studio.domain.model.regulars.StudioRegulars;
import com.jeeklee.loft.studio.domain.model.studio.StudioId;


public interface StudioRegularsRepository {
    /** Serializes changes with other writers for this studio until transaction commit. */
    StudioRegulars lock(StudioId id);

    StudioRegulars find(StudioId id);

    /** Inserts only this member; a duplicate preserves its original timestamp. */
    void insert(StudioId studio, MemberId member, java.time.Instant addedAt);

    /** Deletes only this member; absent rows are idempotent. */
    void remove(StudioId studio, MemberId member);

    void deleteStudio(StudioId studio);

    void deleteMember(MemberId member);
}
