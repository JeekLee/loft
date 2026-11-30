package com.jeeklee.loft.social.infrastructure.repository;

import com.jeeklee.loft.shared.lock.LockNamespace;
import com.jeeklee.loft.shared.support.concurrency.PgAdvisoryLocks;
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
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Repository;

@Repository
@RequiredArgsConstructor
class SocialRepositoryImpl implements SocialRepository {
    private final JPAQueryFactory JPAQueryFactory;
    private final EntityManager entityManager;
    private final JpaSocialFriendshipRepository jpaSocialFriendshipRepository;
    private final PgAdvisoryLocks pgAdvisoryLocks;

    @Override
    public void lock() {
        pgAdvisoryLocks.lock(LockNamespace.SOCIAL, "global");
    }

    @Override
    public Set<UserId> friends(UserId me) {
        var f = QSocialFriendshipJpaEntity.socialFriendshipJpaEntity;
        var other = new CaseBuilder()
                .when(f.id.userLow.eq(me.value()))
                .then(f.id.userHigh)
                .otherwise(f.id.userLow);
        return new LinkedHashSet<>(JPAQueryFactory.select(other)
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
        return JPAQueryFactory.selectOne()
                        .from(f)
                        .where(f.id.userLow.eq(low(a, b)), f.id.userHigh.eq(high(a, b)))
                        .fetchFirst()
                != null;
    }

    @Override
    public Optional<Instant> friendshipStartedAt(UserId a, UserId b) {
        var f = QSocialFriendshipJpaEntity.socialFriendshipJpaEntity;
        return Optional.ofNullable(JPAQueryFactory.select(f.createdAt)
                .from(f)
                .where(f.id.userLow.eq(low(a, b)), f.id.userHigh.eq(high(a, b)))
                .fetchFirst());
    }

    @Override
    public List<FriendRequest> requests(UserId me) {
        var r = QSocialFriendRequestJpaEntity.socialFriendRequestJpaEntity;
        // Project fresh rows: native upserts must be visible even inside the same persistence context.
        return JPAQueryFactory.select(r.id.requesterId, r.id.addresseeId, r.status, r.createdAt)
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
        return Optional.ofNullable(JPAQueryFactory.select(s.acceptsRequests)
                        .from(s)
                        .where(s.userId.eq(me.value()))
                        .fetchFirst())
                .orElse(true);
    }

    @Override
    public void settings(UserId me, boolean accepts) {
        jpaSocialFriendshipRepository.settings(me, accepts);
    }

    @Override
    public void request(FriendRequest r) {
        jpaSocialFriendshipRepository.request(r);
    }

    @Override
    public void befriend(UserId a, UserId b, Instant at) {
        jpaSocialFriendshipRepository.befriend(a, b, at);
    }

    @Override
    public void removeRequest(UserId from, UserId to) {
        var r = QSocialFriendRequestJpaEntity.socialFriendRequestJpaEntity;
        JPAQueryFactory.delete(r)
                .where(r.id.requesterId.eq(from.value()), r.id.addresseeId.eq(to.value()))
                .execute();
    }

    @Override
    public boolean unfriend(UserId a, UserId b) {
        var f = QSocialFriendshipJpaEntity.socialFriendshipJpaEntity;
        return JPAQueryFactory.delete(f)
                        .where(f.id.userLow.eq(low(a, b)), f.id.userHigh.eq(high(a, b)))
                        .execute()
                > 0;
    }

    @Override
    public void forget(UserId me) {
        var r = QSocialFriendRequestJpaEntity.socialFriendRequestJpaEntity;
        var f = QSocialFriendshipJpaEntity.socialFriendshipJpaEntity;
        var s = QSocialSettingsJpaEntity.socialSettingsJpaEntity;
        JPAQueryFactory.delete(r)
                .where(r.id.requesterId.eq(me.value()).or(r.id.addresseeId.eq(me.value())))
                .execute();
        JPAQueryFactory.delete(f)
                .where(f.id.userLow.eq(me.value()).or(f.id.userHigh.eq(me.value())))
                .execute();
        JPAQueryFactory.delete(s).where(s.userId.eq(me.value())).execute();
    }
}
