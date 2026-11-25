package com.jeeklee.loft.track.infrastructure.external.playback;

import com.jeeklee.loft.playback.application.dto.Actor;
import com.jeeklee.loft.playback.application.dto.ItemView;
import com.jeeklee.loft.playback.application.port.SoundCloudMetadata;
import com.jeeklee.loft.playback.application.service.*;
import com.jeeklee.loft.playback.domain.model.channel.ChannelId;
import com.jeeklee.loft.playback.domain.model.channel.QueueItem;
import com.jeeklee.loft.playback.domain.model.channel.SoundCloudUrl;
import com.jeeklee.loft.playback.domain.model.common.MemberId;
import com.jeeklee.loft.playback.domain.model.common.UploadId;
import com.jeeklee.loft.track.application.port.TrackPlayback;
import com.jeeklee.loft.track.domain.model.library.LibraryEntry;
import java.util.*;
import lombok.RequiredArgsConstructor;
import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
class PlaybackTrack implements TrackPlayback {
    private final SoundCloudMetadata soundCloudMetadata;
    private final QueueService queueService;
    private final PlaybackActors playbackActors;
    private final StudioPlaylistService studioPlaylistService;

    @Override
    public Resolved resolve(String input) {
        var info = soundCloudMetadata.lookup(SoundCloudUrl.fromShareText(input));
        String artist = info.author().strip(), title = info.title().strip();
        String suffix = " by " + artist;
        int start = title.length() - suffix.length();
        if (!artist.isEmpty() && start >= 0 && title.regionMatches(true, start, suffix, 0, suffix.length()))
            title = title.substring(0, start).stripTrailing();
        return new Resolved(
                info.permalink(), info.id(), QueueItem.title(title, info.id()), artist, info.thumbnailUrl());
    }

    @Override
    public void checkBatch(UUID owner, boolean admin, String studio, Target target) {
        Actor actor = playbackActors.actor(new MemberId(owner.toString()), admin);
        ChannelId channel = ChannelId.studio(studio);
        if (target == Target.QUEUE) queueService.checkCanAdd(actor, channel);
        else studioPlaylistService.checkCanWrite(actor, channel);
    }

    @Override
    public @Nullable Queued enqueueUnlessPresent(
            UUID owner, boolean admin, String studio, LibraryEntry item, Target target) {
        Actor actor = playbackActors.actor(new MemberId(owner.toString()), admin);
        ChannelId channel = ChannelId.studio(studio);
        var outcome = target == Target.QUEUE
                ? (item.source() == LibraryEntry.Source.SOUNDCLOUD
                        ? queueService.addSoundCloudUnlessPresent(
                                actor, channel, Objects.requireNonNull(item.url()), item.durationMs())
                        : queueService.addUploadUnlessPresent(
                                actor,
                                channel,
                                new UploadId(
                                        Objects.requireNonNull(item.uploadId()).toString())))
                : (item.source() == LibraryEntry.Source.SOUNDCLOUD
                        ? studioPlaylistService.addSoundCloud(
                                actor, channel, Objects.requireNonNull(item.url()), item.durationMs(), false, true)
                        : studioPlaylistService.addUpload(
                                actor,
                                channel,
                                new UploadId(
                                        Objects.requireNonNull(item.uploadId()).toString()),
                                false,
                                true));
        return outcome.status() == StudioPlaylistService.AddStatus.DUPLICATE
                ? null
                : queued(Objects.requireNonNull(outcome.item()));
    }

    @Override
    public Queued enqueue(UUID owner, boolean sessionAdmin, String studio, LibraryEntry item, boolean perform) {
        Actor actor = playbackActors.actor(new MemberId(owner.toString()), sessionAdmin);
        ChannelId channel = ChannelId.studio(studio);
        ItemView view = item.source() == LibraryEntry.Source.SOUNDCLOUD
                ? queueService.addSoundCloud(actor, channel, Objects.requireNonNull(item.url()), item.durationMs())
                : queueService.addUpload(
                        actor,
                        channel,
                        new UploadId(Objects.requireNonNull(item.uploadId()).toString()),
                        perform);
        return queued(view);
    }

    private static Queued queued(ItemView view) {
        return new Queued(
                view.id().value(),
                view.source().name(),
                view.sourceRef(),
                view.title(),
                view.durationMs(),
                view.thumbnailUrl(),
                new AddedBy(view.addedBy().value(), view.addedByName()),
                view.perform(),
                view.hasCover(),
                view.sourceUrl());
    }
}
