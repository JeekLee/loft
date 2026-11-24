package com.jeeklee.loft.social.infrastructure.repository;

import com.jeeklee.loft.shared.lock.LockNamespace;
import com.jeeklee.loft.shared.setting.database.lock.PgAdvisoryLocks;
import com.jeeklee.loft.social.application.repository.SocialRepository;
import com.jeeklee.loft.social.domain.model.common.UserId;
import com.jeeklee.loft.social.domain.model.request.FriendRequest;
import com.jeeklee.loft.social.infrastructure.entity.*;
import com.jeeklee.loft.social.infrastructure.mapper.SocialEntityMapper;
import com.jeeklee.loft.social.infrastructure.repository.jpa.JpaSocialFriendshipRepository;
import com.querydsl.core.types.dsl.CaseBuilder;
import com.querydsl.jpa.impl.JPAQueryFactory;
import jakarta.persistence.EntityManager;
import java.time.Instant;
import java.util.*;
import org.springframework.stereotype.Repository;

@Repository
class SocialRepositoryImpl implements SocialRepository {
    private final JPAQueryFactory query;
    private final PgAdvisoryLocks locks;
    private final EntityManager entityManager;
    private final JpaSocialFriendshipRepository jpa;

    SocialRepositoryImpl(
            JPAQueryFactory query,
            EntityManager entityManager,
            JpaSocialFriendshipRepository jpa,
            PgAdvisoryLocks locks) {
        this.query = query;
        this.locks = locks;
        this.entityManager = entityManager;
        this.jpa = jpa;
    }

    @Override
    public void lock() {
        locks.lock(LockNamespace.SOCIAL, "global");
    }

    @Override
    public Set<UserId> friends(UserId me) {
        var f = QSocialFriendshipJpaEntity.socialFriendshipJpaEntity;
        var other = new CaseBuilder()
                .when(f.id.userLow.eq(me.value()))
                .then(f.id.userHigh)
                .otherwise(f.id.userLow);
        return new LinkedHashSet<>(query
                .select(other)
                .from(f)
                .where(f.id.userLow.eq(me.value()).or(f.id.userHigh.eq(me.value())))
                .orderBy(f.createdAt.asc(), other.asc())
                .fetch()
                .stream()
                .map(UserId::new)
                .toList());
    }

    private static UUID low(UserId a, UserId b) {
        // Canonical UUID text order matches PostgreSQL UUID order, unlike UUID.compareTo's signed longs.
        return a.toString().compareTo(b.toString()) < 0 ? a.value() : b.value();
    }

    private static UUID high(UserId a, UserId b) {
        return low(a, b).equals(a.value()) ? b.value() : a.value();
    }

    @Override
    public boolean areFriends(UserId a, UserId b) {
        var f = QSocialFriendshipJpaEntity.socialFriendshipJpaEntity;
        return query.selectOne()
                        .from(f)
                        .where(f.id.userLow.eq(low(a, b)), f.id.userHigh.eq(high(a, b)))
                        .fetchFirst()
                != null;
    }

    @Override
    public List<FriendRequest> requests(UserId me) {
        var r = QSocialFriendRequestJpaEntity.socialFriendRequestJpaEntity;
        // Project fresh rows: native upserts must be visible even inside the same persistence context.
        return query
                .select(r.id.requesterId, r.id.addresseeId, r.status, r.createdAt)
                .from(r)
                .where(r.id.requesterId.eq(me.value()).or(r.id.addresseeId.eq(me.value())))
                .orderBy(r.createdAt.asc(), r.id.requesterId.asc(), r.id.addresseeId.asc())
                .fetch()
                .stream()
                .map(t -> SocialEntityMapper.toDomain(new SocialFriendRequestJpaEntity(
                        new SocialFriendRequestJpaKey(
                                Objects.requireNonNull(t.get(r.id.requesterId)),
                                Objects.requireNonNull(t.get(r.id.addresseeId))),
                        Objects.requireNonNull(t.get(r.status)),
                        Objects.requireNonNull(t.get(r.createdAt)))))
                .toList();
    }

    @Override
    public boolean accepts(UserId me) {
        var s = QSocialSettingsJpaEntity.socialSettingsJpaEntity;
        return Optional.ofNullable(query.select(s.acceptsRequests)
                        .from(s)
                        .where(s.userId.eq(me.value()))
                        .fetchFirst())
                .orElse(true);
    }

    @Override
    public void settings(UserId me, boolean accepts) {
        jpa.settings(me, accepts);
    }

    @Override
    public void request(FriendRequest r) {
        jpa.request(r);
    }

    @Override
    public void befriend(UserId a, UserId b, Instant at) {
        jpa.befriend(a, b, at);
    }

    @Override
    public void removeRequest(UserId from, UserId to) {
        var r = QSocialFriendRequestJpaEntity.socialFriendRequestJpaEntity;
        query.delete(r)
                .where(r.id.requesterId.eq(from.value()), r.id.addresseeId.eq(to.value()))
                .execute();
    }

    @Override
    public boolean unfriend(UserId a, UserId b) {
        var f = QSocialFriendshipJpaEntity.socialFriendshipJpaEntity;
        return query.delete(f)
                        .where(f.id.userLow.eq(low(a, b)), f.id.userHigh.eq(high(a, b)))
                        .execute()
                > 0;
    }

    @Override
    public void forget(UserId me) {
        var r = QSocialFriendRequestJpaEntity.socialFriendRequestJpaEntity;
        var f = QSocialFriendshipJpaEntity.socialFriendshipJpaEntity;
        var s = QSocialSettingsJpaEntity.socialSettingsJpaEntity;
        query.delete(r)
                .where(r.id.requesterId.eq(me.value()).or(r.id.addresseeId.eq(me.value())))
                .execute();
        query.delete(f)
                .where(f.id.userLow.eq(me.value()).or(f.id.userHigh.eq(me.value())))
                .execute();
        query.delete(s).where(s.userId.eq(me.value())).execute();
    }
}
