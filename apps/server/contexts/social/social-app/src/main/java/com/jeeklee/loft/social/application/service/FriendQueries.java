package com.jeeklee.loft.social.application.service;

import com.jeeklee.loft.social.domain.model.common.UserId;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

/** Converts adapter inputs before crossing the proxied transaction boundary (ADR-0038). */
@Service
@RequiredArgsConstructor
public class FriendQueries {
    private final FriendQueriesTransactions friendQueriesTransactions;

    public Set<UUID> friendsOfUser(UUID user) {
        return friendsOf(new UserId(user)).stream().map(UserId::value).collect(Collectors.toUnmodifiableSet());
    }

    public boolean blockedEitherWayUsers(UUID a, UUID b) {
        return blockedEitherWay(new UserId(a), new UserId(b));
    }

    public java.util.Optional<java.time.Instant> friendshipStartedAt(UUID a, UUID b) {
        return friendQueriesTransactions.friendshipStartedAt(new UserId(a), new UserId(b));
    }

    public Set<UserId> friendsOf(UserId user) {
        return friendQueriesTransactions.friendsOf(user);
    }

    public boolean blockedEitherWay(UserId a, UserId b) {
        return friendQueriesTransactions.blockedEitherWay(a, b);
    }
}
