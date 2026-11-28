package com.jeeklee.loft.world.application.service;

import com.jeeklee.loft.world.application.dto.WorldCommand;
import com.jeeklee.loft.world.application.port.*;
import com.jeeklee.loft.world.domain.model.common.ParticipantId;
import com.jeeklee.loft.world.domain.model.presence.ConnectionId;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

/** Join/profile/block races and one joined connection per participant. No transport or database implementation. */
@Service
@RequiredArgsConstructor
public class WorldSessionService implements org.springframework.beans.factory.InitializingBean {
    private static final System.Logger LOG = System.getLogger(WorldSessionService.class.getName());
    private final WorldExecution worldExecution;
    private final ParticipantProfiles participantProfiles;
    private final WorldBlocks worldBlocks;
    private final WorldClientDelivery worldClientDelivery;
    private final Map<ParticipantId, ConnectionId> current = new ConcurrentHashMap<>();
    private final Set<ParticipantId> profileChanged = ConcurrentHashMap.newKeySet();

    public boolean joined(String user, String connection) {
        return new ConnectionId(connection).equals(current.get(new ParticipantId(user)));
    }

    public void disconnected(String id, String socket, boolean leaving, boolean revoked, boolean removed) {
        var user = new ParticipantId(id);
        var connection = new ConnectionId(socket);
        WorldCommand departure = removed
                ? new WorldCommand.Leave(user)
                : new WorldCommand.Disconnect(user, connection, leaving, revoked);
        current.computeIfPresent(user, (key, joined) -> {
            if (!joined.equals(connection)) return joined;
            worldExecution.tell(departure);
            return null;
        });
    }

    public void join(String id, String socket) {
        var user = new ParticipantId(id);
        var connection = new ConnectionId(socket);
        profileChanged.remove(user);
        var profile = participantProfiles.find(user).orElse(null);
        if (profile == null) {
            worldClientDelivery.close(socket, WorldClientDelivery.Closure.UNAUTHENTICATED);
            return;
        }
        WorldBlocks.Read blocked;
        try {
            blocked = worldBlocks.read(user);
        } catch (RuntimeException failure) {
            LOG.log(System.Logger.Level.WARNING, "Could not read join blocks for " + socket, failure);
            worldClientDelivery.close(socket, WorldClientDelivery.Closure.SERVER_ERROR);
            return;
        }
        var join = new WorldCommand.Join(user, profile, connection, blocked.blocked());
        current.compute(user, (key, previous) -> {
            if (previous != null && !previous.equals(connection)) worldClientDelivery.replace(previous.value(), socket);
            if (!worldExecution.offer(join)) worldClientDelivery.close(socket, WorldClientDelivery.Closure.OVERLOADED);
            return connection;
        });
        try {
            worldBlocks.afterJoin(user, blocked);
        } catch (RuntimeException failure) {
            LOG.log(System.Logger.Level.WARNING, "Could not reread join blocks for " + socket, failure);
            worldClientDelivery.close(socket, WorldClientDelivery.Closure.SERVER_ERROR);
            return;
        }
        if (profileChanged.remove(user))
            participantProfiles
                    .find(user)
                    .ifPresent(fresh -> worldExecution.tell(new WorldCommand.UpdateProfile(user, fresh)));
    }

    public void profileChanged(String id) {
        var user = new ParticipantId(id);
        profileChanged.add(user);
        participantProfiles
                .find(user)
                .ifPresent(profile -> worldExecution.tell(new WorldCommand.UpdateProfile(user, profile)));
    }

    public void removed(String id) {
        var user = new ParticipantId(id);
        profileChanged.remove(user);
        var removal = new WorldCommand.Leave(user);
        current.compute(user, (key, joined) -> {
            worldExecution.tell(removal);
            return null;
        });
    }

    @Override
    public void afterPropertiesSet() {
        worldClientDelivery.onJoinRefused(
                (user, socket) -> current.remove(new ParticipantId(user), new ConnectionId(socket)));
    }
}
