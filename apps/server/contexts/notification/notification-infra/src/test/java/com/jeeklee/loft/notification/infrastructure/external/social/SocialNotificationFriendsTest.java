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
        var adapter = new SocialNotificationFriends(social);
        var friends = adapter.friendsOf(user);
        assertThat(friends).containsExactly(friend);
        friends.clear();
        assertThat(adapter.friendsOf(user)).containsExactly(friend);
        assertThat(adapter.blockedEitherWay(user, friend)).isTrue();
    }
}
