package com.jeeklee.loft.world.infrastructure.external.social;

import com.jeeklee.loft.shared.exception.ErrorCode;
import com.jeeklee.loft.social.api.internal.WorldSocial;
import com.jeeklee.loft.studio.api.internal.StudioGatherings;
import com.jeeklee.loft.world.application.port.VisitTargets;
import com.jeeklee.loft.world.application.service.WorldBlocks;
import com.jeeklee.loft.world.domain.model.common.ParticipantId;
import java.util.*;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
public class WorldVisitTargets implements VisitTargets, WorldBlocks.Source {
    private final WorldSocial worldSocial;
    private final StudioGatherings studioGatherings;

    @Override
    public Target friend(String user, String friend) {
        var target = worldSocial.visit(user, friend);
        return new Target(
                target.studioId(),
                target.refusalCode() == null
                        ? null
                        : new Refusal(
                                target.refusalCode(),
                                Objects.requireNonNull(target.refusalMessage()),
                                com.jeeklee.loft.shared.exception.ErrorType.valueOf(
                                        Objects.requireNonNull(target.refusalType()))));
    }

    @Override
    public Target gathering(String id) {
        var target = studioGatherings.studioToVisit(id);
        return new Target(
                target.studioId(),
                target.refusalCode() == null
                        ? null
                        : new Refusal(
                                target.refusalCode(),
                                Objects.requireNonNull(target.refusalMessage()),
                                com.jeeklee.loft.shared.exception.ErrorType.valueOf(
                                        Objects.requireNonNull(target.refusalType()))));
    }

    @Override
    public Set<ParticipantId> blockedBy(ParticipantId blocker) {
        return worldSocial.blockedBy(blocker.value()).stream()
                .map(ParticipantId::new)
                .collect(java.util.stream.Collectors.toUnmodifiableSet());
    }

    private record Refusal(String code, String message, com.jeeklee.loft.shared.exception.ErrorType type)
            implements ErrorCode {
        @Override
        public String getCode() {
            return code;
        }

        @Override
        public com.jeeklee.loft.shared.exception.ErrorType getType() {
            return type;
        }

        @Override
        public String getMessage() {
            return message;
        }
    }
}
