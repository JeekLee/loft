package com.jeeklee.loft.social.infrastructure.repository.jpa.custom.impl;

import com.jeeklee.loft.social.domain.model.common.UserId;
import com.jeeklee.loft.social.domain.model.request.FriendRequest;
import com.jeeklee.loft.social.infrastructure.repository.jpa.custom.JpaSocialFriendshipRepositoryCustom;
import jakarta.persistence.EntityManager;
import java.time.Instant;

/** Native upserts also work when a caller has not acquired the social advisory lock. */
public class JpaSocialFriendshipRepositoryCustomImpl implements JpaSocialFriendshipRepositoryCustom {
    private final EntityManager entityManager;

    public JpaSocialFriendshipRepositoryCustomImpl(EntityManager entityManager) {
        this.entityManager = entityManager;
    }

    @Override
    public void settings(UserId me, boolean accepts) {
        // PostgreSQL ON CONFLICT atomically inserts or replaces only the settings flag.
        entityManager
                .createNativeQuery(
                        "INSERT INTO loft.social_settings(user_id,accepts_requests) VALUES (?1,?2) ON CONFLICT(user_id) DO UPDATE SET accepts_requests=EXCLUDED.accepts_requests")
                .setParameter(1, me.value())
                .setParameter(2, accepts)
                .executeUpdate();
    }

    @Override
    public void request(FriendRequest request) {
        // PostgreSQL ON CONFLICT changes status while preserving the first request timestamp.
        entityManager
                .createNativeQuery(
                        "INSERT INTO loft.social_friend_requests(requester_id,addressee_id,status,created_at) VALUES (?1,?2,?3,?4) ON CONFLICT(requester_id,addressee_id) DO UPDATE SET status=EXCLUDED.status")
                .setParameter(1, request.requester().value())
                .setParameter(2, request.addressee().value())
                .setParameter(3, request.status().name())
                .setParameter(4, request.createdAt())
                .executeUpdate();
    }

    @Override
    public void befriend(UserId a, UserId b, Instant at) {
        // PostgreSQL UUID LEAST/GREATEST and ON CONFLICT keep canonical pairs and the first friendship timestamp.
        entityManager
                .createNativeQuery(
                        "INSERT INTO loft.social_friendships(user_low,user_high,created_at) VALUES (LEAST(cast(?1 as uuid),cast(?2 as uuid)),GREATEST(cast(?1 as uuid),cast(?2 as uuid)),?3) ON CONFLICT DO NOTHING")
                .setParameter(1, a.value())
                .setParameter(2, b.value())
                .setParameter(3, at)
                .executeUpdate();
    }
}
