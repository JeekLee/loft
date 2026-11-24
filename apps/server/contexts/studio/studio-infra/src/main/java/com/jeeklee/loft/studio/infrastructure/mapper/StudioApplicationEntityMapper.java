package com.jeeklee.loft.studio.infrastructure.mapper;

import com.jeeklee.loft.studio.domain.model.application.ApplicationId;
import com.jeeklee.loft.studio.domain.model.application.StudioApplication;
import com.jeeklee.loft.studio.domain.model.common.MemberId;
import com.jeeklee.loft.studio.domain.model.common.Reason;
import com.jeeklee.loft.studio.domain.model.common.StudioIntro;
import com.jeeklee.loft.studio.domain.model.common.StudioName;
import com.jeeklee.loft.studio.domain.model.studio.StudioId;
import com.jeeklee.loft.studio.infrastructure.entity.StudioApplicationJpaEntity;
import org.jspecify.annotations.Nullable;

/** Hand-written conversion between {@link StudioApplication} and {@link StudioApplicationJpaEntity}. */
public final class StudioApplicationEntityMapper {

    private StudioApplicationEntityMapper() {}

    public static StudioApplicationJpaEntity toEntity(StudioApplication application) {
        @Nullable MemberId decidedBy = application.decidedBy();
        @Nullable Reason reason = application.rejectReason();
        @Nullable StudioId studioId = application.studioId();
        return new StudioApplicationJpaEntity(
                application.id().value(),
                application.applicant().value(),
                application.name().value(),
                application.intro().value(),
                application.status(),
                application.submittedAt(),
                application.decidedAt(),
                decidedBy == null ? null : decidedBy.value(),
                reason == null ? null : reason.value(),
                studioId == null ? null : studioId.value(),
                application.version());
    }

    public static StudioApplication toDomain(StudioApplicationJpaEntity entity) {
        Long version = entity.version();
        if (version == null) {
            throw new IllegalStateException("Stored application without a version: " + entity.id());
        }
        String decidedBy = entity.decidedBy();
        String reason = entity.rejectReason();
        String studioId = entity.studioId();
        return StudioApplication.restore(
                new ApplicationId(entity.id()),
                new MemberId(entity.applicantId()),
                new StudioName(entity.name()),
                new StudioIntro(entity.intro()),
                entity.status(),
                entity.submittedAt(),
                entity.decidedAt(),
                decidedBy == null ? null : new MemberId(decidedBy),
                reason == null ? null : new Reason(reason),
                studioId == null ? null : new StudioId(studioId),
                version);
    }
}
