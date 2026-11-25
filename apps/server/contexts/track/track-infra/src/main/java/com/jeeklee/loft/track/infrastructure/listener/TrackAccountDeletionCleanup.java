package com.jeeklee.loft.track.infrastructure.listener;

import com.jeeklee.loft.identity.application.event.UserDeletedEvent;
import com.jeeklee.loft.track.application.service.TrackAccountDeletion;
import com.jeeklee.loft.track.application.service.TrackService;
import com.jeeklee.loft.track.domain.model.common.MemberId;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

/**
 * Deletes uploads first (objects, removal queue and playback events), then the remaining library data.
 * Both use cases commit independently after identity commits. Collection cleanup never acquires an upload lock;
 * replay safely retries either phase after failure (ADR-0036).
 */
@Slf4j
@Component
@RequiredArgsConstructor
class TrackAccountDeletionCleanup {

    private final TrackService trackService;

    private final TrackAccountDeletion trackAccountDeletion;

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    void onUserDeleted(UserDeletedEvent event) {
        try {
            int removed = trackService.deleteAllOf(new MemberId(event.userId().value()));
            trackAccountDeletion.delete(java.util.UUID.fromString(event.userId().value()));
            if (removed > 0) {
                log.info("Account deleted, {} upload(s) removed", removed);
            }
        } catch (RuntimeException e) {
            // Identity has committed. Replay the event to retry both idempotent phases; no automatic retry/outbox.
            log.error("Account deleted but its library could not be removed", e);
        }
    }
}
