package com.jeeklee.loft.social.application.service;

import com.jeeklee.loft.social.domain.model.common.UserId;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.PessimisticLockingFailureException;
import org.springframework.stereotype.Service;

/**
 * Ruling R13, after the account delete committed (like the other BCs' cleanups). Every path follows ADR-0030's one
 * lock order, so no deadlock is expected; still, a lost lock race (deadlock victim, lock timeout) is retried in a fresh
 * transaction a bounded number of times, and a final failure is logged as an error — never silently dropped.
 */
@Slf4j(topic = "com.jeeklee.loft.social.infrastructure.listener.MessageAccountDeletionCleanup")
@Service
@RequiredArgsConstructor
public class MessageAccountDeletionCleanup {
    static final int ATTEMPTS = 3;
    private final MessageAccountDeletion messageAccountDeletion;

    public void deleted(String userId) {
        UserId user = new UserId(UUID.fromString(userId));
        for (int attempt = 1; ; attempt++) {
            try {
                messageAccountDeletion.delete(user);
                return;
            } catch (PessimisticLockingFailureException e) {
                if (attempt >= ATTEMPTS) {
                    log.error(
                            "Message cleanup of a deleted account failed after {} attempts; its messages remain",
                            ATTEMPTS,
                            e);
                    return;
                }
                log.warn("Message cleanup of a deleted account lost a lock race (attempt {}); retrying", attempt, e);
            } catch (RuntimeException e) {
                log.error("Message cleanup of a deleted account failed; its messages remain", e);
                return;
            }
        }
    }
}
