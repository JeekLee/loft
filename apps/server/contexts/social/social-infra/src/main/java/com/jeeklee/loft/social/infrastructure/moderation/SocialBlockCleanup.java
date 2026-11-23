package com.jeeklee.loft.social.infrastructure.moderation;

import com.jeeklee.loft.moderation.application.event.UserBlocked;
import com.jeeklee.loft.social.application.service.SocialService;
import com.jeeklee.loft.social.domain.model.common.UserId;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;

/** Synchronous event listener: friendship and both requests disappear in the blocking transaction. */
@Component
class SocialBlockCleanup {
    private final SocialService social;

    SocialBlockCleanup(SocialService social) {
        this.social = social;
    }

    @EventListener
    void blocked(UserBlocked e) {
        social.blocked(UserId.of(e.blocker().value()), UserId.of(e.blocked().value()));
    }
}
