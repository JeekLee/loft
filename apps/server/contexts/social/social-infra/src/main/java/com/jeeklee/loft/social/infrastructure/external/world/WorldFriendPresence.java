package com.jeeklee.loft.social.infrastructure.external.world;

import com.jeeklee.loft.social.application.port.FriendPresence;
import com.jeeklee.loft.social.domain.model.common.UserId;
import com.jeeklee.loft.world.api.internal.WorldAccess;
import java.time.Duration;
import java.util.HashMap;
import java.util.Map;
import java.util.Set;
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
    private final WorldAccess worldAccess;

    @org.springframework.beans.factory.annotation.Qualifier("socialWorldLookupWait")
    private final Duration wait;

    @Override
    public Map<UserId, Presence> locate(Set<UserId> friends) {
        if (friends.isEmpty()) return Map.of();
        try {
            var answer =
                    worldAccess.locate(friends.stream().map(Object::toString).collect(Collectors.toUnmodifiableSet()));
            var found = answer.get(wait.toNanos(), TimeUnit.NANOSECONDS);
            var result = new HashMap<UserId, Presence>();
            for (UserId id : friends) {
                WorldAccess.Location at = found.get(id.toString());
                if (at == null) continue;
                if (!at.connected()) {
                    result.put(id, Presence.offline());
                } else {
                    // The hall is "1"; WorldActor.ensureFloor derives every additional FloorInfo.number from its ID.
                    var floor = new Floor(at.floor(), Integer.parseInt(at.floor()));
                    var stage = at.performing();
                    result.put(
                            id,
                            new Presence(
                                    at.away() ? Status.AWAY : Status.ONLINE,
                                    floor,
                                    at.room() == null ? null : at.room(),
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
