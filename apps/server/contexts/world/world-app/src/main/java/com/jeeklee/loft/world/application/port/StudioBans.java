package com.jeeklee.loft.world.application.port;

import com.jeeklee.loft.world.domain.model.common.ParticipantId;
import java.time.Instant;
import java.util.concurrent.CompletionStage;

/** Enqueues persistence off-actor and returns immediately. Completion means committed. */
public interface StudioBans {
    CompletionStage<Instant> ban(String studioId, ParticipantId target, int minutes);

    StudioBans UNAVAILABLE = (studio, target, minutes) ->
            java.util.concurrent.CompletableFuture.failedFuture(new IllegalStateException("Studio bans unavailable"));
}
