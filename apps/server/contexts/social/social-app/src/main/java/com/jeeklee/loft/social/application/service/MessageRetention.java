package com.jeeklee.loft.social.application.service;

import java.time.*;
import org.springframework.stereotype.Service;

/**
 * Ruling R12: messages older than 90 days, then conversations whose last message is (tombstones included), in short
 * batched transactions with a per-run cap. Reads already hide them, so nothing is pushed.
 */
@Service
public class MessageRetention {
    private static final System.Logger LOG = System.getLogger(MessageRetention.class.getName());
    static final int BATCH_SIZE = 500;
    static final int MAX_BATCHES = 200;
    private final MessageRetentionTransactions transactions;
    private final Clock clock;

    public MessageRetention(MessageRetentionTransactions transactions, Clock clock) {
        this.transactions = transactions;
        this.clock = clock;
    }

    public record Result(int messages, int conversations, int batches) {}

    /** No outer transaction: each batch commits before the next begins. */
    public Result purge() {
        Instant cutoff = clock.instant().minus(MessageViews.RETENTION);
        int messages = 0, emptied = 0, batches = 0;
        try {
            while (batches < MAX_BATCHES) {
                int removed = transactions.purgeMessages(cutoff, BATCH_SIZE);
                messages += removed;
                batches++;
                if (removed < BATCH_SIZE) break;
            }
            while (batches < MAX_BATCHES) {
                int removed = transactions.purgeConversations(cutoff, BATCH_SIZE);
                emptied += removed;
                batches++;
                if (removed < BATCH_SIZE) break;
            }
            return new Result(messages, emptied, batches);
        } finally {
            LOG.log(
                    System.Logger.Level.INFO,
                    "Purged " + messages + " messages and " + emptied + " conversations in " + batches + " batches");
        }
    }
}
