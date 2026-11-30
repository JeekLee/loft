package com.jeeklee.loft.track.application.service;

import com.jeeklee.loft.track.domain.model.common.MemberId;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

/**
 * Deletes uploads first (objects, removal queue and playback events), then the remaining library data.
 * Both use cases commit independently after identity commits. Collection cleanup never acquires an upload lock;
 * replay safely retries either phase after failure (ADR-0036).
 */
@Slf4j(topic = "com.jeeklee.loft.track.infrastructure.listener.TrackAccountDeletionCleanup")
@Service
@RequiredArgsConstructor
public class TrackAccountDeletionCleanup {

    private final TrackService trackService;

    private final TrackAccountDeletion trackAccountDeletion;

    public void onUserDeleted(String userId) {
        try {
            int removed = trackService.deleteAllOf(new MemberId(userId));
            trackAccountDeletion.delete(java.util.UUID.fromString(userId));
            if (removed > 0) {
                log.info("Account deleted, {} upload(s) removed", removed);
            }
        } catch (RuntimeException e) {
            // Identity has committed. Replay the event to retry both idempotent phases; no automatic retry/outbox.
            log.error("Account deleted but its library could not be removed", e);
        }
    }
}
