package com.jeeklee.loft.social.application.service;

import com.jeeklee.loft.social.domain.model.conversation.ConversationId;
import com.jeeklee.loft.social.domain.model.message.MessageId;
import java.util.*;
import java.util.concurrent.locks.ReentrantLock;
import java.util.stream.IntStream;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.*;

/**
 * Ruling R11: what a transaction changed is pushed after it commits (never on rollback), once per conversation, to
 * every participant still in it — each with their own summary, the counterpart's read cursor and their badge.
 */
@Service
@RequiredArgsConstructor
public class MessageChanges {
    private static final System.Logger LOG = System.getLogger(MessageChanges.class.getName());
    private final Object object = new Object();
    // Bounded stripes per conversation: an older snapshot never follows a newer delivery. ReentrantLock does not pin
    // virtual threads.
    private final List<ReentrantLock> reentrantLocks =
            IntStream.range(0, 256).mapToObj(ignored -> new ReentrantLock()).toList();
    private final MessageChangesTransactions messageChangesTransactions;

    /** A new message: both participants, with the message. */
    public void sent(ConversationId conversation, MessageId message) {
        pending().computeIfAbsent(conversation, k -> new Pending()).added.add(message);
    }

    /** A read cursor moved: both participants (the reader's badge, the other side's "읽음"). */
    public void read(ConversationId conversation) {
        pending().computeIfAbsent(conversation, k -> new Pending());
    }

    /** The counterpart deleted their account: the one left gets the tombstone. */
    public void tombstone(ConversationId conversation) {
        pending().computeIfAbsent(conversation, k -> new Pending());
    }

    /** A terminal body update, with the affected message, to both participants after commit. */
    public void redacted(ConversationId conversation, MessageId message) {
        pending().computeIfAbsent(conversation, k -> new Pending()).redacted.add(message);
    }

    private static final class Pending {
        final Set<MessageId> added = new LinkedHashSet<>();
        final Set<MessageId> redacted = new LinkedHashSet<>();
    }

    @SuppressWarnings("unchecked")
    private Map<ConversationId, Pending> pending() {
        if (!TransactionSynchronizationManager.isActualTransactionActive())
            throw new IllegalStateException("message changes require a transaction");
        var existing = (Map<ConversationId, Pending>) TransactionSynchronizationManager.getResource(object);
        if (existing != null) return existing;
        Map<ConversationId, Pending> pending = new LinkedHashMap<>();
        TransactionSynchronizationManager.bindResource(object, pending);
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override
            public void suspend() {
                TransactionSynchronizationManager.unbindResource(object);
            }

            @Override
            public void resume() {
                TransactionSynchronizationManager.bindResource(object, pending);
            }

            @Override
            public void afterCommit() {
                pending.forEach(MessageChanges.this::deliver);
            }

            @Override
            public void afterCompletion(int status) {
                TransactionSynchronizationManager.unbindResourceIfPossible(object);
            }
        });
        return pending;
    }

    private void deliver(ConversationId id, Pending pending) {
        var lock = reentrantLocks.get(Math.floorMod(id.hashCode(), reentrantLocks.size()));
        lock.lock();
        try {
            messageChangesTransactions.deliver(id, pending.added, pending.redacted);
        } catch (RuntimeException e) {
            LOG.log(System.Logger.Level.WARNING, "Message push failed; the next REST fetch restores it", e);
        } finally {
            lock.unlock();
        }
    }
}
