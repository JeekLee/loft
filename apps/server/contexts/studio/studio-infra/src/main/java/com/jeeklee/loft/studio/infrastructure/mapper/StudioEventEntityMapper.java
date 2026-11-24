package com.jeeklee.loft.studio.infrastructure.mapper;

import com.jeeklee.loft.studio.domain.model.common.MemberId;
import com.jeeklee.loft.studio.domain.model.event.StudioEvent;
import com.jeeklee.loft.studio.domain.model.event.StudioEventDescription;
import com.jeeklee.loft.studio.domain.model.event.StudioEventId;
import com.jeeklee.loft.studio.domain.model.event.StudioEventSchedule;
import com.jeeklee.loft.studio.domain.model.event.StudioEventTitle;
import com.jeeklee.loft.studio.domain.model.event.StudioVenue;
import com.jeeklee.loft.studio.infrastructure.entity.StudioEventJpaEntity;

public final class StudioEventEntityMapper {
    private StudioEventEntityMapper() {}

    public static StudioEvent toDomain(StudioEventJpaEntity e) {
        return new StudioEvent(
                new StudioEventId(e.id()),
                new StudioVenue(e.studioId()),
                e.ownerId() == null ? null : new MemberId(e.ownerId().toString()),
                new MemberId(e.createdBy().toString()),
                e.kind(),
                StudioEventTitle.of(e.title()),
                StudioEventDescription.of(e.description()),
                new StudioEventSchedule(e.startsAt(), e.endsAt(), e.endedEarlyAt()),
                e.cancelledAt(),
                e.cancelReason(),
                e.notifyFriends(),
                e.invitedCount(),
                e.clientId(),
                e.version(),
                e.createdAt(),
                e.updatedAt());
    }

    public static StudioEventJpaEntity toEntity(StudioEvent g) {
        return new StudioEventJpaEntity(
                g.id().value(),
                g.venue().key(),
                g.ownerId() == null
                        ? null
                        : java.util.UUID.fromString(g.ownerId().value()),
                java.util.UUID.fromString(g.createdBy().value()),
                g.kind(),
                g.title().value(),
                g.description().value(),
                g.schedule().startsAt(),
                g.schedule().endsAt(),
                g.schedule().endedEarlyAt(),
                g.cancelledAt(),
                g.cancelReason(),
                g.notifyFriends(),
                g.invitedCount(),
                g.clientId(),
                g.version(),
                g.createdAt(),
                g.updatedAt());
    }
}
