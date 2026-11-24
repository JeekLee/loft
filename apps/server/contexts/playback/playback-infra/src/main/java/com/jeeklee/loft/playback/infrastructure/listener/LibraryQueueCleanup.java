package com.jeeklee.loft.playback.infrastructure.listener;

import com.jeeklee.loft.library.application.event.UploadTrackDeleted;
import com.jeeklee.loft.playback.application.service.QueueService;
import com.jeeklee.loft.playback.domain.model.common.UploadId;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

/**
 * A deleted upload leaves every queue and the hall playlist (M5 P6); where it plays, the next item starts. After the
 * commit, like the studio cleanup; the engine runs its own transactions. Failures are logged, not rethrown.
 */
@Component
class LibraryQueueCleanup {

    private static final System.Logger LOG = System.getLogger(LibraryQueueCleanup.class.getName());

    private final QueueService queues;

    LibraryQueueCleanup(QueueService queues) {
        this.queues = queues;
    }

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT, fallbackExecution = true)
    void on(UploadTrackDeleted event) {
        try {
            queues.removeUpload(new UploadId(event.uploadId().value()));
        } catch (RuntimeException e) {
            LOG.log(System.Logger.Level.ERROR, "Removing upload " + event.uploadId() + " from the queues failed", e);
        }
    }
}
