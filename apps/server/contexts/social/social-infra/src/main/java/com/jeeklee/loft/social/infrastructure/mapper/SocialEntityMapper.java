package com.jeeklee.loft.social.infrastructure.mapper;

import com.jeeklee.loft.social.domain.model.common.UserId;
import com.jeeklee.loft.social.domain.model.request.FriendRequest;
import com.jeeklee.loft.social.infrastructure.entity.SocialFriendRequestJpaEntity;

public final class SocialEntityMapper {
    private SocialEntityMapper() {}

    public static FriendRequest toDomain(SocialFriendRequestJpaEntity row) {
        return new FriendRequest(
                new UserId(row.id().requesterId()),
                new UserId(row.id().addresseeId()),
                FriendRequest.Status.valueOf(row.status()),
                row.createdAt());
    }
}
