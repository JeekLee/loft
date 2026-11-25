package com.jeeklee.loft.social.api.controller;

import com.jeeklee.loft.shared.exception.*;
import com.jeeklee.loft.social.api.api.FriendsApi;
import com.jeeklee.loft.social.api.request.FriendRequests;
import com.jeeklee.loft.social.api.response.FriendsResponses;
import com.jeeklee.loft.social.application.service.*;
import com.jeeklee.loft.social.domain.model.common.UserId;
import jakarta.servlet.http.HttpServletRequest;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequiredArgsConstructor
public class FriendsController implements FriendsApi {
    private final SocialService social;
    private final HttpServletRequest request;

    private UserId me() {
        var p = request.getUserPrincipal();
        if (p == null) throw ExceptionCreator.create(CommonErrorCode.UNAUTHENTICATED);
        return UserId.of(p.getName());
    }

    public FriendsResponses.ListView list() {
        return FriendsResponses.ListView.of(social.list(me()));
    }

    public ResponseEntity<FriendRequests.Result> send(FriendRequests.Create body) {
        var result = social.send(me(), body.userId() == null ? null : new UserId(body.userId()), body.handle());
        return ResponseEntity.status(result.created() ? 201 : 200).body(new FriendRequests.Result(result.result()));
    }

    public void accept(UUID userId) {
        social.accept(me(), new UserId(userId));
    }

    public void decline(UUID userId) {
        social.decline(me(), new UserId(userId));
    }

    public void cancel(UUID userId) {
        social.cancel(me(), new UserId(userId));
    }

    public void unfriend(UUID userId) {
        social.unfriend(me(), new UserId(userId));
    }

    public FriendRequests.Settings settings() {
        return new FriendRequests.Settings(social.settings(me()));
    }

    public FriendRequests.Settings settings(FriendRequests.Settings body) {
        social.settings(me(), body.acceptsRequests());
        return settings();
    }
}
