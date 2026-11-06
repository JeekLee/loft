package com.jeeklee.loft.studio.application.repository;

import com.jeeklee.loft.studio.domain.model.*;

public interface StudioRegularsRepository {
    /** Serializes changes with other writers for this studio until transaction commit. */
    StudioRegulars lock(StudioId id);

    StudioRegulars find(StudioId id);

    void save(StudioRegulars regulars);

    void deleteMember(MemberId member);
}
