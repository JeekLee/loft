package com.jeeklee.loft.track.infrastructure.listener;

import com.jeeklee.loft.identity.application.event.UserDeletedEvent;
import com.jeeklee.loft.track.application.service.TrackAccountDeletion;
import com.jeeklee.loft.track.application.service.TrackService;
import com.jeeklee.loft.track.domain.model.common.MemberId;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

/**
 * Deletes uploads first (objects, removal queue and playback events), then the remaining library data.
 * Both use cases commit independently after identity commits. Collection cleanup never acquires an upload lock;
 * replay safely retries either phase after failure (ADR-0036).
 */
// Preserve the production logger category across the BC package rename (ADR-0039).
@Slf4j(topic = "com.jeeklee.loft.library.infrastructure.listener.TrackAccountDeletionCleanup")
@Component
class TrackAccountDeletionCleanup {

    private final TrackService uploads;

    private final TrackAccountDeletion library;

    TrackAccountDeletionCleanup(TrackService uploads, TrackAccountDeletion library) {
        this.uploads = uploads;
        this.library = library;
    }

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    void onUserDeleted(UserDeletedEvent event) {
        try {
            int removed = uploads.deleteAllOf(new MemberId(event.userId().value()));
            library.delete(java.util.UUID.fromString(event.userId().value()));
            if (removed > 0) {
                log.info("Account deleted, {} upload(s) removed", removed);
            }
        } catch (RuntimeException e) {
            // Identity has committed. Replay the event to retry both idempotent phases; no automatic retry/outbox.
            log.error("Account deleted but its library could not be removed", e);
        }
    }
}
