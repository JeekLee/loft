package com.jeeklee.loft.library.infrastructure.playback;

import com.jeeklee.loft.library.application.port.LibraryPlayback;
import com.jeeklee.loft.library.domain.model.LibraryItem;
import com.jeeklee.loft.playback.application.port.SoundCloudMetadata;
import com.jeeklee.loft.playback.application.service.*;
import com.jeeklee.loft.playback.domain.model.*;
import java.util.*;
import org.springframework.stereotype.Component;

@Component
class PlaybackLibrary implements LibraryPlayback {
    private final SoundCloudMetadata metadata;
    private final QueueService queue;
    private final PlaybackActors actors;

    PlaybackLibrary(SoundCloudMetadata metadata, QueueService queue, PlaybackActors actors) {
        this.metadata = metadata;
        this.queue = queue;
        this.actors = actors;
    }

    @Override
    public Resolved resolve(String input) {
        var info = metadata.lookup(SoundCloudUrl.fromShareText(input));
        String artist = info.author().strip(), title = info.title().strip();
        String suffix = " by " + artist;
        int start = title.length() - suffix.length();
        if (!artist.isEmpty() && start >= 0 && title.regionMatches(true, start, suffix, 0, suffix.length()))
            title = title.substring(0, start).stripTrailing();
        return new Resolved(
                info.permalink(), info.id(), QueueItem.title(title, info.id()), artist, info.thumbnailUrl());
    }

    @Override
    public Queued enqueue(UUID owner, boolean sessionAdmin, String studio, LibraryItem item, boolean perform) {
        Actor actor = actors.actor(new MemberId(owner.toString()), sessionAdmin);
        ChannelId channel = ChannelId.studio(studio);
        ItemView view = item.source() == LibraryItem.Source.SOUNDCLOUD
                ? queue.addSoundCloud(
                        actor, channel, Objects.requireNonNull(item.url()), OptionalInt.of(item.durationMs()))
                : queue.addUpload(
                        actor,
                        channel,
                        new UploadId(Objects.requireNonNull(item.uploadId()).toString()),
                        perform);
        return new Queued(
                view.id().value(),
                view.source().name(),
                view.sourceRef(),
                view.title(),
                view.durationMs(),
                view.thumbnailUrl(),
                new AddedBy(view.addedBy().value(), view.addedByName()),
                view.perform(),
                view.lyrics().name(),
                view.hasCover(),
                view.sourceUrl());
    }
}
