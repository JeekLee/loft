package com.jeeklee.loft.social.application.service;

import static org.assertj.core.api.Assertions.*;

import com.jeeklee.loft.social.domain.model.common.UserId;
import java.util.*;
import org.junit.jupiter.api.Test;

class FriendshipQueriesTest {
    @Test
    void answersBothDirectionsOfASymmetricFriendship() {
        var repo = new SocialServiceTest.Memory();
        UserId a = new UserId(UUID.randomUUID()), b = new UserId(UUID.randomUUID()), c = new UserId(UUID.randomUUID());
        repo.friends.put(a, new HashSet<>(Set.of(b)));
        repo.friends.put(b, new HashSet<>(Set.of(a)));
        var queries = new FriendshipQueries(new FriendshipQueriesTransactions(repo));
        assertThat(queries.areFriends(a, b)).isTrue();
        assertThat(queries.areFriends(b, a)).isTrue();
        assertThat(queries.areFriends(a, c)).isFalse();
        assertThat(queries.areFriends(a, a)).isFalse();
    }
}
