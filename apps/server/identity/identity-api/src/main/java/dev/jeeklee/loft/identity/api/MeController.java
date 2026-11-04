package dev.jeeklee.loft.identity.api;

import dev.jeeklee.loft.identity.api.request.NicknameRequest;
import dev.jeeklee.loft.identity.api.response.ViewerResponse;
import dev.jeeklee.loft.identity.api.security.SessionLogout;
import dev.jeeklee.loft.identity.application.service.AccountService;
import dev.jeeklee.loft.identity.application.service.NicknameService;
import dev.jeeklee.loft.identity.domain.model.UserId;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.security.Principal;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.bind.annotation.RestController;

/**
 * {@code /api/me}: read the viewer, set the nickname, delete the account. The principal name is the {@link UserId}
 * ({@code LoftOidcUser}); the security chain has already checked that the account exists.
 */
@RestController
public class MeController implements MeOpenApi {

    private final AccountService accounts;
    private final NicknameService nicknames;
    private final SessionLogout sessionLogout;

    public MeController(AccountService accounts, NicknameService nicknames, SessionLogout sessionLogout) {
        this.accounts = accounts;
        this.nicknames = nicknames;
        this.sessionLogout = sessionLogout;
    }

    @Override
    public ViewerResponse getMe(Principal principal) {
        return ViewerResponse.of(accounts.get(userId(principal)));
    }

    @Override
    public ViewerResponse setNickname(Principal principal, NicknameRequest request) {
        return ViewerResponse.of(nicknames.set(userId(principal), request.name()));
    }

    /**
     * Deletes the account, then logs this session out with the same {@link SessionLogout} as {@code POST
     * /api/logout}. The account's other sessions
     * are deleted by {@code AccountSessionsRevoker} once the delete has committed.
     */
    @Override
    public ResponseEntity<Void> deleteMe(
            Principal principal, HttpServletRequest request, HttpServletResponse response) {
        accounts.delete(userId(principal));
        sessionLogout.logout(
                request, response, SecurityContextHolder.getContext().getAuthentication());
        return ResponseEntity.noContent().build();
    }

    private static UserId userId(Principal principal) {
        return new UserId(principal.getName());
    }
}
