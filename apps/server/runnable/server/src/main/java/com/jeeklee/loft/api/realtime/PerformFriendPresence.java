package com.jeeklee.loft.api.realtime;

import com.jeeklee.loft.playback.application.event.PerformEnded;
import com.jeeklee.loft.playback.application.event.PerformStarted;
import com.jeeklee.loft.social.application.service.SocialService;
import com.jeeklee.loft.social.domain.model.common.UserId;
import org.springframework.context.event.EventListener;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;

/**
 * M22 R20a (#557): playback's perform events drop the cached friend presence that shows the perform, so the friends
 * list the web refetches on the perform push already has it. Runs first on the perform-stage-events thread, before the
 * notification listener stores and pushes the item; the world changed the stage before this event, so the next lookup
 * sees it. Memory only, no I/O. A failure is logged and swallowed (final review serverB m1): an exception would abort
 * the multicast and skip the alert listeners, while a missed eviction only costs at most 5 s of a stale friends row.
 */
@Component
class PerformFriendPresence {
    private static final System.Logger LOG = System.getLogger(PerformFriendPresence.class.getName());
    private final SocialService social;

    PerformFriendPresence(SocialService social) {
        this.social = social;
    }

    @EventListener
    @Order(Ordered.HIGHEST_PRECEDENCE)
    public void started(PerformStarted e) {
        try {
            social.performStarted(new UserId(e.performerId().uuid()));
        } catch (RuntimeException ex) {
            LOG.log(System.Logger.Level.WARNING, "Friend presence eviction failed for a perform start", ex);
        }
    }

    @EventListener
    @Order(Ordered.HIGHEST_PRECEDENCE)
    public void ended(PerformEnded e) {
        try {
            social.performEnded(e.studioId());
        } catch (RuntimeException ex) {
            LOG.log(System.Logger.Level.WARNING, "Friend presence eviction failed for a perform end", ex);
        }
    }
}
