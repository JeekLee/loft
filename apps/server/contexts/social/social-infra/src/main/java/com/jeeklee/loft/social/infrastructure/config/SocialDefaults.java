package com.jeeklee.loft.social.infrastructure.config;

import com.jeeklee.loft.social.application.port.*;
import java.util.*;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.context.annotation.*;

@Configuration
public class SocialDefaults {
    @Bean
    @ConditionalOnMissingBean(FriendPresence.class)
    FriendPresence offlineFriends() {
        return ids -> {
            var result = new HashMap<com.jeeklee.loft.social.domain.model.common.UserId, FriendPresence.Presence>();
            ids.forEach(id -> result.put(id, FriendPresence.Presence.offline()));
            return Map.copyOf(result);
        };
    }

    @Bean
    @ConditionalOnMissingBean(FriendNotifier.class)
    FriendNotifier silentFriends() {
        return (users, kind) -> {};
    }
}
