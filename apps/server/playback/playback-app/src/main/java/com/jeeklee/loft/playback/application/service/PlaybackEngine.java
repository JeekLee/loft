package com.jeeklee.loft.playback.application.service;

import com.jeeklee.loft.playback.application.port.ChannelAudience;
import com.jeeklee.loft.playback.application.port.PlaybackPublisher;
import com.jeeklee.loft.playback.application.port.PlaybackScheduler;
import com.jeeklee.loft.playback.application.port.UploadLookup;
import com.jeeklee.loft.playback.application.port.UploadLookup.UploadRef;
import com.jeeklee.loft.playback.application.repository.PlaybackChannelRepository;
import com.jeeklee.loft.playback.domain.model.ChannelId;
import com.jeeklee.loft.playback.domain.model.ChannelKind;
import com.jeeklee.loft.playback.domain.model.ItemSource;
import com.jeeklee.loft.playback.domain.model.NowPlaying;
import com.jeeklee.loft.playback.domain.model.PlaybackChannel;
import com.jeeklee.loft.playback.domain.model.QueueItem;
import com.jeeklee.loft.playback.domain.model.Timeline;
import com.jeeklee.loft.playback.domain.model.Transition;
import com.jeeklee.loft.playback.domain.model.UploadId;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Objects;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.locks.ReentrantLock;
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
 * item a queue finished, and saves. Only after the commit does the engine keep the new timeline, re-arm the end
 * timer and publish the new state with a new version — so a refused or failed change leaves memory, storage and
 * clients as they were. The world actor never calls in here (occupancy arrives from an executor, M5 P6).
 *
 * <p>A channel's timeline starts the first time it is touched: IDLE, occupied as {@link ChannelAudience} says,
 * and (if occupied with items stored) playing its next item — that is how a restarted server resumes a queue.
 *
 * <p>Versions (ruling R12): one counter from boot epoch ms × 1000, so every published state is above every
 * state this server published before and above every state an earlier boot published.
 */
@Service
public class PlaybackEngine {

    private static final System.Logger LOG = System.getLogger(PlaybackEngine.class.getName());

    /** A failed end-of-item change is retried after this long (a database blip must not stall a channel). */
    static final Duration RETRY_AFTER = Duration.ofSeconds(1);

    private final PlaybackChannelRepository channels;
    private final ChannelAudience audience;
    private final UploadLookup uploads;
    private final PlaybackPublisher publisher;
    private final PlaybackScheduler scheduler;
    private final Clock clock;
    private final TransactionOperations transactions;
    private final AtomicLong versions;
    private final ConcurrentHashMap<ChannelId, Slot> slots = new ConcurrentHashMap<>();

