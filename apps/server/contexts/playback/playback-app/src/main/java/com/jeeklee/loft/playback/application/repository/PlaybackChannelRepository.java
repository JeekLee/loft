package com.jeeklee.loft.playback.application.repository;

import com.jeeklee.loft.playback.domain.model.channel.ChannelId;
import com.jeeklee.loft.playback.domain.model.channel.ItemId;
import com.jeeklee.loft.playback.domain.model.channel.PlaybackChannel;
import com.jeeklee.loft.playback.domain.model.channel.QueueItem;
import com.jeeklee.loft.playback.domain.model.common.UploadId;
import java.util.List;
import java.util.Optional;

/** {@link PlaybackChannel} storage ({@code playback_channel} + {@code playback_item}). */
public interface PlaybackChannelRepository {

    /**
     * The channel with its items, its row locked for the rest of the transaction ({@code FOR UPDATE}); a channel
     * never stored before is created with the default delay. Serializes every change of one channel in the
     * database, also across instances of the engine.
     *
     * @throws com.jeeklee.loft.shared.exception.AbstractException {@code PLY-010} the channel was deleted
     *     ({@link #delete}) while this lock waited for it; it is not created again.
     */
    PlaybackChannel lock(ChannelId channel);

    /**
     * The channel as stored, without creating or locking anything: a channel never stored is an empty one with the
     * default delay (a read must not write; review P4 M6).
     */
    PlaybackChannel peek(ChannelId channel);

    /** Stores {@code channel} as it is: its delay, its items (added, removed, moved) and nothing else. */
    void save(PlaybackChannel channel);

    /**
     * Forgets the channel and its items (a revoked or returned studio). Locks the channel first, then its items, the
     * order {@link #lock} and {@link #save} take them in (KI-055).
     */
    void delete(ChannelId channel);

    /**
     * Stored studio channels ({@code studio:*}, never the hall) whose id sorts after {@code after}, in id order, at
     * most {@code limit}: one page of TD-024's studio reconcile. Pass {@code ""} for the first page. Raw stored values,
     * not parsed: one malformed row must not fail the whole page (the reconciler skips it and still moves past it).
     */
    List<String> studioChannelsAfter(String after, int limit);

    /** The channels that have an item playing upload {@code uploadId}. */
    List<ChannelId> channelsWithUpload(UploadId uploadId);

    /** Distinct uploads referenced by any persisted channel, including untouched channels after restart. */
    List<UploadId> referencedUploads();

    /** The stored item {@code item} in whichever channel holds it (a plain read, no lock): M5 P5's media lookup. */
    Optional<QueueItem> findItem(ItemId item);
}
