package com.jeeklee.loft.world.domain.service;

import com.jeeklee.loft.world.domain.model.common.ParticipantId;
import com.jeeklee.loft.world.domain.model.stage.Stage;
import java.util.Set;
import java.util.stream.Collectors;
import org.jspecify.annotations.Nullable;

/** Filters the existing connected, unblocked symmetric relation; blocks therefore always win. */
public final class StageHearing {
    private StageHearing() {}

    public static Set<ParticipantId> audible(ParticipantId listener, Set<ParticipantId> peers, @Nullable Stage stage) {
        if (stage == null || !stage.performer().equals(listener)) return peers;
        return peers.stream()
                .filter(id -> stage.talkbackEnabled() && stage.holders().containsKey(id))
                .collect(Collectors.toUnmodifiableSet());
    }

    public static Set<ParticipantId> allowed(ParticipantId publisher, Set<ParticipantId> peers, @Nullable Stage stage) {
        if (stage == null
                || stage.performer().equals(publisher)
                || (stage.talkbackEnabled() && stage.holders().containsKey(publisher))) return peers;
        return peers.stream().filter(id -> !stage.performer().equals(id)).collect(Collectors.toUnmodifiableSet());
    }
}
