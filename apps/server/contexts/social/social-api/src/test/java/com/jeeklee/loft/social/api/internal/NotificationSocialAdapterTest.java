package com.jeeklee.loft.social.api.internal;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

import com.jeeklee.loft.social.application.service.FriendQueries;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class NotificationSocialAdapterTest {
    @Test
    void delegatesCurrentFriendshipAndBlockReadsWithoutChangingFailurePolicy() {
        var queries = mock(FriendQueries.class);
        var adapter = new NotificationSocialAdapter(queries);
        var user = UUID.randomUUID();
        var friend = UUID.randomUUID();
        when(queries.friendsOfUser(user)).thenReturn(Set.of(friend));
        when(queries.blockedEitherWayUsers(user, friend)).thenReturn(true);
        assertThat(adapter.friendsOf(user)).containsExactly(friend);
        assertThat(adapter.blockedEitherWay(user, friend)).isTrue();
        when(queries.friendsOfUser(user)).thenReturn(Set.of());
        assertThat(adapter.friendsOf(user)).isEmpty();
        var failure = new IllegalStateException("query unavailable");
        when(queries.blockedEitherWayUsers(user, friend)).thenThrow(failure);
        assertThatThrownBy(() -> adapter.blockedEitherWay(user, friend)).isSameAs(failure);
    }
}
