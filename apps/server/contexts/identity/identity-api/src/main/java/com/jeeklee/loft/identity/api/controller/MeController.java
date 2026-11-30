package com.jeeklee.loft.identity.api.controller;

import com.jeeklee.loft.identity.api.api.MeApi;
import com.jeeklee.loft.identity.api.auth.LoginLogout;
import com.jeeklee.loft.identity.api.request.AvatarRequest;
import com.jeeklee.loft.identity.api.request.NicknameRequest;
import com.jeeklee.loft.identity.api.response.ViewerResponse;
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
 * from the verified JWT. Account business rules remain in identity.
 */
@RestController
@RequiredArgsConstructor
public class MeController implements MeApi {

    private final AccountPresentationService accountPresentationService;
    private final NicknameService nicknameService;
    private final AvatarService avatarService;
    private final LoginLogout loginLogout;
    private final com.jeeklee.loft.identity.application.service.TokenIssuance tokenIssuance;
    private final com.jeeklee.loft.identity.api.auth.AuthCookieOutput authCookieOutput;
    private final HttpServletResponse httpServletResponse;

    @Override
    public ViewerResponse getMe(@CurrentUserId String callerId) {
        httpServletResponse.setHeader("X-Loft-Token-Kind", principal().kind().name());
        if (principal().kind() == com.jeeklee.loft.shared.support.security.jwt.TokenKind.ACCESS)
            httpServletResponse.setHeader(
                    "X-Loft-Access-Expires-At", principal().expiresAt().toString());
        return viewer(accountPresentationService.getUser(callerId));
    }

    @Override
    public ViewerResponse setNickname(@CurrentUserId String callerId, NicknameRequest request) {
        return viewer(nicknameService.setNickname(callerId, request.name()));
    }

    @Override
    public ViewerResponse setAvatar(@CurrentUserId String callerId, AvatarRequest request) {
        httpServletResponse.setHeader("Cache-Control", "no-store");
        var completed = tokenIssuance.completeAvatar(
                callerId,
                request.toAppearance(),
                principal().kind() == com.jeeklee.loft.shared.support.security.jwt.TokenKind.TEMP);
        if (completed.tokens() != null) authCookieOutput.formal(httpServletResponse, completed.tokens());
        return viewer(completed.user());
    }

    /** Deletes the account; committed deletion events close its sockets and voice. */
    @Override
    public ResponseEntity<Void> deleteMe(
            @CurrentUserId String callerId, HttpServletRequest request, HttpServletResponse response) {
        accountPresentationService.deleteAccount(callerId);
        loginLogout.cleanup(request, response);
        return ResponseEntity.noContent().build();
    }

    private com.jeeklee.loft.shared.support.security.jwt.JwtPrincipal principal() {
        return (com.jeeklee.loft.shared.support.security.jwt.JwtPrincipal)
                SecurityContextHolder.getContext().getAuthentication().getPrincipal();
    }

    /** The viewer with its look resolved against the current manifest (stale ids → default, ruling R11). */
    private ViewerResponse viewer(UserData user) {
        return ViewerResponse.of(user, user.avatar() == null ? null : avatarService.resolveAvatar(user.avatar()));
    }
}
