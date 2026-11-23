package com.jeeklee.loft.message.application.service;

import com.jeeklee.loft.message.domain.model.common.UserId;
import com.jeeklee.loft.message.domain.model.conversation.ConversationId;
import com.jeeklee.loft.message.domain.model.conversation.Participant;
import com.jeeklee.loft.message.domain.model.message.Message;
import com.jeeklee.loft.message.domain.model.message.MessageId;

import com.jeeklee.loft.message.application.dao.MessageDao;
import com.jeeklee.loft.message.application.port.MessagePusher;
import java.util.*;
import java.util.concurrent.locks.ReentrantLock;
import java.util.stream.IntStream;
import org.springframework.stereotype.Component;
import org.springframework.transaction.*;
import org.springframework.transaction.support.*;

/**
 * Ruling R11: what a transaction changed is pushed after it commits (never on rollback), once per conversation, to
 * every participant still in it — each with their own summary, the counterpart's read cursor and their badge.
 */
@Component
public class MessageChanges {
    private static final System.Logger LOG = System.getLogger(MessageChanges.class.getName());
    private final Object key = new Object();
    // Bounded stripes per conversation: an older snapshot never follows a newer delivery. ReentrantLock does not pin
    // virtual threads.
    private final List<ReentrantLock> deliveryLocks =
            IntStream.range(0, 256).mapToObj(ignored -> new ReentrantLock()).toList();
    private final MessageDao dao;
    private final MessageViews views;
    private final MessagePusher pusher;
    private final TransactionTemplate read;

    public MessageChanges(
            MessageDao dao, MessageViews views, MessagePusher pusher, PlatformTransactionManager manager) {
        this.dao = dao;
        this.views = views;
        this.pusher = pusher;
        read = new TransactionTemplate(manager);
        read.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
        read.setReadOnly(true);
    }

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
        var existing = (Map<ConversationId, Pending>) TransactionSynchronizationManager.getResource(key);
        if (existing != null) return existing;
        Map<ConversationId, Pending> pending = new LinkedHashMap<>();
        TransactionSynchronizationManager.bindResource(key, pending);
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override
            public void suspend() {
                TransactionSynchronizationManager.unbindResource(key);
            }

            @Override
            public void resume() {
                TransactionSynchronizationManager.bindResource(key, pending);
            }

            @Override
            public void afterCommit() {
                pending.forEach(MessageChanges.this::deliver);
            }

            @Override
            public void afterCompletion(int status) {
                TransactionSynchronizationManager.unbindResourceIfPossible(key);
            }
        });
        return pending;
    }

    private void deliver(ConversationId id, Pending pending) {
        var lock = deliveryLocks.get(Math.floorMod(id.hashCode(), deliveryLocks.size()));
        lock.lock();
        try {
            read.executeWithoutResult(s -> {
                var conversation = dao.conversation(id);
                if (conversation.isEmpty()) return;
                var c = conversation.get();
                var cutoff = views.cutoff();
                List<MessageItem> items = pending.added.stream()
                        .map(dao::message)
                        .flatMap(Optional::stream)
                        .map(MessageItem::of)
                        .toList();
                List<MessagesChange.Redaction> redacted = pending.redacted.stream()
                        .map(dao::message)
                        .flatMap(Optional::stream)
                        .map(m -> new MessagesChange.Redaction(MessageItem.of(m), m.preview()))
                        .toList();
                for (UserId user : List.of(c.pair().low(), c.pair().high())) {
                    if (dao.participant(id, user).isEmpty()) continue;
                    UserId other = c.pair().counterpartOf(user);
                    String readUpTo = dao.participant(id, other)
                            .map(Participant::lastReadMessageId)
                            .map(MessageId::value)
                            .orElse(null);
                    try {
                        pusher.changed(
                                user,
                                new MessagesChange(
                                        views.summary(user, c),
                                        items,
                                        readUpTo,
                                        dao.unreadConversations(user, cutoff),
                                        redacted));
                    } catch (RuntimeException e) {
                        LOG.log(System.Logger.Level.WARNING, "Message push failed; the next REST fetch restores it", e);
                    }
                }
            });
        } catch (RuntimeException e) {
            LOG.log(System.Logger.Level.WARNING, "Message push failed; the next REST fetch restores it", e);
        } finally {
            lock.unlock();
        }
    }
}
