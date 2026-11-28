package com.jeeklee.loft.api.realtime;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.jeeklee.loft.identity.api.event.LegacyProfileEvents;
import com.jeeklee.loft.identity.application.event.*;
import com.jeeklee.loft.identity.domain.model.user.UserId;
import com.jeeklee.loft.shared.support.event.*;
import com.jeeklee.loft.social.api.event.LegacyBlockEvents;
import com.jeeklee.loft.studio.api.event.LegacyDirectoryEvents;
import com.jeeklee.loft.studio.application.event.*;
import com.jeeklee.loft.studio.domain.model.common.MemberId;
import com.jeeklee.loft.studio.domain.model.common.StudioName;
import com.jeeklee.loft.studio.domain.model.studio.*;
import com.jeeklee.loft.world.api.event.*;
import com.jeeklee.loft.world.application.port.StudioChanges;
import com.jeeklee.loft.world.application.service.WorldSessionService;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.context.support.StaticApplicationContext;

class WorldInboundEventsTest {
    private static final String USER = "0190f0f0-0000-7000-8000-000000000001";
    private static final String OTHER = "0190f0f0-0000-7000-8000-000000000002";

    @Test
    void legacyProducerBridgesReachExactlyOneIndependentWorldConsumerPerFact() {
        try (var application = new StaticApplicationContext()) {
            var mapper = new ObjectMapper();
            var registry = new EventRegistry(application, new EventJson(mapper));
            var sessions = mock(WorldSessionService.class);
            var blocks = mock(com.jeeklee.loft.world.application.service.WorldBlocks.class);
            var directory = mock(StudioChanges.class);
            registry.register(new WorldIdentityEvents(sessions));
            registry.register(new WorldBlockEvents(blocks));
            registry.register(new WorldDirectoryEvents(directory));
            var events = new InProcessIntegrationEvents(registry, mapper, Clock.systemUTC());
            var identity = new LegacyProfileEvents(events);
            identity.nickname(new NicknameChangedEvent(new UserId(USER), "name", "0001"));
            var avatar = mock(AvatarChangedEvent.class);
            when(avatar.userIdValue()).thenReturn(USER);
            identity.avatar(avatar);
            identity.deleted(new UserDeletedEvent(new UserId(USER)));
            verify(sessions, times(2)).profileChanged(USER);
            verify(sessions).removed(USER);
            var social = new LegacyBlockEvents(events);
            var blocker = com.jeeklee.loft.social.domain.model.common.UserId.of(USER);
            var blocked = com.jeeklee.loft.social.domain.model.common.UserId.of(OTHER);
            social.blocked(new com.jeeklee.loft.social.application.event.UserBlocked(blocker, blocked));
            social.unblocked(new com.jeeklee.loft.social.application.event.UserUnblocked(blocker, blocked));
            verify(blocks).blocked(USER, OTHER);
            verify(blocks).unblocked(USER, OTHER);
            var studios = new LegacyDirectoryEvents(events);
            studios.onLockChanged(new StudioLockChanged(new StudioId(USER), true, 1));
            studios.onAnnouncementsChanged(new StudioAnnouncementsChanged(new StudioId(USER)));
            studios.onDesignChanged(new StudioDesignChanged(new StudioId(USER)));
            studios.onReturned(new StudioReturned(
                    new StudioId(USER), new MemberId(OTHER), FloorSlot.of(2, 1), StudioName.of("room")));
            studios.onFloorAdded(new FloorAdded(new FloorNumber(3)));
            verify(directory, times(3)).refresh(USER);
            verify(directory).closed(USER);
            verify(directory).floorAdded("3");
            verifyNoMoreInteractions(sessions, blocks, directory);
            assertThat(registry.all()).hasSize(8);
            for (String name : List.of(
                    "identity.nickname-changed",
                    "identity.avatar-changed",
                    "identity.user-deleted",
                    "social.user-blocked",
                    "social.user-unblocked",
                    "studio.directory-changed",
                    "studio.directory-closed",
                    "studio.floor-added")) {
                assertThat(registry.forEvent(new EventEnvelope(UUID.randomUUID(), name, 1, Instant.EPOCH, null, null)))
                        .hasSize(1)
                        .allSatisfy(listener -> assertThat(
                                        listener.bean().getClass().getPackageName())
                                .isEqualTo("com.jeeklee.loft.world.api.event"));
            }
        }
    }
}
