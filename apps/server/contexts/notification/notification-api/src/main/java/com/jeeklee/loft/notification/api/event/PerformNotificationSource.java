package com.jeeklee.loft.notification.api.event;

import com.jeeklee.loft.notification.application.service.FriendPerformAlerts;
import com.jeeklee.loft.shared.support.event.DeliveryContext;
import com.jeeklee.loft.shared.support.event.IntegrationEventListener;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/**
 * Accepted world stage facts → friend perform alerts (M22 R16–R19), after social presence completion.
 * The best-effort worker is outside the actor/channel lock; each app call retains its own transaction and after-commit push.
 */
@Component
@RequiredArgsConstructor
public class PerformNotificationSource {
    private static final System.Logger LOG = System.getLogger(PerformNotificationSource.class.getName());
    private final FriendPerformAlerts friendPerformAlerts;

    public record Began(String studioId, String itemId, String performerId) {}

    public record Ended(String itemId) {}

    @IntegrationEventListener(
            value = "world.stage-began",
            consumer = "notification.stage-began",
            after = "social.stage-began")
    public void started(Began e, DeliveryContext context) {
        friendPerformAlerts.started(e.studioId(), e.itemId(), java.util.UUID.fromString(e.performerId()));
    }

    /**
     * M22 R19: a failed end would leave "작업실로 가기" on an ended perform until the next boot sweep, so it is tried
     * once more, at once, on this event thread (each attempt its own transaction; never on the playback path). A
     * second failure is recorded by best-effort delivery; the boot sweep stays the backstop.
     */
    @IntegrationEventListener(
            value = "world.stage-ended",
            consumer = "notification.stage-ended",
            after = "social.stage-ended")
    public void ended(Ended e, DeliveryContext context) {
        try {
            friendPerformAlerts.ended(e.itemId());
        } catch (RuntimeException first) {
            LOG.log(System.Logger.Level.WARNING, "Ending perform alerts failed once; retrying", first);
            friendPerformAlerts.ended(e.itemId());
        }
    }
}
