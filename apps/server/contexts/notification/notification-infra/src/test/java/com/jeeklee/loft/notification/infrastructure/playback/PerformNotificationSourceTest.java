package com.jeeklee.loft.notification.infrastructure.playback;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

import com.jeeklee.loft.notification.application.service.FriendPerformAlerts;
import com.jeeklee.loft.playback.application.event.PerformEnded;
import com.jeeklee.loft.playback.domain.model.channel.ItemId;
import java.time.Instant;
import org.junit.jupiter.api.Test;

/** M22 fix M2: a failed end is retried once, at once; a second failure surfaces (the boot sweep is the backstop). */
class PerformNotificationSourceTest {
    static final ItemId ITEM = new ItemId("0190a000-0000-7000-8000-000000000101");
    final FriendPerformAlerts alerts = mock(FriendPerformAlerts.class);
    final PerformNotificationSource source = new PerformNotificationSource(alerts);

    @Test
    void aTransientFailureIsRetriedOnce() {
        doThrow(new IllegalStateException("db blip")).doNothing().when(alerts).ended(ITEM.value());
        source.ended(new PerformEnded("studio", ITEM, Instant.EPOCH));
        verify(alerts, times(2)).ended(ITEM.value());
    }

    @Test
    void aSecondFailureIsNotRetriedAgain() {
        doThrow(new IllegalStateException("down")).when(alerts).ended(ITEM.value());
        assertThatThrownBy(() -> source.ended(new PerformEnded("studio", ITEM, Instant.EPOCH)))
                .hasMessage("down");
        verify(alerts, times(2)).ended(ITEM.value());
    }
}
