package com.jeeklee.loft.playback.application.service;

import com.jeeklee.loft.playback.application.port.ChannelAudience;
import com.jeeklee.loft.playback.application.port.SoundCloudMetadata;
import com.jeeklee.loft.playback.application.port.StudioDirectoryView;
import com.jeeklee.loft.playback.application.port.StudioDirectoryView.StudioRef;
import com.jeeklee.loft.playback.application.port.UploadLookup;
import com.jeeklee.loft.playback.application.port.UploadLookup.UploadRef;
import com.jeeklee.loft.playback.application.port.YouTubeMetadata;
import com.jeeklee.loft.playback.application.port.YouTubeMetadata.VideoInfo;
import com.jeeklee.loft.playback.application.service.PlaybackEngine.Change;
import com.jeeklee.loft.playback.domain.exception.PlaybackErrorCode;
import com.jeeklee.loft.playback.domain.model.ChannelId;
import com.jeeklee.loft.playback.domain.model.ItemId;
import com.jeeklee.loft.playback.domain.model.ItemSource;
import com.jeeklee.loft.playback.domain.model.ListenerDelay;
import com.jeeklee.loft.playback.domain.model.LyricsKind;
import com.jeeklee.loft.playback.domain.model.PlaybackChannel;
import com.jeeklee.loft.playback.domain.model.QueueItem;
import com.jeeklee.loft.playback.domain.model.SongDuration;
import com.jeeklee.loft.playback.domain.model.SoundCloudUrl;
import com.jeeklee.loft.playback.domain.model.StudioKindView;
import com.jeeklee.loft.playback.domain.model.UploadId;
import com.jeeklee.loft.playback.domain.model.VideoId;
import com.jeeklee.loft.playback.domain.model.YouTubeUrl;
import com.jeeklee.loft.playback.domain.service.PlaybackPermissions;
import com.jeeklee.loft.playback.domain.service.PlaybackPermissions.Action;
import com.jeeklee.loft.shared.exception.ExceptionCreator;
import java.time.Clock;
import java.util.Objects;
import java.util.OptionalInt;
import java.util.OptionalLong;
import org.springframework.stereotype.Service;

/**
 * A studio's queue (channel {@code studio:<id>}): add a YouTube link or an own upload, remove, move, skip, the
 * listener delay; plus the clean-ups other BCs trigger (a studio revoked or returned, an upload deleted). Rules in
 * {@link PlaybackPermissions}, limits in {@link PlaybackChannel}, timing in {@link PlaybackEngine}. The hall has
 * its own service ({@link HallPlaylistService}); a hall channel here is {@code PLY-010}.
 *
 * <p>Checks that need no lock (the studio exists, the link parses, the adder is inside, YouTube's answer) run
 * first, so the network call to YouTube never holds a channel lock. Permission checks on an item run inside the
 * change, against the item as stored at that moment.
 */
@Service
public class QueueService {

    private final PlaybackEngine engine;
    private final StudioDirectoryView studios;
    private final ChannelAudience audience;
    private final UploadLookup uploads;
    private final YouTubeMetadata youtube;
    private final SoundCloudMetadata soundcloud;
    private final ItemIdGenerator ids;
    private final Clock clock;

    public QueueService(
            PlaybackEngine engine,
            StudioDirectoryView studios,
            ChannelAudience audience,
            UploadLookup uploads,
            YouTubeMetadata youtube,
            SoundCloudMetadata soundcloud,
            ItemIdGenerator ids,
            Clock clock) {
        this.engine = engine;
        this.studios = studios;
        this.audience = audience;
        this.uploads = uploads;
        this.youtube = youtube;
        this.soundcloud = soundcloud;
        this.ids = ids;
        this.clock = clock;
    }

    /**
     * The studio's state for someone inside it, an admin for a public studio (ruling R26, like R15) or the owner of
     * an allocated studio from anywhere (ruling R29: the settings page); {@code PLY-005} otherwise.
     */
    public PlaybackStateView state(Actor actor, ChannelId channel) {
        StudioRef studio = studio(channel);
        boolean adminOfPublic = actor.admin() && studio.kind() == StudioKindView.PUBLIC;
        boolean owner = studio.kind() == StudioKindView.ALLOCATED && actor.id().equals(studio.owner());
        if (!adminOfPublic && !owner && !audience.isInside(actor.id(), channel)) {
            throw ExceptionCreator.create(PlaybackErrorCode.NOT_INSIDE);
        }
        return engine.stateOf(channel);
    }

