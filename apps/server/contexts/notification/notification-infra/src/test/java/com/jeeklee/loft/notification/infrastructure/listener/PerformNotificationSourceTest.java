package com.jeeklee.loft.notification.infrastructure.listener;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

import com.jeeklee.loft.notification.application.service.FriendPerformAlerts;
import com.jeeklee.loft.playback.application.event.PerformEnded;
import java.time.Instant;
import org.junit.jupiter.api.Test;

/** M22 fix M2: a failed end is retried once, at once; a second failure surfaces (the boot sweep is the backstop). */
class PerformNotificationSourceTest {
    static final String ITEM = "0190a000-0000-7000-8000-000000000101";
    final FriendPerformAlerts alerts = mock(FriendPerformAlerts.class);
    final PerformNotificationSource source = new PerformNotificationSource(alerts);

    @Test
    void aTransientFailureIsRetriedOnce() {
        doThrow(new IllegalStateException("db blip")).doNothing().when(alerts).ended(ITEM);
        source.ended(PerformEnded.fromValues("studio", ITEM, Instant.EPOCH));
        verify(alerts, times(2)).ended(ITEM);
    }

    @Test
    void aSecondFailureIsNotRetriedAgain() {
        doThrow(new IllegalStateException("down")).when(alerts).ended(ITEM);
        assertThatThrownBy(() -> source.ended(PerformEnded.fromValues("studio", ITEM, Instant.EPOCH)))
                .hasMessage("down");
        verify(alerts, times(2)).ended(ITEM);
    }
}
