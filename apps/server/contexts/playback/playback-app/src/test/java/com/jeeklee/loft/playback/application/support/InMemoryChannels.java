package com.jeeklee.loft.playback.application.support;

import com.jeeklee.loft.playback.application.repository.PlaybackChannelRepository;
import com.jeeklee.loft.playback.domain.model.channel.ChannelId;
import com.jeeklee.loft.playback.domain.model.channel.ItemId;
import com.jeeklee.loft.playback.domain.model.channel.PlaybackChannel;
import com.jeeklee.loft.playback.domain.model.channel.QueueItem;
import com.jeeklee.loft.playback.domain.model.common.UploadId;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;

/** {@link PlaybackChannelRepository} in a map (no transactions: the engine's lock is the only serialization). */
public final class InMemoryChannels implements PlaybackChannelRepository {

    private final Map<ChannelId, PlaybackChannel> channels = new ConcurrentHashMap<>();
    private final AtomicInteger locks = new AtomicInteger();
    private volatile boolean failing;
    private volatile boolean failingDeletes;

    /** From now on every {@link #delete} throws (a database outage) until set back. */
    public void failDeletes(boolean fail) {
        failingDeletes = fail;
    }

    public Runnable afterUploadQuery = () -> {};

    /** From now on every {@link #lock} throws (a database outage) until set back. */
    public void failLocks(boolean fail) {
        failing = fail;
    }

    /** How many times {@link #lock} was called (failed calls included). */
    public int locks() {
        return locks.get();
    }

    @Override
    public PlaybackChannel lock(ChannelId channel) {
        locks.incrementAndGet();
        if (failing) {
            throw new IllegalStateException("database unavailable");
        }
        return channels.computeIfAbsent(channel, PlaybackChannel::empty);
    }

    @Override
    public PlaybackChannel peek(ChannelId channel) {
        return channels.getOrDefault(channel, PlaybackChannel.empty(channel));
    }

    @Override
    public void save(PlaybackChannel channel) {
        channels.put(channel.id(), channel);
    }

    @Override
    public void delete(ChannelId channel) {
        if (failingDeletes) {
            throw new IllegalStateException("database unavailable");
        }
        channels.remove(channel);
    }

    @Override
    public List<String> studioChannelsAfter(String after, int limit) {
        return java.util.stream.Stream.concat(
                        channels.keySet().stream().filter(c -> !c.isHall()).map(ChannelId::value),
                        malformedStudioRows.stream())
                .filter(c -> c.compareTo(after) > 0)
                .sorted()
                .limit(limit)
                .toList();
    }

    /** Stored {@code studio:*} rows whose value is not a channel id (a manual edit): listed, never parsed. */
    public final java.util.Set<String> malformedStudioRows = ConcurrentHashMap.newKeySet();

    @Override
    public List<ChannelId> channelsWithUpload(UploadId uploadId) {
        List<ChannelId> result = channels.values().stream()
                .filter(c -> !c.itemsOfUpload(uploadId).isEmpty())
                .map(PlaybackChannel::id)
                .sorted(java.util.Comparator.comparing(ChannelId::value))
                .toList();
        afterUploadQuery.run();
        return result;
    }

    @Override
    public List<UploadId> referencedUploads() {
        return channels.values().stream()
                .flatMap(c -> c.items().stream())
                .filter(i -> i.source() == com.jeeklee.loft.playback.domain.model.channel.ItemSource.UPLOAD)
                .map(i -> new UploadId(i.sourceRef()))
                .distinct()
                .toList();
    }

    @Override
    public Optional<QueueItem> findItem(ItemId item) {
        return channels.values().stream()
                .flatMap(c -> c.items().stream())
                .filter(i -> i.id().equals(item))
                .findFirst();
    }

    public PlaybackChannel stored(ChannelId channel) {
        return channels.getOrDefault(channel, PlaybackChannel.empty(channel));
    }

    public boolean has(ChannelId channel) {
        return channels.containsKey(channel);
    }
}
