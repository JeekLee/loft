package com.jeeklee.loft.social.api.controller;

import com.jeeklee.loft.shared.exception.*;
import com.jeeklee.loft.shared.support.security.annotation.CurrentUserId;
import com.jeeklee.loft.social.api.api.FriendsApi;
import com.jeeklee.loft.social.api.request.FriendRequests;
import com.jeeklee.loft.social.api.response.FriendsResponses;
import com.jeeklee.loft.social.application.service.*;
import com.jeeklee.loft.social.domain.model.common.UserId;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequiredArgsConstructor
public class FriendsController implements FriendsApi {
    private final SocialService socialService;

    private UserId me(String callerId) {
        return UserId.of(callerId);
    }

    public FriendsResponses.ListView list(@CurrentUserId String callerId) {
        return FriendsResponses.ListView.of(socialService.list(me(callerId)));
    }

    public ResponseEntity<FriendRequests.Result> send(@CurrentUserId String callerId, FriendRequests.Create body) {
        var result = socialService.send(
                me(callerId), body.userId() == null ? null : new UserId(body.userId()), body.handle());
        return ResponseEntity.status(result.created() ? 201 : 200).body(new FriendRequests.Result(result.result()));
    }

    public void accept(@CurrentUserId String callerId, UUID userId) {
        socialService.accept(me(callerId), new UserId(userId));
    }

    public void decline(@CurrentUserId String callerId, UUID userId) {
        socialService.decline(me(callerId), new UserId(userId));
    }

    public void cancel(@CurrentUserId String callerId, UUID userId) {
        socialService.cancel(me(callerId), new UserId(userId));
    }

    public void unfriend(@CurrentUserId String callerId, UUID userId) {
        socialService.unfriend(me(callerId), new UserId(userId));
    }

    public FriendRequests.Settings settings(@CurrentUserId String callerId) {
        return new FriendRequests.Settings(socialService.settings(me(callerId)));
    }

    public FriendRequests.Settings settings(@CurrentUserId String callerId, FriendRequests.Settings body) {
        socialService.settings(me(callerId), body.acceptsRequests());
        return settings(callerId);
    }
}
