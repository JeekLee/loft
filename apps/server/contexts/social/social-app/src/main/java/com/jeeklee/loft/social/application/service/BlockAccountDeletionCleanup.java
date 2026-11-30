package com.jeeklee.loft.social.application.service;

import com.jeeklee.loft.social.domain.model.common.UserId;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

/**
 * A deleted account's blocks go with it, both directions (it can no longer be seen or heard). Reports stay: they are
 * the record of what happened (ruling R12). Runs after the delete commits; {@link BlockService#forget} writes in its
 * own transaction.
 */
@Slf4j(topic = "com.jeeklee.loft.social.infrastructure.listener.BlockAccountDeletionCleanup")
@Service
@RequiredArgsConstructor
public class BlockAccountDeletionCleanup {

    private final BlockService blockService;

    public void onUserDeleted(String userId) {
        try {
            int removed = blockService.forget(UserId.of(userId));
            log.info("Account deleted, {} block(s) involving it removed", removed);
        } catch (RuntimeException e) {
            // The delete has committed and the client got its answer. Leftover rows only name an id nobody uses again;
            // they show as null names in the other user's list and still count toward their cap. An unexpected infra
            // failure,
            // so error (5xx-like), not warn.
            log.error("Account deleted but its blocks could not be removed", e);
        }
    }
}
