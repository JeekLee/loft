package com.jeeklee.loft.studio.infrastructure.listener;

import com.jeeklee.loft.identity.application.event.UserDeletedEvent;
import com.jeeklee.loft.studio.application.service.StudioApplicationService;
import com.jeeklee.loft.studio.domain.model.common.MemberId;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

/**
 * A deleted account's pending studio application goes with it (TD-015, ruling R1); approved and rejected rows stay.
 * Runs after the delete commits; {@link StudioApplicationService#deletePendingOf} writes in its own transaction. A
 * missed run leaves a pending row that {@code approve} refuses with {@code STU-040}.
 */
@Slf4j
@Component
class StudioApplicationDeletionCleanup {

    private final StudioApplicationService applications;

    StudioApplicationDeletionCleanup(StudioApplicationService applications) {
        this.applications = applications;
    }

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    void onUserDeleted(UserDeletedEvent event) {
        try {
            int removed =
                    applications.deletePendingOf(new MemberId(event.userId().value()));
            if (removed > 0) {
                log.info("Account deleted, its pending studio application removed");
            }
        } catch (RuntimeException e) {
            // The delete has committed and the client got its answer. The leftover row shows as "탈퇴한 사용자" in
            // the admin queue and approve refuses it (STU-040). An unexpected infra failure, so error.
            log.error("Account deleted but its pending studio application could not be removed", e);
        }
    }
}
