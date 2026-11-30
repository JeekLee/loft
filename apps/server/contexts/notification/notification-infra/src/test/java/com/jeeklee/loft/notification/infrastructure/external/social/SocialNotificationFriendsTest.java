package com.jeeklee.loft.notification.infrastructure.external.social;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

import com.jeeklee.loft.social.api.internal.NotificationSocial;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class SocialNotificationFriendsTest {
    @Test
    void preservesDetachedMembershipCopyAndCurrentBlockRead() {
        var social = mock(NotificationSocial.class);
        var user = UUID.randomUUID();
        var friend = UUID.randomUUID();
        when(social.friendsOf(user)).thenReturn(Set.of(friend));
        when(social.blockedEitherWay(user, friend)).thenReturn(true);
        var generation = java.time.Instant.parse("2026-11-29T00:00:00Z");
        when(social.friendshipStartedAt(user, friend)).thenReturn(java.util.Optional.of(generation));
        var adapter = new SocialNotificationFriends(social);
        var friends = adapter.friendsOf(user);
        assertThat(friends).containsExactly(friend);
        friends.clear();
        assertThat(adapter.friendsOf(user)).containsExactly(friend);
        assertThat(adapter.blockedEitherWay(user, friend)).isTrue();
        assertThat(adapter.friendshipStartedAt(user, friend)).contains(generation);
        when(social.friendshipStartedAt(user, friend)).thenReturn(java.util.Optional.empty());
        assertThat(adapter.friendshipStartedAt(user, friend)).isEmpty();
    }
}