    /**
     * Adds a YouTube video. Its duration comes from the Data API when a key is configured, else from the adder's
     * browser ({@code clientDurationMs}, measured by the IFrame player); 1 s–20 min ({@code PLY-003}).
     */
    public ItemView addYouTube(Actor actor, ChannelId channel, String url, OptionalInt clientDurationMs) {
        studio(channel);
        // Permission before input (ruling R26): someone outside learns nothing about their link.
        PlaybackPermissions.checkAdd(audience.isInside(actor.id(), channel));
        return add(channel, youTubeItem(actor, channel, url, clientDurationMs, youtube, ids, clock));
    }

    public ItemView addSoundCloud(Actor actor, ChannelId channel, String url, OptionalInt durationMs) {
        studio(channel);
        PlaybackPermissions.checkAdd(audience.isInside(actor.id(), channel));
        return add(channel, soundCloudItem(actor, channel, url, durationMs, soundcloud, ids, clock));
    }

    static QueueItem soundCloudItem(
            Actor actor,
            ChannelId channel,
            String url,
            OptionalInt durationMs,
            SoundCloudMetadata soundcloud,
            ItemIdGenerator ids,
            Clock clock) {
        if (durationMs.isEmpty()) throw ExceptionCreator.create(PlaybackErrorCode.DURATION_OUT_OF_RANGE);
        SongDuration duration = SongDuration.ofMillis(durationMs.getAsInt());
        SoundCloudMetadata.TrackInfo info = soundcloud.lookup(SoundCloudUrl.parse(url));
        String title = info.author().isBlank() ? info.title() : info.author().strip() + " - " + info.title();
        return new QueueItem(
                ids.next(),
                channel,
                0,
                ItemSource.SOUNDCLOUD,
                info.id(),
                QueueItem.title(title, info.id()),
                duration,
                info.thumbnailUrl(),
                actor.id(),
                actor.name(),
                false,
                clock.instant(),
                info.permalink());
    }

    /** Shared validation and construction for studio and hall YouTube adds (metadata I/O before the channel lock). */
    static QueueItem youTubeItem(
            Actor actor,
            ChannelId channel,
            String url,
            OptionalInt clientDurationMs,
            YouTubeMetadata youtube,
            ItemIdGenerator ids,
            Clock clock) {
        VideoId video = YouTubeUrl.parse(url);
        VideoInfo info = youtube.lookup(video);
        OptionalLong known = info.durationMs();
        SongDuration duration;
        if (known.isPresent()) {
            duration = SongDuration.ofMillis(known.getAsLong());
        } else if (clientDurationMs.isPresent()) {
            duration = SongDuration.ofMillis(clientDurationMs.getAsInt());
        } else {
            throw ExceptionCreator.create(PlaybackErrorCode.DURATION_OUT_OF_RANGE);
        }
        return new QueueItem(
                ids.next(),
                channel,
                0,
                ItemSource.YOUTUBE,
                video.value(),
                QueueItem.title(info.title(), video.value()),
                duration,
                video.thumbnailUrl(),
                actor.id(),
                actor.name(),
                false,
                clock.instant());
    }

    /**
     * Adds one of the actor's own uploads ({@code PLY-013} for an unknown or someone else's upload). {@code perform}
     * needs LRC lyrics ({@code PLY-008}).
     */
    public ItemView addUpload(Actor actor, ChannelId channel, UploadId uploadId, boolean perform) {
        studio(channel);
        PlaybackPermissions.checkAdd(audience.isInside(actor.id(), channel));
        return engine.uploadLocked(uploadId, () -> {
            QueueItem item = uploadItem(actor, channel, uploadId, perform, ids, clock, uploads);
            return add(channel, item);
        });
    }

    /** Removes an item; removing the playing item moves on (a skip). */
    public void remove(Actor actor, ChannelId channel, ItemId itemId) {
        StudioRef studio = studio(channel);
        boolean inside = audience.isInside(actor.id(), channel);
        engine.change(channel, (stored, timeline, now) -> {
            check(Action.REMOVE, studio, actor, stored.item(itemId), inside);
            PlaybackChannel next = stored.remove(itemId);
            return Change.of(next, timeline.onItemRemoved(itemId, now, next.items(), next.delay()));
        });
    }

