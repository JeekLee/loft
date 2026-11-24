package com.jeeklee.loft.studio.infrastructure.mapper;

import com.jeeklee.loft.studio.domain.model.announcement.AnnouncementBody;
import com.jeeklee.loft.studio.domain.model.announcement.AnnouncementTitle;
import com.jeeklee.loft.studio.domain.model.announcement.StudioAnnouncement;
import com.jeeklee.loft.studio.domain.model.studio.StudioId;
import com.jeeklee.loft.studio.infrastructure.entity.StudioAnnouncementJpaEntity;

public final class StudioAnnouncementEntityMapper {
    private StudioAnnouncementEntityMapper() {}

    public static StudioAnnouncement toDomain(StudioAnnouncementJpaEntity e) {
        return new StudioAnnouncement(
                e.id(),
                new StudioId(e.studioId()),
                AnnouncementTitle.of(e.title()),
                AnnouncementBody.of(e.body()),
                e.startsAt(),
                e.endsAt(),
                e.pinned(),
                e.takenDownAt(),
                e.version(),
                e.createdAt(),
                e.updatedAt());
    }

    public static StudioAnnouncementJpaEntity toEntity(StudioAnnouncement a) {
        return new StudioAnnouncementJpaEntity(
                a.id(),
                a.studioId().value(),
                a.title().value(),
                a.body().value(),
                a.startsAt(),
                a.endsAt(),
                a.pinned(),
                a.takenDownAt(),
                a.version(),
                a.createdAt(),
                a.updatedAt());
    }
}
