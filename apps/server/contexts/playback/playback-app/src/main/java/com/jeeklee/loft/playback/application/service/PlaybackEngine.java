package com.jeeklee.loft.playback.application.service;

import com.jeeklee.loft.playback.application.port.ChannelAudience;
import com.jeeklee.loft.playback.application.port.PerformStages;
import com.jeeklee.loft.playback.application.port.PlaybackMetrics;
import com.jeeklee.loft.playback.application.port.PlaybackPublisher;
import com.jeeklee.loft.playback.application.port.PlaybackScheduler;
import com.jeeklee.loft.playback.application.port.StudioSignFeed;
import com.jeeklee.loft.playback.application.port.UploadLookup;
import com.jeeklee.loft.playback.application.port.UploadLookup.UploadRef;
import com.jeeklee.loft.playback.application.repository.PlaybackChannelRepository;
import com.jeeklee.loft.playback.domain.exception.PlaybackErrorCode;
import com.jeeklee.loft.playback.domain.model.channel.ChannelId;
import com.jeeklee.loft.playback.domain.model.channel.ChannelKind;
import com.jeeklee.loft.playback.domain.model.channel.ItemId;
import com.jeeklee.loft.playback.domain.model.channel.ItemSource;
import com.jeeklee.loft.playback.domain.model.channel.Lane;
import com.jeeklee.loft.playback.domain.model.channel.ListenerDelay;
import com.jeeklee.loft.playback.domain.model.channel.NowPlaying;
import com.jeeklee.loft.playback.domain.model.channel.PlaybackChannel;
import com.jeeklee.loft.playback.domain.model.channel.QueueItem;
import com.jeeklee.loft.playback.domain.model.channel.Timeline;
import com.jeeklee.loft.playback.domain.model.channel.Transition;
import com.jeeklee.loft.playback.domain.model.common.MemberId;
import com.jeeklee.loft.playback.domain.model.common.UploadId;
import com.jeeklee.loft.shared.exception.ExceptionCreator;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.locks.ReentrantLock;
import java.util.function.Supplier;
import org.jspecify.annotations.Nullable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionOperations;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Owns every channel's {@link Timeline} in memory (ruling R2, ADR-0002 single instance) and applies changes to a
 * channel one at a time.
 *
 * <p>A change ({@link #change}) runs under the channel's lock, inside its own transaction that also locks the
 * channel's row: it reads the stored {@link PlaybackChannel}, computes the new channel and timeline, deletes the
 * item a queue finished, and saves. After the commit the engine builds the new state (which cannot fail: upload
 * details that cannot be looked up are left out), keeps the new timeline, re-arms the end timer and publishes —
 * so a refused or failed change leaves memory, storage and clients as they were, and a committed change is never
 * reported as failed. The world actor never calls in here (occupancy arrives from an executor, M5 P6).
 *
 * <p>The end timer is not trusted alone (review P4 I1; {@code loft-realtime}: periodic checks for "ended but still
 * playing"): it is re-armed after every change, an early fire simply re-arms, and a sweep every
 * {@link #SWEEP_PERIOD} moves on any playing channel whose end has passed (lost timer, failed end change). Failed
 * end changes back off exponentially up to {@link #MAX_RETRY_BACKOFF}.
 *
 * <p>Occupancy is not trusted to arrive either (review P6 I1, Ruling R37): every sweep compares each known channel's
 * occupied flag with {@link ChannelAudience#isOccupied} (a memory read) and applies the audience's answer when they
 * disagree, so a lost "emptied" cannot drain a queue in an empty studio and a lost "filled" cannot leave people in
 * silence for longer than one sweep. A failed occupancy change is retried by that sweep with the same exponential
 * backoff; an end that comes while the flag is stale applies the audience's answer instead of moving on.
 *
 * <p>A channel's timeline starts the first time it is touched: IDLE, occupied as {@link ChannelAudience} says,
 * and (if occupied with items stored) playing its next item — that is how a restarted server resumes a queue. A
 * first look ({@link #stateOf}) only reads storage unless studio fallback is enabled: starting a default song
 * also commits its cursor. A closed channel (a revoked or returned studio) refuses changes
 * with {@code PLY-010} for the rest of this run, so a late change cannot recreate it.
 *
 * <p>Versions (ruling R12): one counter from boot epoch ms × 1000, so every published state is above every
 * state this server published before and above every state an earlier boot published.
 */
@Service
public class PlaybackEngine {

    /** How often the sweep looks for playing channels whose end has passed. */
    public static final Duration SWEEP_PERIOD = Duration.ofSeconds(1);

    /** The longest wait between two attempts of a failing end change. */
    public static final Duration MAX_RETRY_BACKOFF = Duration.ofSeconds(30);

    private static final System.Logger LOG = System.getLogger(PlaybackEngine.class.getName());

    private final PlaybackChannelRepository channels;
    private final ChannelAudience audience;
    private final UploadLookup uploads;
    private final PlaybackPublisher publisher;
    private final PlaybackScheduler scheduler;
    private final Clock clock;
    private final PerformStages stages;
    private StudioSignFeed signs = StudioSignFeed.DISABLED;
    private final PlaybackMetrics metrics;
    private final TransactionOperations transactions;
    private final TransactionOperations reads;
    private final AtomicLong versions;
    private final ConcurrentHashMap<ChannelId, Slot> slots = new ConcurrentHashMap<>();
    private final Set<ChannelId> closed = ConcurrentHashMap.newKeySet();
    private final ConcurrentHashMap<UploadId, UploadLock> uploadLocks = new ConcurrentHashMap<>();

    @Autowired
    void studioSigns(StudioSignFeed signs) {
        this.signs = signs;
    }

    /** R40: always acquire upload before channel; retain a lock until its last waiter leaves. */
    <T> T uploadLocked(UploadId upload, Supplier<T> operation) {
        UploadLock lock = uploadLocks.compute(upload, (id, current) -> {
            UploadLock next = current == null ? new UploadLock() : current;
            next.users++;
            return next;
        });
        Objects.requireNonNull(lock).lock.lock();
        try {
            return operation.get();
        } finally {
            lock.lock.unlock();
            uploadLocks.compute(upload, (id, current) -> --lock.users == 0 ? null : lock);
        }
    }

    private static final class UploadLock {
        final ReentrantLock lock = new ReentrantLock();
        int users;
    }

    /** Deletion is synchronous through every channel commit before the listener (and DELETE) returns. */
    void removeUpload(UploadId upload) {
        uploadLocked(upload, () -> {
            removeUploadLocked(upload);
            return true;
        });
    }

    private void removeUploadLocked(UploadId upload) {
        RuntimeException failure = null;
        for (ChannelId channel : channelsWithUpload(upload)) {
            try {
                change(channel, (stored, timeline, now) -> {
                    PlaybackChannel next = stored.removeUpload(upload);
                    var playing = timeline.playingId();
                    boolean removedPlaying = playing != null
                            && stored.itemsOfUpload(upload).stream()
                                    .anyMatch(item -> item.id().equals(playing));
                    return Change.of(
                            next,
                            removedPlaying
                                    ? timeline.onItemRemoved(
                                            Objects.requireNonNull(playing), now, next.items(), next.delay())
                                    : timeline.unchanged());
                });
            } catch (RuntimeException e) {
                if (!closed.contains(channel)) {
                    if (failure == null) {
                        failure = e;
                    } else {
                        failure.addSuppressed(e);
                    }
                }
            }
        }
        if (failure != null) {
            throw failure;
        }
    }

    /** Query persisted references too: a missed event may predate this process and all its slots. */
    private void reconcileUploads() {
        try {
            List<UploadId> referenced = Objects.requireNonNull(reads.execute(status -> channels.referencedUploads()));
            for (UploadId upload : referenced) {
                try {
                    uploadLocked(upload, () -> {
                        if (uploads.find(upload).isEmpty()) {
                            removeUploadLocked(upload);
                        }
                        return true;
                    });
                } catch (RuntimeException e) {
                    LOG.log(System.Logger.Level.WARNING, "Could not reconcile playback upload " + upload, e);
                }
            }
        } catch (RuntimeException e) {
            LOG.log(System.Logger.Level.WARNING, "Could not read playback upload references", e);
        }
    }

    @Autowired
    public PlaybackEngine(
            PlaybackChannelRepository channels,
            ChannelAudience audience,
            UploadLookup uploads,
            PlaybackPublisher publisher,
            PlaybackScheduler scheduler,
            Clock clock,
            PlatformTransactionManager transactionManager,
            PerformStages stages,
            PlaybackMetrics metrics) {
        this(
                channels,
                audience,
                uploads,
                publisher,
                scheduler,
                clock,
                template(transactionManager, false),
                template(transactionManager, true),
                stages,
                metrics);
    }

    public PlaybackEngine(
            PlaybackChannelRepository channels,
            ChannelAudience audience,
            UploadLookup uploads,
            PlaybackPublisher publisher,
            PlaybackScheduler scheduler,
            Clock clock,
            PlatformTransactionManager transactionManager) {
        this(
                channels,
                audience,
                uploads,
                publisher,
                scheduler,
                clock,
                transactionManager,
                PerformStages.DISABLED,
                PlaybackMetrics.NONE);
    }

    /** With explicit transactions (tests: {@link TransactionOperations#withoutTransaction()}). */
    public PlaybackEngine(
            PlaybackChannelRepository channels,
            ChannelAudience audience,
            UploadLookup uploads,
            PlaybackPublisher publisher,
            PlaybackScheduler scheduler,
            Clock clock,
            TransactionOperations transactions) {
        this(
                channels,
                audience,
                uploads,
                publisher,
                scheduler,
                clock,
                transactions,
                PerformStages.DISABLED,
                PlaybackMetrics.NONE);
    }

    public PlaybackEngine(
            PlaybackChannelRepository channels,
            ChannelAudience audience,
            UploadLookup uploads,
            PlaybackPublisher publisher,
            PlaybackScheduler scheduler,
            Clock clock,
            TransactionOperations transactions,
            PerformStages stages,
            PlaybackMetrics metrics) {
        this(channels, audience, uploads, publisher, scheduler, clock, transactions, transactions, stages, metrics);
    }

    private PlaybackEngine(
            PlaybackChannelRepository channels,
            ChannelAudience audience,
            UploadLookup uploads,
            PlaybackPublisher publisher,
            PlaybackScheduler scheduler,
            Clock clock,
            TransactionOperations transactions,
            TransactionOperations reads,
            PerformStages stages,
            PlaybackMetrics metrics) {
        this.channels = channels;
        this.audience = audience;
        this.uploads = uploads;
        this.publisher = publisher;
        this.scheduler = scheduler;
        this.clock = clock;
        this.stages = stages;
        this.metrics = metrics;
        this.transactions = transactions;
        this.reads = reads;
        this.versions = new AtomicLong(clock.millis() * 1_000);
        scheduler.every(SWEEP_PERIOD, this::sweep);
    }

    /**
     * What a channel's change computes from the stored channel, the current timeline and the server time.
     *
     * @param <T> what the change returns to its caller
     */
    @FunctionalInterface
    public interface ChannelChange<T> {
        Change<T> apply(PlaybackChannel channel, Timeline timeline, long nowMs);
    }

    /**
     * A change's outcome: the channel to store, the timeline transition, and the caller's result. When the
     * transition finished an item of a queue, the engine deletes it (it may already be gone).
     */
    public record Change<T>(
            PlaybackChannel channel,
            Transition transition,
            @Nullable T result) {

        /** A change that returns nothing to its caller. */
        public static <T> Change<T> of(PlaybackChannel channel, Transition transition) {
            return new Change<>(channel, transition, null);
        }
    }

    /**
     * Applies {@code change} to {@code channel} (see the class comment). Callers check the channel exists; a channel
     * closed in this run is {@code PLY-010}.
     */
    public <T> @Nullable T change(ChannelId channel, ChannelChange<T> change) {
        while (true) {
            Slot slot = openSlot(channel);
            lock(slot);
            try {
                if (slot.closed) {
                    continue;
                }
                return applyLocked(channel, slot, change, false);
            } finally {
                slot.lock.unlock();
            }
        }
    }

    /**
     * The channel's current state, the same object (same version) the audience got last. A first look reads
     * storage; studio fallback also persists the cursor when first touch starts a default song.
     * A channel closed in this run is {@code PLY-010}.
     */
    public PlaybackStateView stateOf(ChannelId channel) {
        while (true) {
            Slot slot = openSlot(channel);
            lock(slot);
            try {
                if (slot.closed) {
                    continue;
                }
                if (slot.view == null) {
                    applyLocked(
                            channel, slot, (c, timeline, now) -> Change.of(c, timeline.unchanged()), channel.isHall());
                }
                return Objects.requireNonNull(slot.view);
            } finally {
                slot.lock.unlock();
            }
        }
    }

    /**
     * The channel's audience emptied ({@code false}: the playing item counts as played) or filled. Ignored for a
     * closed channel.
     */
    public void occupancyChanged(ChannelId channel, boolean occupied) {
        if (closed.contains(channel)) {
            return;
        }
        try {
            change(
                    channel,
                    (c, timeline, now) -> Change.of(c, timeline.onOccupancy(occupied, now, c.items(), c.delay())));
        } catch (RuntimeException e) {
            // Never thrown to the world's executor: the sweep reconciles this channel after a backoff.
            occupancyFailed(channel, e);
        }
    }

    /**
     * Forgets a channel (a revoked or returned studio): its items and setting are deleted, its timer cancelled, its
     * audience gets one last, empty state, and later changes are {@code PLY-010}.
     */
    public void close(ChannelId channel) {
        closed.add(channel);
        Slot slot = slots.computeIfAbsent(channel, id -> new Slot());
        lock(slot);
        try {
            if (slot.closed) {
                return;
            }
            transactions.executeWithoutResult(status -> channels.delete(channel));
            endStage(channel, slot);
            metrics.forget(channel);
            slot.closed = true;
            slot.cancelTimer();
            slots.remove(channel, slot);
            Timeline idle = Timeline.idle(channel.kind(), false);
            publish(channel, view(channel, PlaybackChannel.empty(channel), idle));
        } finally {
            slot.lock.unlock();
        }
    }

    /**
     * Moves on every playing channel whose end has passed and whose last failed attempt has waited long enough. Runs
     * every {@link #SWEEP_PERIOD}; a no-op when the timers did their job.
     */
    public void sweep() {
        reconcileUploads();
        long now = clock.millis();
        for (Map.Entry<ChannelId, Slot> entry : slots.entrySet()) {
            ChannelId channel = entry.getKey();
            Slot slot = entry.getValue();
            NowPlaying playing = slot.playing;
            if (playing != null && playing.endsAtMs() <= now && slot.retryAtMs <= now) {
                due(channel);
                if (!Objects.equals(slot.playing, playing)) {
                    metrics.sweepFixed("end");
                }
                continue;
            }
            Boolean occupied = slot.occupied;
            if (!slot.closed
                    && slot.occupancyRetryAtMs <= now
                    && (occupied == null || occupied != audience.isOccupied(channel))) {
                reconcileOccupancy(channel);
                if (!Objects.equals(slot.occupied, occupied)) {
                    metrics.sweepFixed("occupancy");
                }
            }
        }
    }

    /** Applies the audience's current answer to {@code channel}'s occupied flag (sweep, Ruling R37). */
    private void reconcileOccupancy(ChannelId channel) {
        if (closed.contains(channel)) {
            return;
        }
        try {
            change(
                    channel,
                    (c, timeline, now) -> Change.of(
                            c, timeline.onOccupancy(audience.isOccupied(channel), now, c.items(), c.delay())));
        } catch (RuntimeException e) {
            occupancyFailed(channel, e);
        }
    }

    /** Backs a failed occupancy change off like a failed end: 1, 2, 4 … 30 s, logged on every doubling. */
    private void occupancyFailed(ChannelId channel, RuntimeException e) {
        Slot slot = slots.get(channel);
        if (slot == null) {
            LOG.log(System.Logger.Level.WARNING, "Playback channel " + channel + " could not follow its audience", e);
            return;
        }
        lock(slot);
        try {
            slot.occupancyFailures++;
            long backoff = backoff(slot.occupancyFailures);
            slot.occupancyRetryAtMs = clock.millis() + backoff;
            if (Integer.bitCount(slot.occupancyFailures) == 1) {
                LOG.log(
                        System.Logger.Level.WARNING,
                        "Playback channel " + channel + " could not follow its audience (attempt "
                                + slot.occupancyFailures + "), reconciling in " + backoff + " ms",
                        e);
            }
        } finally {
            slot.lock.unlock();
        }
    }

    private static long backoff(int failures) {
        return Math.min(MAX_RETRY_BACKOFF.toMillis(), SWEEP_PERIOD.toMillis() << Math.min(failures - 1, 20));
    }

    /** Every persisted channel referencing {@code upload}; called only while holding that upload lock. */
    List<ChannelId> channelsWithUpload(UploadId upload) {
        return Objects.requireNonNull(reads.execute(status -> channels.channelsWithUpload(upload)));
    }

    private Slot openSlot(ChannelId channel) {
        if (closed.contains(channel)) {
            throw ExceptionCreator.create(PlaybackErrorCode.CHANNEL_NOT_FOUND);
        }
        return slots.computeIfAbsent(channel, id -> new Slot());
    }

    private <T> @Nullable T applyLocked(ChannelId channel, Slot slot, ChannelChange<T> change, boolean readOnly) {
        TransactionOperations tx = readOnly ? reads : transactions;
        Applied<T> applied = Objects.requireNonNull(tx.execute(status -> {
            long now = clock.millis();
            PlaybackChannel stored = readOnly ? channels.peek(channel) : channels.lock(channel);
            Timeline timeline = slot.timeline;
            if (timeline == null) {
                timeline = Timeline.idle(channel.kind(), false, stored.playlistCursor())
                        .onOccupancy(audience.isOccupied(channel), now, stored.items(), stored.delay())
                        .timeline();
            }
            Change<T> outcome = change.apply(stored, timeline, now);
            PlaybackChannel next = outcome.channel();
            if (next.kind() == ChannelKind.QUEUE
                    && outcome.transition().finished().isPresent()
                    && stored.items().stream()
                            .anyMatch(i -> i.id().equals(outcome.transition()
                                            .finished()
                                            .orElseThrow())
                                    && i.lane() == Lane.QUEUE)) {
                next = next.removeIfPresent(outcome.transition().finished().get());
            }
            Timeline nextTimeline = outcome.transition().timeline().followCursor(next.items());
            if (!channel.isHall()) {
                next = next.withPlaylistCursor(nextTimeline.playlistCursor());
            }
            if (!next.equals(stored)) {
                if (readOnly) {
                    throw new IllegalStateException("a read-only look changed channel " + channel);
                }
                channels.save(next);
            }
            int boost = stages.enabled() ? slot.boostMs : 0;
            if (!Objects.equals(slot.playing, nextTimeline.nowPlaying())) {
                boost = nextTimeline.playing() ? slot.margins.nextBoost(boost) : 0;
                if (nextTimeline.playing()) {
                    int delay = Math.min(ListenerDelay.MAX_MS, next.delay().ms() + boost);
                    nextTimeline = nextTimeline.withStartingDelay(now, new ListenerDelay(delay));
                }
            }
            return new Applied<>(next, nextTimeline, boost, outcome.result());
        }));
        // Committed. Nothing below may throw: the view leaves out what it cannot look up.
        boolean changed = slot.timeline == null
                || !applied.timeline().equals(slot.timeline)
                || !applied.channel().equals(slot.channel);
        if (!Objects.equals(slot.playing, applied.timeline().nowPlaying())) {
            NowPlaying stopped = slot.playing;
            if (stopped != null && clock.millis() >= stopped.endsAtMs()) {
                metrics.advanceLateness(clock.millis() - stopped.endsAtMs());
            }
            endStage(channel, slot);
            slot.margins = new PerformMargins(slot.lastReports);
            NowPlaying started = applied.timeline().nowPlaying();
            if (stages.enabled() && !channel.isHall() && started != null) {
                QueueItem item = applied.channel().item(started.itemId());
                if (item.perform() && audience.isInside(item.addedBy(), channel)) {
                    stages.begin(channel, item.id(), item.addedBy());
                    slot.stageItem = item.id();
                }
            }
        }
        PlaybackStateView view =
                changed || slot.view == null ? view(channel, applied.channel(), applied.timeline()) : null;
        slot.boostMs = applied.boost();
        metrics.boost(channel, slot.boostMs);
        slot.timeline = applied.timeline();
        slot.playing = applied.timeline().nowPlaying();
        slot.channel = applied.channel();
        slot.failures = 0;
        slot.retryAtMs = 0;
        slot.occupied = applied.timeline().occupied();
        slot.occupancyFailures = 0;
        slot.occupancyRetryAtMs = 0;
        rearm(channel, slot);
        if (view != null) {
            slot.view = view;
            publish(channel, view);
        }
        return applied.result();
    }

    private void lock(Slot slot) {
        Runnable observed = metrics.lockWait();
        slot.lock.lock();
        observed.run();
    }

    private void endStage(ChannelId channel, Slot slot) {
        if (slot.stageItem != null) {
            stages.end(channel, slot.stageItem);
            slot.stageItem = null;
        }
    }

    /** Reports touch existing memory only: never initialize a channel or access storage. */
    public void reportMargin(
            ChannelId channel, MemberId reporter, String itemId, long chunks, long lateChunks, int min, int p01) {
        if (!stages.enabled() || channel.isHall()) {
            return;
        }
        Slot slot = slots.get(channel);
        if (slot == null) {
            return;
        }
        lock(slot);
        try {
            NowPlaying playing = slot.playing;
            PlaybackChannel stored = slot.channel;
            if (slot.closed
                    || playing == null
                    || stored == null
                    || !playing.itemId().value().equals(itemId)
                    || !audience.isInside(reporter, channel)) {
                LOG.log(System.Logger.Level.DEBUG, "Ignored stale or out-of-channel perform margin report");
                return;
            }
            QueueItem item = stored.item(playing.itemId());
            if (!item.perform() || item.addedBy(reporter)) {
                LOG.log(System.Logger.Level.DEBUG, "Ignored non-listener perform margin report");
                return;
            }
            if (!slot.margins.accept(reporter, clock.millis(), chunks, lateChunks, min, p01)) {
                LOG.log(System.Logger.Level.DEBUG, "Ignored invalid or frequent perform margin report");
            }
        } finally {
            slot.lock.unlock();
        }
    }

    /** After every change: exactly one timer, at the playing item's end (none when idle). */
    private void rearm(ChannelId channel, Slot slot) {
        try {
            slot.cancelTimer();
            NowPlaying now = slot.playing;
            if (now != null) {
                slot.timer = scheduler.schedule(Instant.ofEpochMilli(now.endsAtMs()), () -> due(channel));
            }
        } catch (RuntimeException e) {
            // The change is committed. Install/publish it; the recovery sweep also checks due channels.
            LOG.log(System.Logger.Level.WARNING, "Could not arm playback timer of " + channel, e);
        }
    }

    /**
     * The playing item's end (timer or sweep). Fired early, it re-arms (the change re-arms after any outcome); failed,
     * it waits for the sweep after an exponential backoff.
     */
    private void due(ChannelId channel) {
        if (closed.contains(channel)) {
            return;
        }
        try {
            change(channel, (c, timeline, now) -> {
                // A stale occupied flag (a lost "emptied") must not move an empty channel on: the audience wins.
                boolean actual = audience.isOccupied(channel);
                return Change.of(
                        c,
                        actual != timeline.occupied()
                                ? timeline.onOccupancy(actual, now, c.items(), c.delay())
                                : timeline.onDue(now, c.items(), c.delay()));
            });
        } catch (RuntimeException e) {
            Slot slot = slots.get(channel);
            if (slot == null) {
                return;
            }
            lock(slot);
            try {
                slot.failures++;
                long backoff = backoff(slot.failures);
                slot.retryAtMs = clock.millis() + backoff;
                // Log the first failure and then every doubling, not once a second.
                if (Integer.bitCount(slot.failures) == 1) {
                    LOG.log(
                            System.Logger.Level.WARNING,
                            "Playback channel " + channel + " could not move on (attempt " + slot.failures
                                    + "), retrying in " + backoff + " ms",
                            e);
                }
            } finally {
                slot.lock.unlock();
            }
        }
    }

    private void publish(ChannelId channel, PlaybackStateView view) {
        try {
            signs.publish(view);
        } catch (RuntimeException e) {
            LOG.log(System.Logger.Level.WARNING, "Could not enqueue studio sign " + channel, e);
        }
        try {
            publisher.publish(channel, view);
        } catch (RuntimeException e) {
            // The state is committed and served by stateOf; clients that missed it ask again (RequestPlayback).
            LOG.log(System.Logger.Level.WARNING, "Publishing playback state of " + channel + " failed", e);
        }
    }

    private PlaybackStateView view(ChannelId channel, PlaybackChannel stored, Timeline timeline) {
        Map<UploadId, UploadRef> details = uploadDetails(stored.items());
        NowPlaying now = timeline.nowPlaying();
        NowPlayingView nowPlaying = null;
        if (now != null && stored.contains(now.itemId())) {
            nowPlaying = new NowPlayingView(
                    itemView(stored.item(now.itemId()), details), now.startedAtMs(), now.delayMs(), now.fromPlaylist());
        }
        List<ItemView> upcoming = stored.upcoming(timeline.playingId()).stream()
                .map(item -> itemView(item, details))
                .toList();
        List<QueueItem> playlist = stored.playlistItems();
        int playlistSize = !channel.isHall() ? playlist.size() : 0;
        int playlistIndex = 0;
        if (playlistSize > 0 && now != null && now.fromPlaylist()) {
            for (int i = 0; i < playlistSize; i++) {
                if (playlist.get(i).id().equals(now.itemId())) {
                    playlistIndex = i + 1;
                    break;
                }
            }
        }
        return new PlaybackStateView(
                channel,
                versions.incrementAndGet(),
                nowPlaying,
                upcoming,
                stored.delay().ms(),
                stored.queuePolicy(),
                timeline.playlistNext(stored.items()).stream()
                        .map(item -> itemView(item, details))
                        .toList(),
                playlistSize,
                playlistIndex);
    }

    /** One item as clients see it; upload details are best effort (never throws). */
    ItemView itemView(QueueItem item) {
        return itemView(item, uploadDetails(List.of(item)));
    }

    private static ItemView itemView(QueueItem item, Map<UploadId, UploadRef> details) {
        UploadRef upload = item.source() == ItemSource.UPLOAD ? details.get(new UploadId(item.sourceRef())) : null;
        return ItemView.of(item, upload);
    }

    /**
     * Cover information of the uploads among {@code items}, in one lookup. A failing lookup gives none (the items
     * are listed from their stored fields, without cover information) instead of failing a committed change.
     */
    private Map<UploadId, UploadRef> uploadDetails(List<QueueItem> items) {
        List<UploadId> ids = new ArrayList<>();
        for (QueueItem item : items) {
            if (item.source() == ItemSource.UPLOAD) {
                ids.add(new UploadId(item.sourceRef()));
            }
        }
        if (ids.isEmpty()) {
            return Map.of();
        }
        try {
            return uploads.findAll(ids);
        } catch (RuntimeException e) {
            LOG.log(System.Logger.Level.WARNING, "Upload details unavailable, state sent without them", e);
            return Map.of();
        }
    }

    private static TransactionOperations template(PlatformTransactionManager transactionManager, boolean readOnly) {
        TransactionTemplate template = new TransactionTemplate(transactionManager);
        template.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
        template.setReadOnly(readOnly);
        return template;
    }

    private record Applied<T>(
            PlaybackChannel channel,
            Timeline timeline,
            int boost,
            @Nullable T result) {}

    /** One channel's memory, guarded by its lock ({@link #playing} and {@link #retryAtMs} are also read by the sweep). */
    private static final class Slot {
        final ReentrantLock lock = new ReentrantLock();

        @Nullable
        Timeline timeline;

        volatile @Nullable NowPlaying playing;

        @Nullable
        PlaybackChannel channel;

        @Nullable
        PlaybackStateView view;

        PlaybackScheduler.@Nullable Scheduled timer;
        boolean closed;
        int boostMs;
        final Map<MemberId, Long> lastReports = new java.util.HashMap<>();
        PerformMargins margins = new PerformMargins(lastReports);

        @Nullable
        ItemId stageItem;

        int failures;
        volatile long retryAtMs;

        /** The timeline's occupied flag, for the sweep's reconcile; null until the timeline exists. */
        volatile @Nullable Boolean occupied;

        int occupancyFailures;
        volatile long occupancyRetryAtMs;

        void cancelTimer() {
            if (timer != null) {
                timer.cancel();
                timer = null;
            }
        }
    }
}
