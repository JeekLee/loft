package com.jeeklee.loft.playback.application.service;

import com.jeeklee.loft.playback.application.port.StudioDirectoryView;
import com.jeeklee.loft.playback.application.repository.PlaybackChannelRepository;
import com.jeeklee.loft.playback.domain.model.channel.ChannelId;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionOperations;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Clears the stored queue of every studio that is no longer active (TD-024, #539): the retry for a revoke/return
 * whose after-commit clear failed ({@code StudioQueueCleanup} only logs), and for an event lost to a crash after the
 * studio's commit. playback-infra runs {@link #reconcile()} periodically.
 *
 * <p>"Gone" is only ever the studio BC's authoritative answer: {@link StudioDirectoryView#studio} reads the studio row
 * from the database on every call (no cache), and an ended studio never becomes active again — a new allocation gets
 * a new id (UUID v7, {@code StudioIdGenerator}). A lookup that fails, or an id the studio BC rejects
 * ({@link StudioDirectoryView#wellFormed}), is skipped with a warning, never read as gone; so is a stored value that
 * is not a channel id at all, and the run still moves past it. A live studio's
 * channel is never cleared: channels are only created by changes that first found the studio active.
 *
 * <p>Clearing goes through {@link QueueService#clear} ({@link PlaybackEngine#close}): the channel's engine lock, then
 * the channel row ({@code FOR UPDATE}), then its items — the order every channel writer takes (KI-055). Bounded per
 * run: at most {@link #MAX_PAGES} pages of {@link #PAGE} channels; a run that stops early resumes after the last
 * channel it saw, and one that reaches the end starts over next time. Single instance (ADR-0002); a second one would
 * only repeat idempotent clears.
 */
@Service
public class StudioChannelReconciler {

    static final int PAGE = 100;
    static final int MAX_PAGES = 10;

    private static final System.Logger LOG = System.getLogger(StudioChannelReconciler.class.getName());

    private final PlaybackChannelRepository channels;
    private final StudioDirectoryView studios;
    private final QueueService queues;
    private final TransactionOperations reads;
    private String resumeAfter = "";

    @Autowired
    public StudioChannelReconciler(
            PlaybackChannelRepository channels,
            StudioDirectoryView studios,
            QueueService queues,
            PlatformTransactionManager transactionManager) {
        this(channels, studios, queues, readOnly(transactionManager));
    }

    public StudioChannelReconciler(
            PlaybackChannelRepository channels,
            StudioDirectoryView studios,
            QueueService queues,
            TransactionOperations reads) {
        this.channels = channels;
        this.studios = studios;
        this.queues = queues;
        this.reads = reads;
    }

    /**
     * One bounded pass.
     *
     * @return how many channels of gone studios were cleared
     */
    public synchronized int reconcile() {
        int cleared = 0;
        for (int page = 0; page < MAX_PAGES; page++) {
            String after = resumeAfter;
            List<String> batch =
                    Objects.requireNonNull(reads.execute(status -> channels.studioChannelsAfter(after, PAGE)));
            for (String stored : batch) {
                Optional<ChannelId> channel = parse(stored);
                if (channel.isPresent() && gone(channel.get()) && clear(channel.get())) {
                    cleared++;
                }
            }
            if (batch.size() < PAGE) {
                resumeAfter = "";
                return cleared;
            }
            resumeAfter = batch.getLast();
        }
        return cleared;
    }

    /** A stored id that is not a channel id is skipped, never cleared, and never stops the run (final review F3). */
    private static Optional<ChannelId> parse(String stored) {
        try {
            return Optional.of(new ChannelId(stored));
        } catch (RuntimeException e) {
            LOG.log(System.Logger.Level.WARNING, "Stored channel id " + stored + " is malformed; skipped");
            return Optional.empty();
        }
    }

    private boolean gone(ChannelId channel) {
        String studioId = channel.studioId().orElseThrow();
        Optional<StudioDirectoryView.StudioRef> studio;
        try {
            if (!studios.wellFormed(studioId)) {
                // studio() is empty for an id the studio BC rejects too: that is not an ended studio (review M1).
                LOG.log(
                        System.Logger.Level.WARNING,
                        "Studio channel " + channel + " has an id the studio BC rejects; its queue stays");
                return false;
            }
            studio = studios.studio(studioId);
        } catch (RuntimeException e) {
            LOG.log(System.Logger.Level.WARNING, "Could not look up studio " + studioId + "; its queue stays", e);
            return false;
        }
        return studio.isEmpty();
    }

    private boolean clear(ChannelId channel) {
        try {
            queues.clear(channel);
            LOG.log(System.Logger.Level.INFO, "Cleared the leftover queue of ended studio channel " + channel);
            return true;
        } catch (RuntimeException e) {
            LOG.log(
                    System.Logger.Level.WARNING,
                    "Clearing the leftover queue of " + channel + " failed; retried next run",
                    e);
            return false;
        }
    }

    private static TransactionTemplate readOnly(PlatformTransactionManager transactionManager) {
        TransactionTemplate template = new TransactionTemplate(transactionManager);
        template.setReadOnly(true);
        return template;
    }
}
