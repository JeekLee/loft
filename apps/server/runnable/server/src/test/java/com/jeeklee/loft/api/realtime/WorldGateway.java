package com.jeeklee.loft.api.realtime;

import com.jeeklee.loft.shared.support.realtime.*;
import com.jeeklee.loft.world.application.port.*;
import com.jeeklee.loft.world.application.service.*;
import com.jeeklee.loft.world.infrastructure.external.realtime.WorldClientDeliveryAdapter;

/** Fixture compatibility only: decoding/close lifecycle and app policy are production code; raw socket fixtures are registered directly. */
class WorldGateway extends com.jeeklee.loft.world.api.realtime.WorldGateway {
    private final WorldSessionService sessions;
    private final StudioEntryRequests requests;
    private final WorldRealtime world;

    private record Parts(
            WorldSessionService sessions,
            WorldClientService client,
            com.jeeklee.loft.world.application.service.WorldNavigationService entries,
            WorldClientDeliveryAdapter delivery,
            WorldRealtime world) {}

    WorldGateway(
            WorldRealtime world,
            ParticipantProfiles profiles,
            WorldBlocks blocks,
            RealtimeConnections connections,
            SocketCommandThrottle queries,
            SocketCommandThrottle joins,
            InboundBudget budget,
            StudioEntryRequests entries,
            com.jeeklee.loft.social.application.port.FriendVisits friends,
            OwnStudios own,
            com.jeeklee.loft.studio.application.service.StudioEventService gatherings) {
        this(
                parts(world, profiles, blocks, connections, entries, friends, own, gatherings),
                connections,
                queries,
                joins,
                budget,
                entries);
    }

    private WorldGateway(
            Parts parts,
            RealtimeConnections connections,
            SocketCommandThrottle queries,
            SocketCommandThrottle joins,
            InboundBudget budget,
            StudioEntryRequests entries) {
        super(parts.sessions(), parts.client(), parts.entries(), parts.delivery(), connections, queries, joins, budget);
        sessions = parts.sessions();
        requests = entries;
        world = parts.world();
    }

    private static Parts parts(
            WorldRealtime world,
            ParticipantProfiles profiles,
            WorldBlocks blocks,
            RealtimeConnections connections,
            StudioEntryRequests entries,
            com.jeeklee.loft.social.application.port.FriendVisits friends,
            OwnStudios own,
            com.jeeklee.loft.studio.application.service.StudioEventService gatherings) {
        var delivery = new WorldClientDeliveryAdapter(
                world.delivery(), connections, new com.jeeklee.loft.shared.support.realtime.RealtimeOutboundRegistry());
        var sessions = new WorldSessionService(world.execution(), profiles, blocks, delivery);
        sessions.afterPropertiesSet();
        return new Parts(
                sessions,
                new WorldClientService(new WorldFacade(world.execution()), delivery),
                entries.gatewayService(world.execution(), delivery, friends, own, gatherings),
                delivery,
                world);
    }

    @Override
    public void opened(org.springframework.web.socket.WebSocketSession socket) {
        String user = RealtimeSessionAttributes.userId(socket);
        if (user != null)
            world.outbound().open(socket, new com.jeeklee.loft.world.domain.model.common.ParticipantId(user));
    }

    void afterPropertiesSet() {}

    void destroy() {
        requests.close();
    }

    void onUserDeleted(com.jeeklee.loft.identity.application.event.UserDeletedEvent event) {
        new com.jeeklee.loft.world.api.event.WorldIdentityEvents(sessions)
                .deleted(new com.jeeklee.loft.world.api.event.WorldIdentityEvents.User(event.userIdValue()), null);
    }

    void onNicknameChanged(com.jeeklee.loft.identity.application.event.NicknameChangedEvent event) {
        new com.jeeklee.loft.world.api.event.WorldIdentityEvents(sessions)
                .nickname(new com.jeeklee.loft.world.api.event.WorldIdentityEvents.User(event.userIdValue()), null);
    }

    void onAvatarChanged(com.jeeklee.loft.identity.application.event.AvatarChangedEvent event) {
        new com.jeeklee.loft.world.api.event.WorldIdentityEvents(sessions)
                .avatar(new com.jeeklee.loft.world.api.event.WorldIdentityEvents.User(event.userIdValue()), null);
    }
}
