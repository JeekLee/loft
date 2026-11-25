package com.jeeklee.loft.identity.api.controller;

import com.jeeklee.loft.identity.api.api.MeApi;
import com.jeeklee.loft.identity.api.request.AvatarRequest;
import com.jeeklee.loft.identity.api.request.NicknameRequest;
import com.jeeklee.loft.identity.api.response.ViewerResponse;
import com.jeeklee.loft.identity.api.session.SessionLogout;
import com.jeeklee.loft.identity.application.service.AccountService;
import com.jeeklee.loft.identity.application.service.AvatarService;
import com.jeeklee.loft.identity.application.service.NicknameService;
import com.jeeklee.loft.identity.domain.model.user.User;
import com.jeeklee.loft.identity.domain.model.user.UserId;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.security.Principal;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.bind.annotation.RestController;

/**
 * {@code /api/me}: read the viewer, set the nickname and the avatar, delete the account. The principal name is the {@link UserId}
 * ({@code LoftOidcUser}); the security chain has already checked that the account exists.
 */
@RestController
@RequiredArgsConstructor
public class MeController implements MeApi {

    private final AccountService accountService;
    private final NicknameService nicknameService;
    private final AvatarService avatarService;
    private final SessionLogout sessionLogout;

    @Override
    public ViewerResponse getMe(Principal principal) {
        return viewer(accountService.get(userId(principal)));
    }

    @Override
    public ViewerResponse setNickname(Principal principal, NicknameRequest request) {
        return viewer(nicknameService.set(userId(principal), request.name()));
    }

    @Override
    public ViewerResponse setAvatar(Principal principal, AvatarRequest request) {
        return viewer(avatarService.set(userId(principal), request.toAppearance()));
    }

    /**
     * Deletes the account, then logs this session out with the same {@link SessionLogout} as {@code POST
     * /api/logout}. The account's other sessions
     * are deleted by {@code AccountSessionsRevoker} once the delete has committed.
     */
    @Override
    public ResponseEntity<Void> deleteMe(
            Principal principal, HttpServletRequest request, HttpServletResponse response) {
        accountService.delete(userId(principal));
        sessionLogout.logout(
                request, response, SecurityContextHolder.getContext().getAuthentication());
        return ResponseEntity.noContent().build();
    }

    /** The viewer with its look resolved against the current manifest (stale ids → default, ruling R11). */
    private ViewerResponse viewer(User user) {
        return ViewerResponse.of(
                user, user.avatarIfSet().map(avatarService::resolve).orElse(null));
    }

    private static UserId userId(Principal principal) {
        return new UserId(principal.getName());
    }
}
