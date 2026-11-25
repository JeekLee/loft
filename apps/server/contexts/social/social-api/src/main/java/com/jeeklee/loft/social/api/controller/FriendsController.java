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
    private final SocialService socialService;
    private final HttpServletRequest httpServletRequest;

    private UserId me() {
        var p = httpServletRequest.getUserPrincipal();
        if (p == null) throw ExceptionCreator.create(CommonErrorCode.UNAUTHENTICATED);
        return UserId.of(p.getName());
    }

    public FriendsResponses.ListView list() {
        return FriendsResponses.ListView.of(socialService.list(me()));
    }

    public ResponseEntity<FriendRequests.Result> send(FriendRequests.Create body) {
        var result = socialService.send(me(), body.userId() == null ? null : new UserId(body.userId()), body.handle());
        return ResponseEntity.status(result.created() ? 201 : 200).body(new FriendRequests.Result(result.result()));
    }

    public void accept(UUID userId) {
        socialService.accept(me(), new UserId(userId));
    }

    public void decline(UUID userId) {
        socialService.decline(me(), new UserId(userId));
    }

    public void cancel(UUID userId) {
        socialService.cancel(me(), new UserId(userId));
    }

    public void unfriend(UUID userId) {
        socialService.unfriend(me(), new UserId(userId));
    }

    public FriendRequests.Settings settings() {
        return new FriendRequests.Settings(socialService.settings(me()));
    }

    public FriendRequests.Settings settings(FriendRequests.Settings body) {
        socialService.settings(me(), body.acceptsRequests());
        return settings();
    }
}
