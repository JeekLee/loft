package com.jeeklee.loft.identity.api.controller;

import com.jeeklee.loft.identity.api.api.MeApi;
import com.jeeklee.loft.identity.api.request.AvatarRequest;
import com.jeeklee.loft.identity.api.request.NicknameRequest;
import com.jeeklee.loft.identity.api.response.ViewerResponse;
import com.jeeklee.loft.identity.api.session.SessionLogout;
import com.jeeklee.loft.identity.application.dto.UserData;
import com.jeeklee.loft.identity.application.service.AccountPresentationService;
import com.jeeklee.loft.identity.application.service.AvatarService;
import com.jeeklee.loft.identity.application.service.NicknameService;
import com.jeeklee.loft.shared.support.security.annotation.CurrentUserId;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.bind.annotation.RestController;

/**
 * {@code /api/me}: read the viewer, set the nickname and the avatar, delete the account. The callerId name is the {@code user id}
 * ({@code LoftOidcUser}); the security chain has already checked that the account exists.
 */
@RestController
@RequiredArgsConstructor
public class MeController implements MeApi {

    private final AccountPresentationService accountPresentationService;
    private final NicknameService nicknameService;
    private final AvatarService avatarService;
    private final SessionLogout sessionLogout;

    @Override
    public ViewerResponse getMe(@CurrentUserId String callerId) {
        return viewer(accountPresentationService.getUser(callerId));
    }

    @Override
    public ViewerResponse setNickname(@CurrentUserId String callerId, NicknameRequest request) {
        return viewer(nicknameService.setNickname(callerId, request.name()));
    }

    @Override
    public ViewerResponse setAvatar(@CurrentUserId String callerId, AvatarRequest request) {
        return viewer(avatarService.setAvatar(callerId, request.toAppearance()));
    }

    /**
     * Deletes the account, then logs this session out with the same {@link SessionLogout} as {@code POST
     * /api/logout}. The account's other sessions
     * are deleted by {@code AccountSessionsRevoker} once the delete has committed.
     */
    @Override
    public ResponseEntity<Void> deleteMe(
            @CurrentUserId String callerId, HttpServletRequest request, HttpServletResponse response) {
        accountPresentationService.deleteAccount(callerId);
        sessionLogout.logout(
                request, response, SecurityContextHolder.getContext().getAuthentication());
        return ResponseEntity.noContent().build();
    }

    /** The viewer with its look resolved against the current manifest (stale ids → default, ruling R11). */
    private ViewerResponse viewer(UserData user) {
        return ViewerResponse.of(user, user.avatar() == null ? null : avatarService.resolveAvatar(user.avatar()));
    }
}
