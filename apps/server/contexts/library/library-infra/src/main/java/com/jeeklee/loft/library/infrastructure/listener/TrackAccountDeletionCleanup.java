package com.jeeklee.loft.library.infrastructure.listener;

import com.jeeklee.loft.identity.application.event.UserDeletedEvent;
import com.jeeklee.loft.library.application.service.LibraryAccountDeletion;
import com.jeeklee.loft.library.application.service.TrackService;
import com.jeeklee.loft.library.domain.model.common.MemberId;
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
class TrackAccountDeletionCleanup {

    private final TrackService uploads;

    private final LibraryAccountDeletion library;

    TrackAccountDeletionCleanup(TrackService uploads, LibraryAccountDeletion library) {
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
