package com.jeeklee.loft.social.application.service;

import com.jeeklee.loft.social.application.dao.SocialDao;
import com.jeeklee.loft.social.domain.model.common.UserId;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Public read-only friendship queries for other BCs (M22: message's send policy, ADR-0030). Callers reach social
 * through this, never social's tables.
 */
@Service
public class FriendshipQueries {
    private final SocialDao reads;

    public FriendshipQueries(SocialDao reads) {
        this.reads = reads;
    }

    /** Whether {@code a} and {@code b} are friends right now (symmetric; never for a person and themself). */
    @Transactional(readOnly = true)
    public boolean areFriends(UserId a, UserId b) {
        return !a.equals(b) && reads.areFriends(a, b);
    }
}
