package com.jeeklee.loft.api.realtime;

import com.jeeklee.loft.social.application.port.FriendPresence;
import com.jeeklee.loft.social.domain.model.common.UserId;
import com.jeeklee.loft.world.application.dto.Whereabouts;
import com.jeeklee.loft.world.application.dto.WorldCommand;
import com.jeeklee.loft.world.domain.model.common.ParticipantId;
import java.time.Duration;
import java.util.HashMap;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.context.annotation.Primary;
import org.springframework.stereotype.Component;

/** One batched actor read, waiting only on the REST caller, bounded to 500 ms (M16 R8). */
@Primary
@Component
@RequiredArgsConstructor
public class WorldFriendPresence implements FriendPresence {
    private final WorldRealtime worldRealtime;

    @org.springframework.beans.factory.annotation.Qualifier("worldLookupWait")
    private final Duration wait;

    @Override
    public Map<UserId, Presence> locate(Set<UserId> friends) {
        if (friends.isEmpty()) return Map.of();
        var answer = new CompletableFuture<Map<ParticipantId, Whereabouts>>();
        try {
            worldRealtime.tell(new WorldCommand.Locate(
                    friends.stream()
                            .map(id -> new ParticipantId(id.value().toString()))
                            .collect(Collectors.toSet()),
                    answer));
            var found = answer.get(wait.toNanos(), TimeUnit.NANOSECONDS);
            var result = new HashMap<UserId, Presence>();
            for (UserId id : friends) {
                Whereabouts at = found.get(new ParticipantId(id.value().toString()));
                if (at == null) continue;
                if (!at.connected()) {
                    result.put(id, Presence.offline());
                } else {
                    // The hall is "1"; WorldActor.ensureFloor derives every additional FloorInfo.number from its ID.
                    var floor = new Floor(
                            at.floor().value(), Integer.parseInt(at.floor().value()));
                    var stage = at.performing();
                    result.put(
                            id,
                            new Presence(
                                    at.away() ? Status.AWAY : Status.ONLINE,
                                    floor,
                                    at.room() == null ? null : at.room().studioId(),
                                    stage == null ? null : new Performing(stage.floor(), stage.slot())));
                }
            }
            return Map.copyOf(result);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return Map.of();
        } catch (ExecutionException | TimeoutException | RuntimeException e) {
            return Map.of(); // Missing values are OFFLINE; an overloaded world never prevents listing friends.
        }
    }
}
