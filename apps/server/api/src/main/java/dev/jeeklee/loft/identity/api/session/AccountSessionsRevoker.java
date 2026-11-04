package dev.jeeklee.loft.identity.api.session;

import dev.jeeklee.loft.identity.application.event.UserDeletedEvent;
import lombok.extern.slf4j.Slf4j;
import org.springframework.session.FindByIndexNameSessionRepository;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

/**
 * Deleting an account ends every login session of it at once: other tabs and other browsers get 401 on their next
 * request (R4, Review Focus 2). Sessions are found by principal name, which is the {@code UserId} value ({@code
 * LoftOidcUser#getName}). Runs after the delete commits, so a rolled-back delete keeps the sessions; the session
 * store writes in its own transaction.
 */
@Slf4j
@Component
public class AccountSessionsRevoker {

    private final FindByIndexNameSessionRepository<?> sessions;

    public AccountSessionsRevoker(FindByIndexNameSessionRepository<?> sessions) {
        this.sessions = sessions;
    }

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void revoke(UserDeletedEvent event) {
        try {
            var ids = sessions.findByPrincipalName(event.userId().value()).keySet();
            ids.forEach(sessions::deleteById);
            log.info("Account deleted, {} session(s) revoked", ids.size());
        } catch (RuntimeException e) {
            // The delete has committed and the client gets 204 either way. Leftover sessions are still refused
            // on their next request (OnboardingGuardFilter: account gone → 401), just not "at once".
            log.warn("Account deleted but its other sessions could not be revoked; they end on their next request", e);
        }
    }
}
