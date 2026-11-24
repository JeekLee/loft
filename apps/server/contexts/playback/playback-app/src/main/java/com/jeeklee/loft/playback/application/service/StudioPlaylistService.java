package com.jeeklee.loft.playback.application.service;

import com.jeeklee.loft.playback.application.dto.Actor;
import com.jeeklee.loft.playback.application.dto.ItemView;
import com.jeeklee.loft.playback.application.port.ChannelAudience;
import com.jeeklee.loft.playback.application.port.SoundCloudMetadata;
import com.jeeklee.loft.playback.application.port.StudioDirectoryView;
import com.jeeklee.loft.playback.application.port.StudioDirectoryView.StudioRef;
import com.jeeklee.loft.playback.application.port.UploadLookup;
import com.jeeklee.loft.playback.application.service.PlaybackEngine.Change;
import com.jeeklee.loft.playback.domain.exception.PlaybackErrorCode;
import com.jeeklee.loft.playback.domain.model.channel.ChannelId;
import com.jeeklee.loft.playback.domain.model.channel.ItemId;
import com.jeeklee.loft.playback.domain.model.channel.Lane;
import com.jeeklee.loft.playback.domain.model.channel.PlaybackChannel;
import com.jeeklee.loft.playback.domain.model.channel.QueueItem;
import com.jeeklee.loft.playback.domain.model.channel.SoundCloudUrl;
import com.jeeklee.loft.playback.domain.model.common.StudioKindView;
import com.jeeklee.loft.playback.domain.model.common.UploadId;
import com.jeeklee.loft.playback.domain.service.PlaybackPermissions;
import com.jeeklee.loft.shared.exception.ExceptionCreator;
import java.time.Clock;
import java.util.List;
import java.util.Objects;
import java.util.OptionalInt;
import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Service;

/** A studio's persistent default lane; external metadata is resolved before acquiring the channel lock. */
@Service
public class StudioPlaylistService {
    private final PlaybackEngine engine;
    private final StudioDirectoryView studios;
    private final ChannelAudience audience;
    private final UploadLookup uploads;
    private final SoundCloudMetadata soundcloud;
    private final ItemIdGenerator ids;
    private final Clock clock;

    public StudioPlaylistService(
            PlaybackEngine engine,
            StudioDirectoryView studios,
            ChannelAudience audience,
            UploadLookup uploads,
            SoundCloudMetadata soundcloud,
            ItemIdGenerator ids,
            Clock clock) {
        this.engine = engine;
        this.studios = studios;
        this.audience = audience;
        this.uploads = uploads;
        this.soundcloud = soundcloud;
        this.ids = ids;
        this.clock = clock;
    }

    public record Playlist(
            String studioId,
            List<ItemView> items,
            int max,
            @Nullable ItemId nowPlayingItemId) {}

    public record Summary(String studioId, String name, int count) {}

    public enum AddStatus {
        ADDED,
        DUPLICATE
    }

    public record AddOutcome(AddStatus status, @Nullable ItemView item) {}

    public Playlist get(Actor actor, ChannelId channel) {
        StudioRef studio = studio(channel);
        boolean manager = studio.kind() == StudioKindView.ALLOCATED ? actor.id().equals(studio.owner()) : actor.admin();
        if (!manager && !audience.isInside(actor.id(), channel)) {
            throw ExceptionCreator.create(PlaybackErrorCode.NOT_INSIDE);
        }
        return Objects.requireNonNull(engine.change(channel, (stored, timeline, now) -> {
            ItemId current =
                    timeline.nowPlaying() != null && timeline.nowPlaying().fromPlaylist() ? timeline.playingId() : null;
            return new Change<>(
                    stored,
                    timeline.unchanged(),
                    new Playlist(
                            channel.studioId().orElseThrow(),
                            stored.playlistItems().stream()
                                    .map(engine::itemView)
                                    .toList(),
                            PlaybackChannel.MAX_WAITING,
                            current));
        }));
    }

    public List<Summary> summaries(Actor actor) {
        HallPlaylistService.requireAdmin(actor);
        return studios.publicStudios().stream()
                .map(studio -> {
                    Playlist playlist = get(actor, ChannelId.studio(studio.studioId()));
                    return new Summary(
                            studio.studioId(), studio.name(), playlist.items().size());
                })
                .toList();
    }

    public void checkCanWrite(Actor actor, ChannelId channel) {
        StudioRef studio = studio(channel);
        PlaybackPermissions.checkPlaylist(studio.kind(), actor.id(), studio.owner(), actor.admin());
    }

