package com.jeeklee.loft.social.application.service;

import com.jeeklee.loft.social.domain.model.common.UserId;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

/** Converts adapter inputs before crossing the proxied transaction boundary (ADR-0038). */
@Service
@RequiredArgsConstructor
public class FriendshipQueries {
    private final FriendshipQueriesTransactions friendshipQueriesTransactions;

    public boolean areFriendsUsers(UUID a, UUID b) {
        return areFriends(new UserId(a), new UserId(b));
    }

    public boolean areFriends(UserId a, UserId b) {
        return friendshipQueriesTransactions.areFriends(a, b);
    }
}
