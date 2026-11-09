package com.jeeklee.loft.api.realtime;

import com.jeeklee.loft.api.config.FeatureProperties;
import com.jeeklee.loft.social.application.port.FriendPresence;
import com.jeeklee.loft.social.domain.model.UserId;
import com.jeeklee.loft.world.application.command.WorldCommand;
import com.jeeklee.loft.world.application.port.Whereabouts;
import com.jeeklee.loft.world.domain.model.ParticipantId;
import java.time.Duration;
import java.util.HashMap;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.stream.Collectors;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Primary;
import org.springframework.stereotype.Component;

/** One batched actor read, waiting only on the REST caller, bounded to 500 ms (M16 R8). */
@Primary
@Component
public class WorldFriendPresence implements FriendPresence {
    private final WorldRuntime world;
    private final boolean enabled;
    private final Duration wait;

    @Autowired
    public WorldFriendPresence(WorldRuntime world, FeatureProperties features) {
        this(world, features, Duration.ofMillis(500));
    }

    WorldFriendPresence(WorldRuntime world, FeatureProperties features, Duration wait) {
        this.world = world;
        this.enabled = features.friends();
        this.wait = wait;
    }

    @Override
    public Map<UserId, Presence> locate(Set<UserId> friends) {
        if (!enabled || friends.isEmpty()) return Map.of();
        var answer = new CompletableFuture<Map<ParticipantId, Whereabouts>>();
        try {
            world.tell(new WorldCommand.Locate(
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
                    result.put(
                            id,
                            new Presence(
                                    at.away() ? Status.AWAY : Status.ONLINE,
                                    floor,
                                    at.room() == null ? null : at.room().studioId()));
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
