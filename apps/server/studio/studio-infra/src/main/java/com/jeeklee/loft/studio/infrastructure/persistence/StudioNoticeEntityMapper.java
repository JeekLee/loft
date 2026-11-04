package com.jeeklee.loft.studio.infrastructure.persistence;

import com.jeeklee.loft.studio.domain.model.FloorSlot;
import com.jeeklee.loft.studio.domain.model.MemberId;
import com.jeeklee.loft.studio.domain.model.NoticeId;
import com.jeeklee.loft.studio.domain.model.Reason;
import com.jeeklee.loft.studio.domain.model.StudioName;
import com.jeeklee.loft.studio.domain.model.StudioNotice;
import org.jspecify.annotations.Nullable;

/** Hand-written conversion between {@link StudioNotice} and {@link StudioNoticeJpaEntity}. */
final class StudioNoticeEntityMapper {

    private StudioNoticeEntityMapper() {}

    static StudioNoticeJpaEntity toEntity(StudioNotice notice) {
        @Nullable Reason reason = notice.reason();
        @Nullable FloorSlot location = notice.location();
        return new StudioNoticeJpaEntity(
                notice.id().value(),
                notice.recipient().value(),
                notice.kind(),
                notice.studioName().value(),
                reason == null ? null : reason.value(),
                location == null ? null : location.floor().value(),
                location == null ? null : location.slot().value(),
                notice.createdAt(),
                notice.ackedAt());
    }

    static StudioNotice toDomain(StudioNoticeJpaEntity entity) {
        String reason = entity.reason();
        Integer floor = entity.floor();
        Integer slot = entity.slot();
        return new StudioNotice(
                new NoticeId(entity.id()),
                new MemberId(entity.recipientId()),
                entity.kind(),
                new StudioName(entity.studioName()),
                reason == null ? null : new Reason(reason),
                floor == null || slot == null ? null : FloorSlot.of(floor, slot),
                entity.createdAt(),
                entity.ackedAt());
    }
}
