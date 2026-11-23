package com.jeeklee.loft.studio.application.service;

import com.jeeklee.loft.studio.application.repository.StudioAnnouncementRepository;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Objects;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;

/** Expired history is already invisible: purge only announcement rows, without studio locks or delivery events. */
@Service
public class StudioAnnouncementRetention {
    private static final System.Logger LOG = System.getLogger(StudioAnnouncementRetention.class.getName());
    static final int BATCH_SIZE = 500;
    static final int MAX_BATCHES = 200;
    private final StudioAnnouncementRepository announcements;
    private final Clock clock;
    private final TransactionTemplate batch;

    public StudioAnnouncementRetention(
            StudioAnnouncementRepository announcements, Clock clock, PlatformTransactionManager transactions) {
        this.announcements = announcements;
        this.clock = clock;
        this.batch = new TransactionTemplate(transactions);
        this.batch.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
    }

    public record Result(int deleted, int batches) {}

    /** No outer transaction: each batch commits before the next one begins, even if the caller has a transaction. */
    public Result purge() {
        Instant cutoff = clock.instant().minus(Duration.ofDays(30));
        int deleted = 0;
        int batches = 0;
        try {
            while (batches < MAX_BATCHES) {
                int removed = Objects.requireNonNull(
                        batch.execute(status -> announcements.purgeEndedBefore(cutoff, BATCH_SIZE)));
                deleted += removed;
                batches++;
                if (removed < BATCH_SIZE) break;
            }
            return new Result(deleted, batches);
        } finally {
            LOG.log(System.Logger.Level.INFO, "Purged " + deleted + " studio announcements in " + batches + " batches");
        }
    }
}
