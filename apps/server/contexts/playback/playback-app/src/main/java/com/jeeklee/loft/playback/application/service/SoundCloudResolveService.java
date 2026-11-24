package com.jeeklee.loft.playback.application.service;

import com.jeeklee.loft.playback.application.dto.Actor;
import com.jeeklee.loft.playback.application.port.SoundCloudMetadata;
import com.jeeklee.loft.playback.domain.model.channel.ChannelId;
import com.jeeklee.loft.playback.domain.model.channel.SoundCloudUrl;
import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Service;

/** Resolves public track previews through exactly the same parser, metadata and authorization as add. */
@Service
public class SoundCloudResolveService {
    private final QueueService queue;
    private final SoundCloudMetadata metadata;

    public SoundCloudResolveService(QueueService queue, SoundCloudMetadata metadata) {
        this.queue = queue;
        this.metadata = metadata;
    }

    public ResolvedTrack resolve(Actor actor, ChannelId channel, String input) {
        if (channel.equals(ChannelId.HALL)) {
            HallPlaylistService.requireAdmin(actor);
        } else {
            queue.checkCanAdd(actor, channel);
        }
        var track = metadata.lookup(SoundCloudUrl.fromShareText(input));
        return new ResolvedTrack(track.permalink(), track.title(), track.thumbnailUrl());
    }

    public record ResolvedTrack(
            String url, String title, @Nullable String artworkUrl) {}
}
