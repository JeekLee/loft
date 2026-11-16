package com.jeeklee.loft.notification.infrastructure.playback;

import com.jeeklee.loft.notification.application.service.FriendPerformAlerts;
import com.jeeklee.loft.playback.application.event.PerformEnded;
import com.jeeklee.loft.playback.application.event.PerformStarted;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;

/**
 * Playback's perform events → friend perform alerts (M22 R16–R19). They arrive on playback's perform-event thread,
 * outside any transaction and outside the channel lock; each runs in its own transaction and pushes after commit.
 */
@Component
class PerformNotificationSource {
    private final FriendPerformAlerts alerts;

    PerformNotificationSource(FriendPerformAlerts alerts) {
        this.alerts = alerts;
    }

    @EventListener
    public void started(PerformStarted e) {
        alerts.started(e.studioId(), e.itemId().value(), e.performerId().uuid());
    }

    @EventListener
    public void ended(PerformEnded e) {
        alerts.ended(e.itemId().value());
    }
}
