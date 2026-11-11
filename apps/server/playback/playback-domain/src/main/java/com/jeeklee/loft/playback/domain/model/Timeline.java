package com.jeeklee.loft.playback.domain.model;

import com.jeeklee.loft.playback.domain.exception.PlaybackErrorCode;
import com.jeeklee.loft.shared.annotation.CheckReturnValue;
import com.jeeklee.loft.shared.exception.ExceptionCreator;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import org.jspecify.annotations.Nullable;

/**
 * A channel's playback timeline (in memory, ruling R2): IDLE or PLAYING one {@link NowPlaying}. Pure: every event
 * takes the server time and the channel's items in play order and returns a {@link Transition}.
 *
 * <ul>
 *   <li>A new item starts {@value #START_LEAD_MS} ms ahead so every listener can load it, and never so early that
 *       a shorter delay lets it overlap the previous one on the listeners' side (ruling R6):
 *       {@code startedAt = max(now + 1500, prevEnd + max(0, prevDelay − nextDelay))}. Its delay is the channel's
 *       setting at that moment and stays fixed for the item.
 *   <li>It moves on when the item ends ({@link #onDue}), when the playing item is skipped or removed, when the
 *       channel empties (the playing item counts as played, then IDLE — ruling R5) and when it fills again or gets
 *       an item while IDLE (the next item starts from 0).
 *   <li>A skip that names an item that is no longer playing is {@code PLY-007}: two skips (or an end and a skip)
 *       in the same instant move on once.
 *   <li>A queue ({@link ChannelKind#QUEUE}) plays its first item that has not just finished; a playlist
 *       ({@link ChannelKind#PLAYLIST}) plays the item after its cursor (the last started item) and wraps to the
 *       first; when the cursor's item was removed, the first item positioned after it.
 * </ul>
 *
 * @param occupied whether anyone is in the channel's audience; an empty channel never plays
 * @param nowPlaying null when IDLE
 * @param cursor the last item a playlist started (null before the first)
 * @param lastEndMs server time the previous item stopped (null before the first stop)
 * @param lastDelayMs that item's delay
 */
