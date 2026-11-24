package com.jeeklee.loft.playback.infrastructure.listener;

import com.jeeklee.loft.playback.application.service.QueueService;
import com.jeeklee.loft.playback.domain.model.channel.ChannelId;
import com.jeeklee.loft.studio.application.event.StudioReturned;
import com.jeeklee.loft.studio.application.event.StudioRevoked;
import com.jeeklee.loft.studio.domain.model.studio.StudioId;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

/**
 * A revoked or returned studio loses its queue (spec §4.2.1): AFTER_COMMIT, the queue is deleted and its audience
 * sees playback stop. A reallocated slot gets a new studio id, so a new, empty channel. The engine writes in its
 * own transaction (REQUIRES_NEW, KNOWN_ISSUES D-1). A failure here is logged, never thrown back at the studio
 * use case that already committed; {@code StudioChannelReconciler} clears the leftover queue on its next run (TD-024).
 */
@Component
class StudioQueueCleanup {

    private static final System.Logger LOG = System.getLogger(StudioQueueCleanup.class.getName());

    private final QueueService queues;

    StudioQueueCleanup(QueueService queues) {
        this.queues = queues;
    }

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT, fallbackExecution = true)
    void on(StudioRevoked event) {
        clear(event.studioId());
    }

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT, fallbackExecution = true)
    void on(StudioReturned event) {
        clear(event.studioId());
    }

    private void clear(StudioId studio) {
        try {
            queues.clear(ChannelId.studio(studio.value()));
        } catch (RuntimeException e) {
            LOG.log(
                    System.Logger.Level.ERROR,
                    "Clearing the queue of studio " + studio + " failed; the studio reconcile retries it",
                    e);
        }
    }
}
