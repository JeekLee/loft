package com.jeeklee.loft.identity.api.session;

import com.jeeklee.loft.identity.application.event.UserDeletedEvent;
import lombok.RequiredArgsConstructor;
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
@RequiredArgsConstructor
public class AccountSessionsRevoker {

    private final FindByIndexNameSessionRepository<?> findByIndexNameSessionRepository;

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    @org.springframework.core.annotation.Order(org.springframework.core.Ordered.LOWEST_PRECEDENCE - 1)
    public void revoke(UserDeletedEvent event) {
        try {
            var ids = findByIndexNameSessionRepository
                    .findByPrincipalName(event.userIdValue())
                    .keySet();
            ids.forEach(findByIndexNameSessionRepository::deleteById);
            log.info("Account deleted, {} session(s) revoked", ids.size());
        } catch (RuntimeException e) {
            // The delete has committed and the client gets 204 either way. Leftover sessions are still refused
            // on their next request (AccountStateFilter: account gone → 401), just not "at once".
            log.warn("Account deleted but its other sessions could not be revoked; they end on their next request", e);
        }
    }
}
