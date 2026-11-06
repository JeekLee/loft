package com.jeeklee.loft.playback.domain.model;

import com.jeeklee.loft.playback.domain.exception.PlaybackErrorCode;
import com.jeeklee.loft.shared.annotation.CheckReturnValue;
import com.jeeklee.loft.shared.exception.ExceptionCreator;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;
import org.jspecify.annotations.Nullable;

/**
 * A channel's stored state (aggregate): its delay and queue policy settings and its items in play order. What is playing
 * right now is not here — that is the in-memory {@link Timeline} (ruling R2); methods that must leave the playing
 * item alone take its id as {@code playing}.
 *
 * <p>Limits (ruling R14): a studio queue holds at most {@value #MAX_WAITING} waiting items and
 * {@value #MAX_WAITING_PER_MEMBER} per adder; the playing item counts for neither. The hall playlist holds at most
 * {@value #MAX_WAITING} items. Over a limit is {@code PLY-004}.
 */
@CheckReturnValue
public record PlaybackChannel(ChannelId id, ListenerDelay delay, List<QueueItem> items, QueuePolicy queuePolicy) {

    public static final int MAX_WAITING = 50;
    public static final int MAX_WAITING_PER_MEMBER = 5;

    public PlaybackChannel(ChannelId id, ListenerDelay delay, List<QueueItem> items) {
        this(id, delay, items, QueuePolicy.ANYONE);
    }

    public PlaybackChannel {
        Objects.requireNonNull(queuePolicy, "queuePolicy");
        Objects.requireNonNull(id, "id");
        Objects.requireNonNull(delay, "delay");
        List<QueueItem> sorted = new ArrayList<>(items);
        sorted.sort(Comparator.comparingLong(QueueItem::position));
        for (int i = 0; i < sorted.size(); i++) {
            if (!sorted.get(i).channelId().equals(id)) {
                throw new IllegalArgumentException("item " + sorted.get(i).id() + " is not in channel " + id);
            }
            if (i > 0 && sorted.get(i).position() == sorted.get(i - 1).position()) {
                throw new IllegalArgumentException(
                        "two items share position " + sorted.get(i).position());
            }
        }
        items = List.copyOf(sorted);
    }

    public static PlaybackChannel empty(ChannelId id) {
        return new PlaybackChannel(id, ListenerDelay.DEFAULT, List.of());
    }

    public ChannelKind kind() {
        return id.kind();
    }

    /** The position a new last item takes. */
    public long nextPosition() {
        return items.isEmpty() ? 1 : items.get(items.size() - 1).position() + 1;
    }

    /** {@code item} appended at the end ({@code PLY-004} over a limit). */
    public PlaybackChannel add(QueueItem item, @Nullable ItemId playing) {
        if (!item.channelId().equals(id)) {
            throw new IllegalArgumentException("item belongs to " + item.channelId());
        }
        List<QueueItem> waiting = upcoming(playing);
        if (waiting.size() >= MAX_WAITING) {
            throw ExceptionCreator.create(PlaybackErrorCode.QUEUE_FULL);
        }
        if (kind() == ChannelKind.QUEUE
                && waiting.stream().filter(i -> i.addedBy(item.addedBy())).count() >= MAX_WAITING_PER_MEMBER) {
            throw ExceptionCreator.create(PlaybackErrorCode.QUEUE_FULL);
        }
        List<QueueItem> next = new ArrayList<>(items);
        next.add(item.withPosition(nextPosition()));
        return new PlaybackChannel(id, delay, next, queuePolicy);
    }

    /** The item {@code itemId} ({@code PLY-007} when it is not in this channel). */
    public QueueItem item(ItemId itemId) {
        return items.stream()
                .filter(i -> i.id().equals(itemId))
                .findFirst()
                .orElseThrow(() -> ExceptionCreator.create(PlaybackErrorCode.ITEM_NOT_FOUND));
    }

    public boolean contains(ItemId itemId) {
        return items.stream().anyMatch(i -> i.id().equals(itemId));
    }

    /** Without {@code itemId} ({@code PLY-007} when it is not here). */
    public PlaybackChannel remove(ItemId itemId) {
        QueueItem gone = item(itemId);
        return new PlaybackChannel(
                id, delay, items.stream().filter(i -> !i.equals(gone)).toList(), queuePolicy);
    }

    /** Without {@code itemId} when it is here, unchanged otherwise (an item a finished timeline already dropped). */
    public PlaybackChannel removeIfPresent(ItemId itemId) {
        return contains(itemId) ? remove(itemId) : this;
    }

    /** Without the items that play upload {@code uploadId}. */
    public PlaybackChannel removeUpload(UploadId uploadId) {
        return new PlaybackChannel(
                id, delay, items.stream().filter(i -> !playsUpload(i, uploadId)).toList(), queuePolicy);
    }

    /** The items that play upload {@code uploadId}, in play order. */
    public List<QueueItem> itemsOfUpload(UploadId uploadId) {
        return items.stream().filter(i -> playsUpload(i, uploadId)).toList();
    }

    /**
     * {@code itemId} moved to {@code newIndex} of {@link #upcoming(ItemId)} (clamped to the list), positions
     * renumbered 1..n. In a queue the playing item cannot move ({@code PLY-007}: it is not waiting) and stays first.
     */
    public PlaybackChannel move(ItemId itemId, int newIndex, @Nullable ItemId playing) {
        QueueItem moving = item(itemId);
        List<QueueItem> order = new ArrayList<>(upcoming(playing));
        if (!order.remove(moving)) {
            throw ExceptionCreator.create(PlaybackErrorCode.ITEM_NOT_FOUND);
        }
        order.add(Math.clamp(newIndex, 0, order.size()), moving);
        if (order.size() < items.size()) {
            // A queue's playing item (the only one upcoming leaves out) keeps the front.
            order.add(0, item(Objects.requireNonNull(playing)));
        }
        List<QueueItem> renumbered = new ArrayList<>(order.size());
        for (int i = 0; i < order.size(); i++) {
            renumbered.add(order.get(i).withPosition(i + 1L));
        }
        return new PlaybackChannel(id, delay, renumbered, queuePolicy);
    }

    public PlaybackChannel withQueuePolicy(QueuePolicy policy) {
        return new PlaybackChannel(id, delay, items, policy);
    }

    public PlaybackChannel withDelay(ListenerDelay newDelay) {
        return new PlaybackChannel(id, newDelay, items, queuePolicy);
    }

    /** No items; the channel settings stay. */
    public PlaybackChannel cleared() {
        return new PlaybackChannel(id, delay, List.of(), queuePolicy);
    }

    /**
     * What a client lists under the now-playing item: a queue's items without the playing one; the hall's whole
     * playlist (it loops, so the playing item is part of the list the admin edits).
     */
    public List<QueueItem> upcoming(@Nullable ItemId playing) {
        if (kind() == ChannelKind.PLAYLIST || playing == null) {
            return items;
        }
        return items.stream().filter(i -> !i.id().equals(playing)).toList();
    }

    private static boolean playsUpload(QueueItem item, UploadId uploadId) {
        return item.source() == ItemSource.UPLOAD && item.sourceRef().equals(uploadId.value());
    }
}
