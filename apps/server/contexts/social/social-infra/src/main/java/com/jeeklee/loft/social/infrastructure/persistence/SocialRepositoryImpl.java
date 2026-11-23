package com.jeeklee.loft.social.infrastructure.persistence;

import com.jeeklee.loft.social.domain.model.common.UserId;
import com.jeeklee.loft.social.domain.model.request.FriendRequest;

import com.jeeklee.loft.social.application.repository.SocialRepository;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

@Repository
class SocialRepositoryImpl implements SocialRepository {
    private final JdbcTemplate jdbc;

    SocialRepositoryImpl(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public void lock() {
        jdbc.queryForList("SELECT pg_advisory_xact_lock(1397703500)");
    }

    public Set<UserId> friends(UserId me) {
        return new LinkedHashSet<>(jdbc.query(
                "SELECT CASE WHEN user_low=? THEN user_high ELSE user_low END AS id FROM loft.social_friendships WHERE user_low=? OR user_high=? ORDER BY created_at,id",
                (r, n) -> UserId.of(r.getString("id")),
                me.value(),
                me.value(),
                me.value()));
    }

    @Override
    public boolean areFriends(UserId a, UserId b) {
        return Boolean.TRUE.equals(jdbc.queryForObject(
                "SELECT EXISTS(SELECT 1 FROM loft.social_friendships WHERE user_low=LEAST(?::uuid,?::uuid) AND user_high=GREATEST(?::uuid,?::uuid))",
                Boolean.class,
                a.value(),
                b.value(),
                a.value(),
                b.value()));
    }

    public List<FriendRequest> requests(UserId me) {
        return jdbc.query(
                "SELECT * FROM loft.social_friend_requests WHERE requester_id=? OR addressee_id=? ORDER BY created_at,requester_id,addressee_id",
                (r, n) -> new FriendRequest(
                        UserId.of(r.getString("requester_id")),
                        UserId.of(r.getString("addressee_id")),
                        FriendRequest.Status.valueOf(r.getString("status")),
                        Objects.requireNonNull(r.getTimestamp("created_at")).toInstant()),
                me.value(),
                me.value());
    }

    public boolean accepts(UserId me) {
        return jdbc
                .query(
                        "SELECT accepts_requests FROM loft.social_settings WHERE user_id=?",
                        (r, n) -> r.getBoolean(1),
                        me.value())
                .stream()
                .findFirst()
                .orElse(true);
    }

    public void settings(UserId me, boolean accepts) {
        jdbc.update(
                "INSERT INTO loft.social_settings(user_id,accepts_requests) VALUES (?,?) ON CONFLICT(user_id) DO UPDATE SET accepts_requests=EXCLUDED.accepts_requests",
                me.value(),
                accepts);
    }

    public void request(FriendRequest r) {
        jdbc.update(
                "INSERT INTO loft.social_friend_requests(requester_id,addressee_id,status,created_at) VALUES (?,?,?,?) ON CONFLICT(requester_id,addressee_id) DO UPDATE SET status=EXCLUDED.status",
                r.requester().value(),
                r.addressee().value(),
                r.status().name(),
                Timestamp.from(r.createdAt()));
    }

    public void removeRequest(UserId from, UserId to) {
        jdbc.update(
                "DELETE FROM loft.social_friend_requests WHERE requester_id=? AND addressee_id=?",
                from.value(),
                to.value());
    }

    public void befriend(UserId a, UserId b, Instant at) {
        jdbc.update(
                "INSERT INTO loft.social_friendships(user_low,user_high,created_at) VALUES (LEAST(?::uuid,?::uuid),GREATEST(?::uuid,?::uuid),?) ON CONFLICT DO NOTHING",
                a.value(),
                b.value(),
                a.value(),
                b.value(),
                Timestamp.from(at));
    }

    public boolean unfriend(UserId a, UserId b) {
        return jdbc.update(
                        "DELETE FROM loft.social_friendships WHERE user_low=LEAST(?::uuid,?::uuid) AND user_high=GREATEST(?::uuid,?::uuid)",
                        a.value(),
                        b.value(),
                        a.value(),
                        b.value())
                > 0;
    }

    public void forget(UserId me) {
        jdbc.update(
                "DELETE FROM loft.social_friend_requests WHERE requester_id=? OR addressee_id=?",
                me.value(),
                me.value());
        jdbc.update("DELETE FROM loft.social_friendships WHERE user_low=? OR user_high=?", me.value(), me.value());
        jdbc.update("DELETE FROM loft.social_settings WHERE user_id=?", me.value());
    }
}
