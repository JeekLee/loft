package com.jeeklee.loft.api.realtime;

import com.jeeklee.loft.playback.application.event.PerformEnded;
import com.jeeklee.loft.playback.application.event.PerformStarted;
import com.jeeklee.loft.social.application.service.SocialService;
import com.jeeklee.loft.social.domain.model.UserId;
import org.springframework.context.event.EventListener;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;

/**
 * M22 R20a (#557): playback's perform events drop the cached friend presence that shows the perform, so the friends
 * list the web refetches on the perform push already has it. Runs first on playback's perform-event thread, before the
 * notification listener stores and pushes the item; the world already queued the stage change ahead of this event, so
 * the next lookup sees it. Memory only, no I/O.
 */
@Component
class PerformFriendPresence {
    private final SocialService social;

    PerformFriendPresence(SocialService social) {
        this.social = social;
    }

    @EventListener
    @Order(Ordered.HIGHEST_PRECEDENCE)
    public void started(PerformStarted e) {
        social.performStarted(new UserId(e.performerId().uuid()));
    }

    @EventListener
    @Order(Ordered.HIGHEST_PRECEDENCE)
    public void ended(PerformEnded e) {
        social.performEnded(e.studioId());
    }
}
