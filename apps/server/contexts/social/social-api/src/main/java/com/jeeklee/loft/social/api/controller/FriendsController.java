package com.jeeklee.loft.social.api.controller;

import com.jeeklee.loft.shared.exception.*;
import com.jeeklee.loft.shared.support.security.annotation.CurrentUserId;
import com.jeeklee.loft.social.api.api.FriendsApi;
import com.jeeklee.loft.social.api.request.FriendRequests;
import com.jeeklee.loft.social.api.response.FriendsResponses;
import com.jeeklee.loft.social.application.service.*;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequiredArgsConstructor
public class FriendsController implements FriendsApi {
    private final SocialService socialService;

    public FriendsResponses.ListView list(@CurrentUserId String callerId) {
        return FriendsResponses.ListView.of(socialService.listForCaller(callerId));
    }

    public ResponseEntity<FriendRequests.Result> send(@CurrentUserId String callerId, FriendRequests.Create body) {
        var result = socialService.sendForCaller(callerId, body.userId(), body.handle());
        return ResponseEntity.status(result.created() ? 201 : 200).body(new FriendRequests.Result(result.result()));
    }

    public void accept(@CurrentUserId String callerId, UUID userId) {
        socialService.acceptForCaller(callerId, userId);
    }

    public void decline(@CurrentUserId String callerId, UUID userId) {
        socialService.declineForCaller(callerId, userId);
    }

    public void cancel(@CurrentUserId String callerId, UUID userId) {
        socialService.cancelForCaller(callerId, userId);
    }

    public void unfriend(@CurrentUserId String callerId, UUID userId) {
        socialService.unfriendForCaller(callerId, userId);
    }

    public FriendRequests.Settings settings(@CurrentUserId String callerId) {
        return new FriendRequests.Settings(socialService.settingsForCaller(callerId));
    }

    public FriendRequests.Settings settings(@CurrentUserId String callerId, FriendRequests.Settings body) {
        socialService.settingsForCaller(callerId, body.acceptsRequests());
        return settings(callerId);
    }
}
