package com.jeeklee.loft.playback.infrastructure.external.world;

import com.jeeklee.loft.playback.application.port.PlaybackAudience;
import com.jeeklee.loft.world.api.internal.*;
import java.util.*;
import lombok.RequiredArgsConstructor;
import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
public class WorldPlaybackAudience implements PlaybackAudience {
    private final WorldAccess worldAccess;
    private final WorldPlaybackAccess worldPlaybackAccess;

    @Override
    public String worldId() {
        return worldAccess.worldId();
    }

    @Override
    public String hallFloor() {
        return worldAccess.hallFloor();
    }

    @Override
    public Optional<String> channelOf(String user) {
        return worldAccess.spaceOf(user).map(at -> at.studioId() == null ? "hall" : "studio:" + at.studioId());
    }

    @Override
    public Set<String> connections(String channel) {
        return worldAccess.connections(new WorldAccess.Space(channel.equals("hall") ? null : channel.substring(7)));
    }

    @Override
    public @Nullable Target target(String user, String connection) {
        var target = worldPlaybackAccess.target(user, connection);
        return target == null
                ? null
                : new Target(target.user(), target.connection(), target.channel(), target.generation(), target.epoch());
    }

    @Override
    public void direct(String connection, byte[] frame) {
        worldAccess.direct(connection, frame);
    }

    @Override
    public void direct(Target target, byte[] frame) {
        worldPlaybackAccess.direct(
                new WorldPlaybackAccess.Target(
                        target.user(), target.connection(), target.channel(), target.generation(), target.epoch()),
                frame);
    }
}
