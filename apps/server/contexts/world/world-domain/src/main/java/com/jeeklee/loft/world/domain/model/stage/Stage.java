package com.jeeklee.loft.world.domain.model.stage;

import com.jeeklee.loft.shared.annotation.CheckReturnValue;
import com.jeeklee.loft.world.domain.model.common.Facing;
import com.jeeklee.loft.world.domain.model.common.ParticipantId;
import com.jeeklee.loft.world.domain.model.common.WorldPoint;
import java.time.Duration;
import java.time.Instant;
import java.util.HashMap;
import java.util.Map;
import lombok.NonNull;

/** One room's performance. A repeated hold never extends its server-side deadline. */
@CheckReturnValue
public record Stage(
        @NonNull String itemId,
        @NonNull ParticipantId performer,
        @NonNull WorldPoint savedSpot,
        @NonNull Facing savedFacing,
        boolean talkbackEnabled,
        @NonNull Map<ParticipantId, Instant> holders) {
    public Stage {
        holders = Map.copyOf(holders);
    }

    public Stage hold(ParticipantId user, boolean holding, Instant now) {
        Map<ParticipantId, Instant> next = new HashMap<>(holders);
        if (!holding) next.remove(user);
        else if (talkbackEnabled && !performer.equals(user)) next.putIfAbsent(user, now);
        return new Stage(itemId, performer, savedSpot, savedFacing, talkbackEnabled, next);
    }

    public Stage talkback(boolean enabled) {
        return new Stage(itemId, performer, savedSpot, savedFacing, enabled, enabled ? holders : Map.of());
    }

    public Stage expire(Instant now) {
        Map<ParticipantId, Instant> next = new HashMap<>(holders);
        next.entrySet().removeIf(e -> !now.isBefore(e.getValue().plus(Duration.ofSeconds(60))));
        return new Stage(itemId, performer, savedSpot, savedFacing, talkbackEnabled, next);
    }
}