    /** Moves a waiting item to {@code newIndex} of the waiting list (clamped); the playing item cannot move. */
    public void move(Actor actor, ChannelId channel, ItemId itemId, int newIndex) {
        StudioRef studio = studio(channel);
        boolean inside = audience.isInside(actor.id(), channel);
        engine.change(channel, (stored, timeline, now) -> {
            check(Action.MOVE, studio, actor, stored.item(itemId), inside);
            return Change.of(stored.move(itemId, newIndex, timeline.playingId()), timeline.unchanged());
        });
    }

    /**
     * Skips the playing item, which must still be {@code currentItemId}: a skip aimed at an item that already
     * ended or was skipped is {@code PLY-007} and moves nothing.
     */
    public void skip(Actor actor, ChannelId channel, ItemId currentItemId) {
        StudioRef studio = studio(channel);
        boolean inside = audience.isInside(actor.id(), channel);
        engine.change(channel, (stored, timeline, now) -> {
            check(Action.SKIP, studio, actor, stored.item(currentItemId), inside);
            return Change.of(stored, timeline.onSkip(currentItemId, now, stored.items(), stored.delay()));
        });
    }

    /**
     * Sets the studio's listener delay; it applies from the next item. The owner (allocated) or an admin (public)
     * may, inside or not (ruling R29).
     */
    public void setDelay(Actor actor, ChannelId channel, int delayMs) {
        StudioRef studio = studio(channel);
        PlaybackPermissions.checkDelay(studio.kind(), actor.id(), studio.owner(), actor.admin());
        ListenerDelay delay = new ListenerDelay(delayMs);
        engine.change(channel, (stored, timeline, now) -> Change.of(stored.withDelay(delay), timeline.unchanged()));
    }

    /** The studio was revoked or returned: its queue and setting are gone and its audience sees it stop. */
    public void clear(ChannelId channel) {
        engine.close(channel);
    }

    /** An upload was deleted: its items leave every channel (the hall too); where it plays, the next item starts. */
    public void removeUpload(UploadId uploadId) {
        engine.removeUpload(uploadId);
    }

    private ItemView add(ChannelId channel, QueueItem item) {
        QueueItem stored = engine.change(channel, (current, timeline, now) -> {
            PlaybackChannel next = current.add(item, timeline.playingId());
            QueueItem added = next.item(item.id());
            return new Change<>(next, timeline.onItemAdded(now, next.items(), next.delay()), added);
        });
        return engine.itemView(Objects.requireNonNull(stored));
    }

    private StudioRef studio(ChannelId channel) {
        return channel.studioId()
                .flatMap(studios::studio)
                .orElseThrow(() -> ExceptionCreator.create(PlaybackErrorCode.CHANNEL_NOT_FOUND));
    }

    private static void check(Action action, StudioRef studio, Actor actor, QueueItem item, boolean inside) {
        PlaybackPermissions.checkModify(action, studio.kind(), actor.id(), item, inside, actor.admin());
    }

    /** A new item for {@code actor}'s own upload (shared with the hall). */
    static QueueItem uploadItem(
            Actor actor,
            ChannelId channel,
            UploadId uploadId,
            boolean perform,
            ItemIdGenerator ids,
            Clock clock,
            UploadLookup uploads) {
        UploadRef upload = uploads.find(uploadId)
                .filter(u -> u.ownerId().equals(actor.id()))
                .orElseThrow(() -> ExceptionCreator.create(PlaybackErrorCode.UPLOAD_NOT_FOUND));
        if (perform && upload.lyricsKind() != LyricsKind.LRC) {
            throw ExceptionCreator.create(PlaybackErrorCode.PERFORM_NEEDS_LRC);
        }
        return new QueueItem(
                ids.next(),
                channel,
                0,
                ItemSource.UPLOAD,
                uploadId.value(),
                QueueItem.title(upload.title(), "mp3"),
                SongDuration.ofMillis(upload.durationMs()),
                null,
                actor.id(),
                actor.name(),
                perform,
                clock.instant());
    }
}