@CheckReturnValue
public record Timeline(
        ChannelKind kind,
        boolean occupied,
        @Nullable NowPlaying nowPlaying,
        @Nullable Cursor cursor,
        @Nullable Long lastEndMs,
        int lastDelayMs,
        @Nullable Cursor playlistCursor,
        boolean playlistFallback) {

    public Timeline(
            ChannelKind kind,
            boolean occupied,
            @Nullable NowPlaying nowPlaying,
            @Nullable Cursor cursor,
            @Nullable Long lastEndMs,
            int lastDelayMs) {
        this(kind, occupied, nowPlaying, cursor, lastEndMs, lastDelayMs, null, false);
    }

    public static Timeline idle(ChannelKind kind, boolean occupied, @Nullable Cursor playlistCursor, boolean fallback) {
        return new Timeline(kind, occupied, null, null, null, 0, playlistCursor, fallback);
    }

    /** How far ahead of "now" a new item starts (ruling R6). */
    public static final long START_LEAD_MS = 1_500;

    /** Where a playlist stands: the last item it started and that item's position then. */
    public record Cursor(ItemId itemId, long position) {}

    public Timeline {
        Objects.requireNonNull(kind, "kind");
    }

    public static Timeline idle(ChannelKind kind, boolean occupied) {
        return new Timeline(kind, occupied, null, null, null, 0);
    }

    public boolean playing() {
        return nowPlaying != null;
    }

    public Optional<NowPlaying> current() {
        return Optional.ofNullable(nowPlaying);
    }

    /** The playing item's id, null when IDLE. */
    public @Nullable ItemId playingId() {
        return nowPlaying == null ? null : nowPlaying.itemId();
    }

    /** An item was added: an IDLE channel with people in it starts playing right away. */
    public Transition onItemAdded(long nowMs, List<QueueItem> items, ListenerDelay delay) {
        if (nowPlaying != null || !occupied) {
            return unchanged();
        }
        return startNext(nowMs, items, delay, null, Optional.empty());
    }

    /** {@code removed} is gone from {@code items}: removing the playing item is a skip; anything else no change. */
    public Transition onItemRemoved(ItemId removed, long nowMs, List<QueueItem> items, ListenerDelay delay) {
        if (nowPlaying == null || !nowPlaying.itemId().equals(removed)) {
            return unchanged();
        }
        return stopAndAdvance(nowMs, nowMs, items, delay);
    }

    /** Skip the playing item, which must be {@code expected} ({@code PLY-007} otherwise). */
    public Transition onSkip(ItemId expected, long nowMs, List<QueueItem> items, ListenerDelay delay) {
        if (nowPlaying == null || !nowPlaying.itemId().equals(expected)) {
            throw ExceptionCreator.create(PlaybackErrorCode.ITEM_NOT_FOUND);
        }
        return stopAndAdvance(nowMs, nowMs, items, delay);
    }

    /**
     * The channel emptied ({@code occupied=false}: the playing item counts as played, IDLE) or filled
     * ({@code occupied=true}: an IDLE channel starts its next item).
     */
    public Transition onOccupancy(boolean nowOccupied, long nowMs, List<QueueItem> items, ListenerDelay delay) {
        if (nowOccupied == occupied) {
            return unchanged();
        }
        if (!nowOccupied) {
            if (nowPlaying == null) {
                return new Transition(withOccupied(false), Optional.empty(), true);
            }
            Timeline stopped = new Timeline(
                    kind, false, null, cursor, nowMs, nowPlaying.delayMs(), playlistCursor, playlistFallback);
            return new Transition(stopped, Optional.of(nowPlaying.itemId()), true);
        }
        Timeline filled = withOccupied(true);
        if (nowPlaying != null) {
            return new Transition(filled, Optional.empty(), true);
        }
        Transition started = filled.startNext(nowMs, items, delay, null, Optional.empty());
        return new Transition(started.timeline(), Optional.empty(), true);
    }

    /** The scheduled end: when the playing item is over at {@code nowMs}, the next one starts; otherwise nothing. */
    public Transition onDue(long nowMs, List<QueueItem> items, ListenerDelay delay) {
        if (nowPlaying == null || nowMs < nowPlaying.endsAtMs()) {
            return unchanged();
        }
        return stopAndAdvance(nowPlaying.endsAtMs(), nowMs, items, delay);
    }

    private Transition stopAndAdvance(long endedAtMs, long nowMs, List<QueueItem> items, ListenerDelay delay) {
        NowPlaying stopping = Objects.requireNonNull(nowPlaying);
        Timeline stopped = new Timeline(
                kind, occupied, null, cursor, endedAtMs, stopping.delayMs(), playlistCursor, playlistFallback);
        if (!occupied) {
            return new Transition(stopped, Optional.of(stopping.itemId()), true);
        }
        return stopped.startNext(nowMs, items, delay, stopping.itemId(), Optional.of(stopping.itemId()));
    }

    private Transition startNext(
            long nowMs,
            List<QueueItem> items,
            ListenerDelay delay,
            @Nullable ItemId justFinished,
            Optional<ItemId> finished) {
        QueueItem next = next(items, justFinished);
        if (next == null) {
            return new Transition(this, finished, finished.isPresent());
        }
        NowPlaying started = new NowPlaying(
                next.id(), nextStartAt(nowMs, delay), next.duration().ms(), delay.ms(), next.lane() == Lane.PLAYLIST);
        Timeline playing = new Timeline(
                kind,
                occupied,
                started,
                new Cursor(next.id(), next.position()),
                lastEndMs,
                lastDelayMs,
                next.lane() == Lane.PLAYLIST ? new Cursor(next.id(), next.position()) : playlistCursor,
                playlistFallback);
        return new Transition(playing, finished, true);
    }

    /** Apply an effective delay to a newly started item, before publishing it; never used during that item. */
    public Timeline withStartingDelay(long nowMs, ListenerDelay delay) {
        if (nowPlaying == null) {
            return this;
        }
        return new Timeline(
                kind,
                occupied,
                new NowPlaying(
                        nowPlaying.itemId(),
                        nextStartAt(nowMs, delay),
                        nowPlaying.durationMs(),
                        delay.ms(),
                        nowPlaying.fromPlaylist()),
                cursor,
                lastEndMs,
                lastDelayMs,
                playlistCursor,
                playlistFallback);
    }

    private long nextStartAt(long nowMs, ListenerDelay delay) {
        long startedAt = nowMs + START_LEAD_MS;
        return lastEndMs == null ? startedAt : Math.max(startedAt, lastEndMs + Math.max(0, lastDelayMs - delay.ms()));
    }

    private @Nullable QueueItem next(List<QueueItem> items, @Nullable ItemId justFinished) {
        if (kind == ChannelKind.QUEUE) {
            QueueItem queued = items.stream()
                    .filter(i -> i.lane() == Lane.QUEUE)
                    .filter(i -> !i.id().equals(justFinished))
                    .findFirst()
                    .orElse(null);
            if (queued != null || !playlistFallback) return queued;
            return after(items.stream().filter(i -> i.lane() == Lane.PLAYLIST).toList(), playlistCursor);
        }
        return after(items, cursor);
    }

    private static @Nullable QueueItem after(List<QueueItem> items, @Nullable Cursor cursor) {
        if (items.isEmpty()) return null;
        if (cursor == null) return items.get(0);
        for (int i = 0; i < items.size(); i++) {
            if (items.get(i).id().equals(cursor.itemId())) return items.get((i + 1) % items.size());
        }
        return items.stream()
                .filter(i -> i.position() > cursor.position())
                .findFirst()
                .orElse(items.get(0));
    }

    /** Distinct default songs after the cursor, wrapping once and excluding the currently playing song. */
    public List<QueueItem> playlistNext(List<QueueItem> items) {
        List<QueueItem> lane =
                items.stream().filter(i -> i.lane() == Lane.PLAYLIST).toList();
        if (!playlistFallback || lane.size() <= 1) return List.of();
        QueueItem first = after(lane, playlistCursor);
        int start = lane.indexOf(first);
        java.util.ArrayList<QueueItem> result = new java.util.ArrayList<>();
        for (int n = 0; n < lane.size() && result.size() < 3; n++) {
            QueueItem item = lane.get((start + n) % lane.size());
            if (!item.id().equals(playingId())) result.add(item);
        }
        return List.copyOf(result);
    }

    private Timeline withOccupied(boolean value) {
        return new Timeline(kind, value, nowPlaying, cursor, lastEndMs, lastDelayMs, playlistCursor, playlistFallback);
    }

    /**
     * The same timeline with the cursor's position taken from {@code items} (after a move renumbered them), so a
     * later "first item after the cursor" means the cursor's place in the current order. Unchanged when the cursor's
     * item is not among {@code items}.
     */
    public Timeline followCursor(List<QueueItem> items) {
        return new Timeline(
                kind,
                occupied,
                nowPlaying,
                followed(cursor, items),
                lastEndMs,
                lastDelayMs,
                followed(playlistCursor, items),
                playlistFallback);
    }

    private static @Nullable Cursor followed(@Nullable Cursor cursor, List<QueueItem> items) {
        if (cursor == null) return null;
        return items.stream()
                .filter(i -> i.id().equals(cursor.itemId()))
                .map(i -> new Cursor(i.id(), i.position()))
                .findFirst()
                .orElse(cursor);
    }

    /** No event: this timeline as it is. */
    public Transition unchanged() {
        return new Transition(this, Optional.empty(), false);
    }
}
