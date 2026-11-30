package com.jeeklee.loft.social.application.service;

import com.jeeklee.loft.social.domain.model.common.UserId;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

@Service
@RequiredArgsConstructor
public class SocialPresenceService {
    private final SocialTransactions socialTransactions;

    public void started(String performer) {
        socialTransactions.performStarted(UserId.of(performer));
    }

    public void ended(String studio) {
        socialTransactions.performEnded(studio);
    }
}
