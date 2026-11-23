package com.jeeklee.loft.gathering.infrastructure.persistence;

import com.jeeklee.loft.gathering.domain.model.common.MemberId;
import com.jeeklee.loft.gathering.domain.model.gathering.GatheringDescription;
import com.jeeklee.loft.gathering.domain.model.gathering.GatheringId;
import com.jeeklee.loft.gathering.domain.model.gathering.GatheringSchedule;
import com.jeeklee.loft.gathering.domain.model.gathering.GatheringTitle;
import com.jeeklee.loft.gathering.domain.model.gathering.HallVenue;
import com.jeeklee.loft.gathering.domain.model.gathering.StudioGathering;
import com.jeeklee.loft.gathering.domain.model.gathering.StudioVenue;


final class GatheringEntityMapper {
    private GatheringEntityMapper() {}

    static StudioGathering toDomain(GatheringJpaEntity e) {
        return new StudioGathering(
                new GatheringId(e.id()),
                e.venueKind().equals("HALL") ? new HallVenue() : new StudioVenue(e.venueKey()),
                e.ownerId() == null ? null : new MemberId(e.ownerId()),
                new MemberId(e.createdBy()),
                e.kind(),
                GatheringTitle.of(e.title()),
                GatheringDescription.of(e.description()),
                new GatheringSchedule(e.startsAt(), e.endsAt(), e.endedEarlyAt()),
                e.cancelledAt(),
                e.cancelReason(),
                e.notifyFriends(),
                e.invitedCount(),
                e.clientId(),
                e.version(),
                e.createdAt(),
                e.updatedAt());
    }

    static GatheringJpaEntity toEntity(StudioGathering g) {
        return new GatheringJpaEntity(
                g.id().value(),
                g.venue() instanceof HallVenue ? "HALL" : "STUDIO",
                g.venue().key(),
                g.venue() instanceof StudioVenue ? g.venue().key() : null,
                g.ownerId() == null ? null : g.ownerId().value(),
                g.createdBy().value(),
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
