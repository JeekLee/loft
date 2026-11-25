package com.jeeklee.loft.notification.infrastructure.listener;

import com.jeeklee.loft.notification.application.service.FriendPerformAlerts;
import com.jeeklee.loft.playback.application.event.PerformEnded;
import com.jeeklee.loft.playback.application.event.PerformStarted;
import lombok.RequiredArgsConstructor;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;

/**
 * Playback's perform events → friend perform alerts (M22 R16–R19). They arrive on playback's perform-event thread,
 * outside any transaction and outside the channel lock; each runs in its own transaction and pushes after commit.
 */
@Component
@RequiredArgsConstructor
class PerformNotificationSource {
    private static final System.Logger LOG = System.getLogger(PerformNotificationSource.class.getName());
    private final FriendPerformAlerts friendPerformAlerts;

    @EventListener
    public void started(PerformStarted e) {
        friendPerformAlerts.started(
                e.studioId(), e.itemId().value(), e.performerId().uuid());
    }

    /**
     * M22 R19: a failed end would leave "작업실로 가기" on an ended perform until the next boot sweep, so it is tried
     * once more, at once, on this event thread (each attempt its own transaction; never on the playback path). A
     * second failure reaches the publisher's log; the boot sweep stays the backstop.
     */
    @EventListener
    public void ended(PerformEnded e) {
        try {
            friendPerformAlerts.ended(e.itemId().value());
        } catch (RuntimeException first) {
            LOG.log(System.Logger.Level.WARNING, "Ending perform alerts failed once; retrying", first);
            friendPerformAlerts.ended(e.itemId().value());
        }
    }
}
