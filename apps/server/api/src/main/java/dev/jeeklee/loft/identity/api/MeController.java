package dev.jeeklee.loft.identity.api;

import dev.jeeklee.loft.identity.api.request.NicknameRequest;
import dev.jeeklee.loft.identity.api.response.ViewerResponse;
import dev.jeeklee.loft.identity.application.service.AccountService;
import dev.jeeklee.loft.identity.application.service.NicknameService;
import dev.jeeklee.loft.identity.domain.model.UserId;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.security.Principal;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.authentication.logout.CookieClearingLogoutHandler;
import org.springframework.security.web.authentication.logout.SecurityContextLogoutHandler;
import org.springframework.web.bind.annotation.RestController;

/**
 * {@code /api/me}: read the viewer, set the nickname, delete the account. The principal name is the {@link UserId}
 * ({@code LoftOidcUser}); the security chain has already checked that the account exists.
 */
@RestController
public class MeController implements MeOpenApi {

    private final AccountService accounts;
    private final NicknameService nicknames;
    private final CookieClearingLogoutHandler sessionCookieClearer;
    private final SecurityContextLogoutHandler sessionEnder = new SecurityContextLogoutHandler();

    public MeController(
            AccountService accounts,
            NicknameService nicknames,
            @Value("${server.servlet.session.cookie.name:LOFT_SESSION}") String sessionCookieName) {
        this.accounts = accounts;
        this.nicknames = nicknames;
        this.sessionCookieClearer = new CookieClearingLogoutHandler(sessionCookieName);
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
     * Deletes the account, then logs this session out like {@code POST /api/logout}. The account's other sessions
     * are deleted by {@code AccountSessionsRevoker} once the delete has committed.
     */
    @Override
    public ResponseEntity<Void> deleteMe(
            Principal principal, HttpServletRequest request, HttpServletResponse response) {
        accounts.delete(userId(principal));
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        sessionEnder.logout(request, response, authentication);
        sessionCookieClearer.logout(request, response, authentication);
        return ResponseEntity.noContent().build();
    }

    private static UserId userId(Principal principal) {
        return new UserId(principal.getName());
    }
}
