package com.jeeklee.loft.social.application.service;

import com.jeeklee.loft.social.application.dto.SocialView;
import com.jeeklee.loft.social.application.port.FriendVisits;
import com.jeeklee.loft.social.domain.model.common.UserId;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Service;

/** Converts adapter inputs before crossing the proxied transaction boundary (ADR-0038). */
@Service
@RequiredArgsConstructor
public class SocialService implements FriendVisits {
    private final SocialTransactions socialTransactions;

    public record Sent(String result, boolean created) {}

    public Sent sendForCaller(String me, @Nullable UUID id, @Nullable String handle) {
        return send(UserId.of(me), id == null ? null : new UserId(id), handle);
    }

    public SocialView listForCaller(String me) {
        return list(UserId.of(me));
    }

    public boolean settingsForCaller(String me) {
        return settings(UserId.of(me));
    }

    public void settingsForCaller(String me, boolean accepts) {
        settings(UserId.of(me), accepts);
    }

    public void acceptForCaller(String me, UUID other) {
        accept(UserId.of(me), new UserId(other));
    }

    public void declineForCaller(String me, UUID other) {
        decline(UserId.of(me), new UserId(other));
    }

    public void cancelForCaller(String me, UUID other) {
        cancel(UserId.of(me), new UserId(other));
    }

    public void unfriendForCaller(String me, UUID other) {
        unfriend(UserId.of(me), new UserId(other));
    }

    public Sent send(UserId me, @Nullable UserId id, @Nullable String handle) {
        return socialTransactions.send(me, id, handle);
    }

    public void accept(UserId me, UserId from) {
        socialTransactions.accept(me, from);
    }

    public void decline(UserId me, UserId from) {
        socialTransactions.decline(me, from);
    }

    public void cancel(UserId me, UserId to) {
        socialTransactions.cancel(me, to);
    }

    public void unfriend(UserId me, UserId other) {
        socialTransactions.unfriend(me, other);
    }

    public void blocked(UserId a, UserId b) {
        socialTransactions.blocked(a, b);
    }

    public void forget(UserId me) {
        socialTransactions.forget(me);
    }

    public boolean settings(UserId me) {
        return socialTransactions.settings(me);
    }

    public void settings(UserId me, boolean accepts) {
        socialTransactions.settings(me, accepts);
    }

    public SocialView list(UserId me) {
        return socialTransactions.list(me);
    }

    public void performStarted(UserId performer) {
        socialTransactions.performStarted(performer);
    }

    public void performEnded(String studioId) {
        socialTransactions.performEnded(studioId);
    }

    public FriendVisits.Result studioToVisitForWorld(String me, String friend) {
        return studioToVisit(UserId.of(me), UserId.of(friend));
    }

    public FriendVisits.Result studioToVisit(UserId me, UserId friendId) {
        return socialTransactions.studioToVisit(me, friendId);
    }
}
