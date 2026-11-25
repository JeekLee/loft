package com.jeeklee.loft.playback.application.service;

import com.jeeklee.loft.playback.application.dto.*;
import com.jeeklee.loft.playback.application.dto.Actor;
import com.jeeklee.loft.playback.application.dto.ItemView;
import com.jeeklee.loft.playback.application.port.SoundCloudMetadata;
import com.jeeklee.loft.playback.domain.model.channel.ChannelId;
import com.jeeklee.loft.playback.domain.model.channel.ItemSource;
import com.jeeklee.loft.playback.domain.model.channel.QueueItem;
import com.jeeklee.loft.playback.domain.model.channel.SoundCloudUrl;
import com.jeeklee.loft.playback.domain.model.common.MemberId;
import com.jeeklee.loft.playback.domain.model.common.UploadId;
import java.util.*;
import lombok.RequiredArgsConstructor;
import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Service;

@Service
@RequiredArgsConstructor
public class LibraryPlaybackRequests {
    private final SoundCloudMetadata soundCloudMetadata;
    private final QueueService queueService;
    private final PlaybackActors playbackActors;
    private final StudioPlaylistService studioPlaylistService;

    public LibraryResolvedDto resolve(String input) {
        var info = soundCloudMetadata.lookup(SoundCloudUrl.fromShareText(input));
        String artist = info.author().strip(), title = info.title().strip();
        String suffix = " by " + artist;
        int start = title.length() - suffix.length();
        if (!artist.isEmpty() && start >= 0 && title.regionMatches(true, start, suffix, 0, suffix.length()))
            title = title.substring(0, start).stripTrailing();
        return new LibraryResolvedDto(
                info.permalink(), info.id(), QueueItem.title(title, info.id()), artist, info.thumbnailUrl());
    }

    public void checkBatch(String owner, boolean admin, String studio, boolean playlist) {
        Actor actor = playbackActors.actor(new MemberId(owner), admin);
        ChannelId channel = ChannelId.studio(studio);
        if (!playlist) queueService.checkCanAdd(actor, channel);
        else studioPlaylistService.checkCanWrite(actor, channel);
    }

    public @Nullable PlaybackItemDto enqueueUnlessPresent(
            String owner, boolean admin, String studio, LibraryPlaybackInput item, boolean playlist) {
        Actor actor = playbackActors.actor(new MemberId(owner), admin);
        ChannelId channel = ChannelId.studio(studio);
        var outcome = !playlist
                ? (ItemSource.of(item.source()) == ItemSource.SOUNDCLOUD
                        ? queueService.addSoundCloudUnlessPresent(
                                actor, channel, Objects.requireNonNull(item.url()), item.durationMs())
                        : queueService.addUploadUnlessPresent(
                                actor, channel, new UploadId(Objects.requireNonNull(item.uploadId()))))
                : (ItemSource.of(item.source()) == ItemSource.SOUNDCLOUD
                        ? studioPlaylistService.addSoundCloud(
                                actor, channel, Objects.requireNonNull(item.url()), item.durationMs(), false, true)
                        : studioPlaylistService.addUpload(
                                actor, channel, new UploadId(Objects.requireNonNull(item.uploadId())), false, true));
        return outcome.status() == StudioPlaylistService.AddStatus.DUPLICATE
                ? null
                : PlaybackItemDto.of(Objects.requireNonNull(outcome.item()));
    }

    public PlaybackItemDto enqueue(
            String owner, boolean sessionAdmin, String studio, LibraryPlaybackInput item, boolean perform) {
        Actor actor = playbackActors.actor(new MemberId(owner), sessionAdmin);
        ChannelId channel = ChannelId.studio(studio);
        ItemView view = ItemSource.of(item.source()) == ItemSource.SOUNDCLOUD
                ? queueService.addSoundCloud(actor, channel, Objects.requireNonNull(item.url()), item.durationMs())
                : queueService.addUpload(
                        actor, channel, new UploadId(Objects.requireNonNull(item.uploadId())), perform);
        return PlaybackItemDto.of(view);
    }
}
