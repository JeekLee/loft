package com.jeeklee.loft.studio.application.repository;

import com.jeeklee.loft.studio.domain.model.common.MemberId;
import com.jeeklee.loft.studio.domain.model.studio.StudioId;

import java.time.Instant;
import java.util.Optional;

public interface StudioBanRepository {
    Optional<Instant> until(StudioId studio, MemberId member);

    void upsert(StudioId studio, MemberId member, Instant until);

    void deleteStudio(StudioId studio);

    void deleteMember(MemberId member);
}