    public SoundCloudResolveService.ResolvedTrack resolve(Actor actor, ChannelId channel, String input) {
        checkCanWrite(actor, channel);
        var track = soundcloud.lookup(SoundCloudUrl.fromShareText(input));
        return new SoundCloudResolveService.ResolvedTrack(track.permalink(), track.title(), track.thumbnailUrl());
    }

    public ItemView addSoundCloud(Actor actor, ChannelId channel, String url, OptionalInt duration, boolean perform) {
        return Objects.requireNonNull(
                addSoundCloud(actor, channel, url, duration, perform, false).item());
    }

    /** Source-id duplicate handling for a future batch caller; metadata lookup remains outside the channel lock. */
    public AddOutcome addSoundCloud(
            Actor actor, ChannelId channel, String url, OptionalInt duration, boolean perform, boolean skipDuplicate) {
        checkCanWrite(actor, channel);
        refusePerform(perform);
        return addPrepared(
                actor,
                channel,
                QueueService.soundCloudItem(actor, channel, url, duration, soundcloud, ids, clock),
                skipDuplicate);
    }

    public ItemView addUpload(Actor actor, ChannelId channel, UploadId uploadId, boolean perform) {
        return Objects.requireNonNull(
                addUpload(actor, channel, uploadId, perform, false).item());
    }

    /** Batch callers can opt into a typed duplicate outcome, under the same upload/channel locks as single add. */
    public AddOutcome addUpload(
            Actor actor, ChannelId channel, UploadId uploadId, boolean perform, boolean skipDuplicate) {
        checkCanWrite(actor, channel);
        refusePerform(perform);
        return engine.uploadLocked(
                uploadId,
                () -> addPrepared(
                        actor,
                        channel,
                        QueueService.uploadItem(actor, channel, uploadId, false, ids, clock, uploads),
                        skipDuplicate));
    }

    private AddOutcome addPrepared(Actor actor, ChannelId channel, QueueItem item, boolean skipDuplicate) {
        checkCanWrite(actor, channel);
        refusePerform(item.perform());
        if (!item.channelId().equals(channel) || !item.addedBy(actor.id())) {
            throw new IllegalArgumentException("prepared item must belong to the actor and channel");
        }
        return Objects.requireNonNull(engine.change(channel, (stored, timeline, now) -> {
            boolean duplicate = stored.playlistItems().stream()
                    .anyMatch(i -> i.source() == item.source() && i.sourceRef().equals(item.sourceRef()));
            if (duplicate && skipDuplicate) {
                return new Change<>(stored, timeline.unchanged(), new AddOutcome(AddStatus.DUPLICATE, null));
            }
            PlaybackChannel next = stored.add(item.withLane(Lane.PLAYLIST), timeline.playingId());
            return new Change<>(
                    next,
                    timeline.onItemAdded(now, next.items(), next.delay()),
                    new AddOutcome(AddStatus.ADDED, engine.itemView(next.item(item.id()))));
        }));
    }

    public void remove(Actor actor, ChannelId channel, ItemId itemId) {
        checkCanWrite(actor, channel);
        engine.change(channel, (stored, timeline, now) -> {
            requirePlaylist(stored.item(itemId));
            PlaybackChannel next = stored.remove(itemId);
            return Change.of(next, timeline.onItemRemoved(itemId, now, next.items(), next.delay()));
        });
    }

    public void move(Actor actor, ChannelId channel, ItemId itemId, int index) {
        checkCanWrite(actor, channel);
        engine.change(channel, (stored, timeline, now) -> {
            requirePlaylist(stored.item(itemId));
            return Change.of(stored.move(itemId, index, timeline.playingId()), timeline.unchanged());
        });
    }

    private static void requirePlaylist(QueueItem item) {
        if (item.lane() != Lane.PLAYLIST) throw ExceptionCreator.create(PlaybackErrorCode.ITEM_NOT_FOUND);
    }

    private static void refusePerform(boolean perform) {
        if (perform) throw ExceptionCreator.create(PlaybackErrorCode.PLAYLIST_PERFORM);
    }

    private StudioRef studio(ChannelId channel) {
        return channel.studioId()
                .flatMap(studios::studio)
                .orElseThrow(() -> ExceptionCreator.create(PlaybackErrorCode.CHANNEL_NOT_FOUND));
    }
}
