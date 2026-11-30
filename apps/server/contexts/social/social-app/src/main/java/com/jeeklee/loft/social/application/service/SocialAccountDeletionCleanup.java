package com.jeeklee.loft.social.application.service;

import com.jeeklee.loft.social.domain.model.common.UserId;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

@Service
@RequiredArgsConstructor
public class SocialAccountDeletionCleanup {
    private final SocialService socialService;

    public void deleted(String userId) {
        socialService.forget(UserId.of(userId));
    }
}
