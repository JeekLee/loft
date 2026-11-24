package com.jeeklee.loft.library.infrastructure.identity;

import com.jeeklee.loft.identity.application.event.UserDeletedEvent;
import com.jeeklee.loft.library.application.service.TrackService;
import com.jeeklee.loft.library.domain.model.common.MemberId;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

/**
 * A deleted account's uploads go with it: rows, objects, and one {@code UploadTrackDeleted} each (so playback drops their
 * queue items). Runs after the delete commits; {@link TrackService#deleteAllOf} writes in its own transaction.
 */
@Slf4j
@Component
class TrackAccountDeletionCleanup {

    private final TrackService uploads;

    TrackAccountDeletionCleanup(TrackService uploads) {
        this.uploads = uploads;
    }

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    void onUserDeleted(UserDeletedEvent event) {
        try {
            int removed = uploads.deleteAllOf(new MemberId(event.userId().value()));
            if (removed > 0) {
                log.info("Account deleted, {} upload(s) removed", removed);
            }
        } catch (RuntimeException e) {
            // The delete has committed and the client got its answer. The rows stay owned by an id nobody uses again.
            log.error("Account deleted but its uploads could not be removed", e);
        }
    }
}
