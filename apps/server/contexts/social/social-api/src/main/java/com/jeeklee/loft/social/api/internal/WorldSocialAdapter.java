package com.jeeklee.loft.social.api.internal;

import com.jeeklee.loft.social.application.port.FriendVisits;
import com.jeeklee.loft.social.application.service.*;
import java.util.Set;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
public class WorldSocialAdapter implements WorldSocial {
    private final BlockService blockService;
    private final SocialService socialService;

    @Override
    public Set<String> blockedBy(String user) {
        return blockService.blockedUserIds(user);
    }

    @Override
    public Visit visit(String user, String friend) {
        return switch (socialService.studioToVisitForWorld(user, friend)) {
            case FriendVisits.Studio target -> new Visit(target.studioId(), null, null, null);
            case FriendVisits.Refused refusal ->
                new Visit(
                        null,
                        refusal.reason().code(),
                        refusal.reason().message(),
                        refusal.reason().type());
        };
    }
}
