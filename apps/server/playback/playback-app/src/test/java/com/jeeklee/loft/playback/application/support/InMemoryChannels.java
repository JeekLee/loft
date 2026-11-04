package com.jeeklee.loft.playback.application.support;

import com.jeeklee.loft.playback.application.repository.PlaybackChannelRepository;
import com.jeeklee.loft.playback.domain.model.ChannelId;
import com.jeeklee.loft.playback.domain.model.PlaybackChannel;
import com.jeeklee.loft.playback.domain.model.UploadId;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/** {@link PlaybackChannelRepository} in a map (no transactions: the engine's lock is the only serialization). */
public final class InMemoryChannels implements PlaybackChannelRepository {

    private final Map<ChannelId, PlaybackChannel> channels = new ConcurrentHashMap<>();

    @Override
    public PlaybackChannel lock(ChannelId channel) {
        return channels.computeIfAbsent(channel, PlaybackChannel::empty);
    }

    @Override
    public void save(PlaybackChannel channel) {
        channels.put(channel.id(), channel);
    }

    @Override
    public void delete(ChannelId channel) {
        channels.remove(channel);
    }

    @Override
    public List<ChannelId> channelsWithUpload(UploadId uploadId) {
        return channels.values().stream()
                .filter(c -> !c.itemsOfUpload(uploadId).isEmpty())
                .map(PlaybackChannel::id)
                .sorted(java.util.Comparator.comparing(ChannelId::value))
                .toList();
    }

    public PlaybackChannel stored(ChannelId channel) {
        return channels.getOrDefault(channel, PlaybackChannel.empty(channel));
    }

    public boolean has(ChannelId channel) {
        return channels.containsKey(channel);
    }
}
