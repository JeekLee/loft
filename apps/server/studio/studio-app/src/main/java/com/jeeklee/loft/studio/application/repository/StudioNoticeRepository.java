package com.jeeklee.loft.studio.application.repository;

import com.jeeklee.loft.studio.domain.model.MemberId;
import com.jeeklee.loft.studio.domain.model.NoticeId;
import com.jeeklee.loft.studio.domain.model.StudioNotice;
import java.util.List;
import java.util.Optional;

/** Port for {@link StudioNotice}s. */
public interface StudioNoticeRepository {

    Optional<StudioNotice> findById(NoticeId id);

    /** {@code recipient}'s notices not yet acknowledged, oldest first. */
    List<StudioNotice> findUnacked(MemberId recipient);

    StudioNotice save(StudioNotice notice);
}
