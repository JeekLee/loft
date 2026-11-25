package com.jeeklee.loft.playback.application.service;

import com.jeeklee.loft.playback.application.dto.Actor;
import com.jeeklee.loft.playback.application.port.SoundCloudMetadata;
import com.jeeklee.loft.playback.domain.model.channel.ChannelId;
import com.jeeklee.loft.playback.domain.model.channel.SoundCloudUrl;
import lombok.RequiredArgsConstructor;
import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Service;

/** Resolves public track previews through exactly the same parser, metadata and authorization as add. */
@Service
@RequiredArgsConstructor
public class SoundCloudResolveService {
    private final QueueService queueService;
    private final SoundCloudMetadata soundCloudMetadata;

    public ResolvedTrack resolve(Actor actor, ChannelId channel, String input) {
        if (channel.equals(ChannelId.HALL)) {
            HallPlaylistService.requireAdmin(actor);
        } else {
            queueService.checkCanAdd(actor, channel);
        }
        var track = soundCloudMetadata.lookup(SoundCloudUrl.fromShareText(input));
        return new ResolvedTrack(track.permalink(), track.title(), track.thumbnailUrl());
    }

    public record ResolvedTrack(
            String url, String title, @Nullable String artworkUrl) {}
}