    @Autowired
    public PlaybackEngine(
            PlaybackChannelRepository channels,
            ChannelAudience audience,
            UploadLookup uploads,
            PlaybackPublisher publisher,
            PlaybackScheduler scheduler,
            Clock clock,
            PlatformTransactionManager transactionManager) {
        this(channels, audience, uploads, publisher, scheduler, clock, requiresNew(transactionManager));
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
        this.channels = channels;
        this.audience = audience;
        this.uploads = uploads;
        this.publisher = publisher;
        this.scheduler = scheduler;
        this.clock = clock;
        this.transactions = transactions;
        this.versions = new AtomicLong(clock.millis() * 1_000);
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

    /** Applies {@code change} to {@code channel} (see the class comment). Callers check the channel exists. */
    public <T> @Nullable T change(ChannelId channel, ChannelChange<T> change) {
        while (true) {
            Slot slot = slots.computeIfAbsent(channel, id -> new Slot());
            slot.lock.lock();
            try {
                if (slot.closed) {
                    continue;
                }
                return applyLocked(channel, slot, change);
            } finally {
                slot.lock.unlock();
            }
        }
    }

    /** The channel's current state, the same object (same version) the audience got last. */
    public PlaybackStateView stateOf(ChannelId channel) {
        while (true) {
            Slot slot = slots.computeIfAbsent(channel, id -> new Slot());
            slot.lock.lock();
            try {
                if (slot.closed) {
                    continue;
                }
                if (slot.view == null) {
                    applyLocked(channel, slot, (c, timeline, now) -> Change.of(c, timeline.unchanged()));
                }
                return Objects.requireNonNull(slot.view);
            } finally {
                slot.lock.unlock();
            }
        }
    }

    /** The channel's audience emptied ({@code false}: the playing item counts as played) or filled. */
    public void occupancyChanged(ChannelId channel, boolean occupied) {
        change(channel, (c, timeline, now) -> Change.of(c, timeline.onOccupancy(occupied, now, c.items(), c.delay())));
    }

    /**
     * Forgets a channel (a revoked or returned studio): its items and setting are deleted, its timer cancelled,
     * and its audience gets one last, empty state.
     */
    public void close(ChannelId channel) {
        Slot slot = slots.computeIfAbsent(channel, id -> new Slot());
        slot.lock.lock();
        try {
            if (slot.closed) {
                return;
            }
            transactions.executeWithoutResult(status -> channels.delete(channel));
            slot.closed = true;
            slot.cancelTimer();
            slots.remove(channel, slot);
            PlaybackChannel empty = PlaybackChannel.empty(channel);
            Timeline idle = Timeline.idle(channel.kind(), false);
            publish(channel, slot, empty, idle);
        } finally {
            slot.lock.unlock();
        }
    }

    /** Every channel with an item playing {@code upload}, for {@code QueueService.removeUpload}. */
    List<ChannelId> channelsWithUpload(UploadId upload) {
        return Objects.requireNonNull(transactions.execute(status -> channels.channelsWithUpload(upload)));
    }

    private <T> @Nullable T applyLocked(ChannelId channel, Slot slot, ChannelChange<T> change) {
        Applied<T> applied = Objects.requireNonNull(transactions.execute(status -> {
            long now = clock.millis();
            PlaybackChannel stored = channels.lock(channel);
            Timeline timeline = slot.timeline;
            if (timeline == null) {
                timeline = Timeline.idle(channel.kind(), false)
                        .onOccupancy(audience.isOccupied(channel), now, stored.items(), stored.delay())
                        .timeline();
            }
            Change<T> outcome = change.apply(stored, timeline, now);
            PlaybackChannel next = outcome.channel();
            if (next.kind() == ChannelKind.QUEUE
                    && outcome.transition().finished().isPresent()) {
                next = next.removeIfPresent(outcome.transition().finished().get());
            }
            if (!next.equals(stored)) {
                channels.save(next);
            }
            return new Applied<>(next, outcome.transition().timeline(), outcome.result());
        }));
        boolean firstLook = slot.timeline == null;
        boolean changed = firstLook
                || !applied.timeline().equals(slot.timeline)
                || !applied.channel().equals(slot.channel);
        slot.timeline = applied.timeline();
        slot.channel = applied.channel();
        if (changed || slot.view == null) {
            rearm(channel, slot);
            publish(channel, slot, applied.channel(), applied.timeline());
        }
        return applied.result();
    }

    private void rearm(ChannelId channel, Slot slot) {
        slot.cancelTimer();
        NowPlaying now = slot.timeline == null ? null : slot.timeline.nowPlaying();
        if (now != null) {
            slot.timer = scheduler.schedule(Instant.ofEpochMilli(now.endsAtMs()), () -> due(channel));
        }
    }

    /** The playing item's end: move on (or, after a failure, try again shortly). */
    private void due(ChannelId channel) {
        try {
            change(channel, (c, timeline, now) -> Change.of(c, timeline.onDue(now, c.items(), c.delay())));
        } catch (RuntimeException e) {
            LOG.log(
                    System.Logger.Level.WARNING,
                    "Playback channel " + channel + " could not move on, retrying in " + RETRY_AFTER,
                    e);
            Slot slot = slots.get(channel);
            if (slot != null) {
                slot.lock.lock();
                try {
                    slot.cancelTimer();
                    slot.timer = scheduler.schedule(clock.instant().plus(RETRY_AFTER), () -> due(channel));
                } finally {
                    slot.lock.unlock();
                }
            }
        }
    }

    private void publish(ChannelId channel, Slot slot, PlaybackChannel stored, Timeline timeline) {
        PlaybackStateView view = view(channel, stored, timeline);
        slot.view = view;
        try {
            publisher.publish(channel, view);
        } catch (RuntimeException e) {
            // The state is committed and served by stateOf; clients that missed it ask again (RequestPlayback).
            LOG.log(System.Logger.Level.WARNING, "Publishing playback state of " + channel + " failed", e);
        }
    }

    private PlaybackStateView view(ChannelId channel, PlaybackChannel stored, Timeline timeline) {
        NowPlaying now = timeline.nowPlaying();
        NowPlayingView nowPlaying = null;
        if (now != null && stored.contains(now.itemId())) {
            nowPlaying = new NowPlayingView(itemView(stored.item(now.itemId())), now.startedAtMs(), now.delayMs());
        }
        List<ItemView> upcoming = stored.upcoming(timeline.playingId()).stream()
                .map(this::itemView)
                .toList();
        return new PlaybackStateView(
                channel,
                versions.incrementAndGet(),
                nowPlaying,
                upcoming,
                stored.delay().ms());
    }

    ItemView itemView(QueueItem item) {
        UploadRef upload = null;
        if (item.source() == ItemSource.UPLOAD) {
            upload = uploads.find(new UploadId(item.sourceRef())).orElse(null);
        }
        return ItemView.of(item, upload);
    }

    private static TransactionOperations requiresNew(PlatformTransactionManager transactionManager) {
        TransactionTemplate template = new TransactionTemplate(transactionManager);
        template.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
        return template;
    }

    private record Applied<T>(
            PlaybackChannel channel,
            Timeline timeline,
            @Nullable T result) {}

    /** One channel's memory, guarded by its lock. */
    private static final class Slot {
        final ReentrantLock lock = new ReentrantLock();

        @Nullable
        Timeline timeline;

        @Nullable
        PlaybackChannel channel;

        @Nullable
        PlaybackStateView view;

        PlaybackScheduler.@Nullable Scheduled timer;
        boolean closed;

        void cancelTimer() {
            if (timer != null) {
                timer.cancel();
                timer = null;
            }
        }
    }
}
