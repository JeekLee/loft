package com.jeeklee.loft.playback.infrastructure.listener;

import com.jeeklee.loft.playback.application.service.QueueService;
import com.jeeklee.loft.playback.domain.model.common.UploadId;
import com.jeeklee.loft.track.application.event.UploadTrackDeleted;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

/**
 * A deleted upload leaves every queue and the hall playlist (M5 P6); where it plays, the next item starts. After the
 * commit, like the studio cleanup; the engine runs its own transactions. Failures are logged, not rethrown.
 */
@Component
@RequiredArgsConstructor
class TrackQueueCleanup {

    private static final System.Logger LOG = System.getLogger(TrackQueueCleanup.class.getName());

    private final QueueService queueService;

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT, fallbackExecution = true)
    void on(UploadTrackDeleted event) {
        try {
            queueService.removeUpload(new UploadId(event.uploadIdValue()));
        } catch (RuntimeException e) {
            LOG.log(
                    System.Logger.Level.ERROR,
                    "Removing upload " + event.uploadIdValue() + " from the queues failed",
                    e);
        }
    }
}
