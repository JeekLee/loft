package com.jeeklee.loft.api.realtime;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

import com.jeeklee.loft.api.config.FeatureProperties;
import com.jeeklee.loft.protocol.v1.ServerMessage;
import com.jeeklee.loft.studio.application.event.StudioAnnouncementsChanged;
import com.jeeklee.loft.studio.domain.model.StudioId;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

class WorldAnnouncementPusherTest {
    @Test
    void sendsDirectStudioSpecificHintWithoutWorldState() {
        var world = mock(WorldRuntime.class);
        var outbound = mock(WorldOutbound.class);
        when(world.outbound()).thenReturn(outbound);
        new WorldAnnouncementPusher(world, new FeatureProperties(true, true, true, false, true))
                .changed(new StudioAnnouncementsChanged(new StudioId("room")));
        var message = ArgumentCaptor.forClass(ServerMessage.class);
        verify(outbound).toAll(message.capture());
        assertThat(message.getValue().getSeq()).isZero();
        assertThat(message.getValue().getStudioAnnouncementsChanged().getStudioId())
                .isEqualTo("room");
        assertThat(message.getValue().hasScope()).isFalse();
    }

    @Test
    void flagOffNeverQueuesAHint() {
        var world = mock(WorldRuntime.class);
        new WorldAnnouncementPusher(world, new FeatureProperties(false, false, false, false, false))
                .changed(new StudioAnnouncementsChanged(new StudioId("room")));
        verifyNoInteractions(world);
    }
}
