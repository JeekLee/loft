package com.jeeklee.loft.playback.application.service;

import com.jeeklee.loft.playback.application.dto.Actor;
import com.jeeklee.loft.playback.application.dto.ItemView;
import com.jeeklee.loft.playback.application.dto.PlaybackStateView;
import com.jeeklee.loft.playback.application.port.ChannelAudience;
import com.jeeklee.loft.playback.application.port.SoundCloudMetadata;
import com.jeeklee.loft.playback.application.port.StudioDirectoryView;
import com.jeeklee.loft.playback.application.port.StudioDirectoryView.StudioRef;
import com.jeeklee.loft.playback.application.port.UploadLookup;
import com.jeeklee.loft.playback.application.port.UploadLookup.UploadRef;
import com.jeeklee.loft.playback.application.service.PlaybackEngine.Change;
import com.jeeklee.loft.playback.domain.exception.PlaybackErrorCode;
import com.jeeklee.loft.playback.domain.model.channel.ChannelId;
import com.jeeklee.loft.playback.domain.model.channel.ItemId;
import com.jeeklee.loft.playback.domain.model.channel.ItemSource;
import com.jeeklee.loft.playback.domain.model.channel.Lane;
import com.jeeklee.loft.playback.domain.model.channel.ListenerDelay;
import com.jeeklee.loft.playback.domain.model.channel.PlaybackChannel;
import com.jeeklee.loft.playback.domain.model.channel.QueueItem;
import com.jeeklee.loft.playback.domain.model.channel.QueuePolicy;
import com.jeeklee.loft.playback.domain.model.channel.SongDuration;
import com.jeeklee.loft.playback.domain.model.channel.SoundCloudUrl;
import com.jeeklee.loft.playback.domain.model.common.StudioKindView;
import com.jeeklee.loft.playback.domain.model.common.UploadId;
import com.jeeklee.loft.playback.domain.service.PlaybackPermissions;
import com.jeeklee.loft.playback.domain.service.PlaybackPermissions.Action;
import com.jeeklee.loft.shared.exception.ExceptionCreator;
import java.time.Clock;
import java.util.Objects;
import java.util.OptionalInt;
import org.springframework.stereotype.Service;

/**
 * A studio's queue (channel {@code studio:<id>}): add a SoundCloud link or an own upload, remove, move, skip, the
 * listener delay; plus the clean-ups other BCs trigger (a studio revoked or returned, an upload deleted). Rules in
 * {@link PlaybackPermissions}, limits in {@link PlaybackChannel}, timing in {@link PlaybackEngine}. The hall has
 * its own service ({@link HallPlaylistService}); a hall channel here is {@code PLY-010}.
 *
 * <p>Checks that need no lock (the studio exists, the link parses, the adder is inside, SoundCloud's answer) run
 * first, so the network call to SoundCloud never holds a channel lock. Permission checks on an item run inside the
 * change, against the item as stored at that moment.
 */
@Service
public class QueueService {

    private final PlaybackEngine engine;
    private final StudioDirectoryView studios;
    private final ChannelAudience audience;
    private final UploadLookup uploads;
    private final SoundCloudMetadata soundcloud;
    private final ItemIdGenerator ids;
    private final Clock clock;

    public QueueService(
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

    public ItemView addSoundCloud(Actor actor, ChannelId channel, String url, OptionalInt durationMs) {
        checkCanAdd(actor, channel);
        return add(channel, soundCloudItem(actor, channel, url, durationMs, soundcloud, ids, clock));
    }

    /** Batch variant; duplicate detection and the add share one channel change. */
    public StudioPlaylistService.AddOutcome addSoundCloudUnlessPresent(
            Actor actor, ChannelId channel, String url, OptionalInt durationMs) {
        checkCanAdd(actor, channel);
        return addUnlessPresent(channel, soundCloudItem(actor, channel, url, durationMs, soundcloud, ids, clock));
    }

    public StudioPlaylistService.AddOutcome addUploadUnlessPresent(Actor actor, ChannelId channel, UploadId uploadId) {
        checkCanAdd(actor, channel);
        return engine.uploadLocked(
                uploadId,
                () -> addUnlessPresent(channel, uploadItem(actor, channel, uploadId, false, ids, clock, uploads)));
    }

    private StudioPlaylistService.AddOutcome addUnlessPresent(ChannelId channel, QueueItem item) {
        return Objects.requireNonNull(engine.change(channel, (stored, timeline, now) -> {
            boolean duplicate = stored.items().stream()
                    .anyMatch(i -> i.lane() == Lane.QUEUE
                            && i.source() == item.source()
                            && i.sourceRef().equals(item.sourceRef()));
            if (duplicate)
                return new Change<>(
                        stored,
                        timeline.unchanged(),
                        new StudioPlaylistService.AddOutcome(StudioPlaylistService.AddStatus.DUPLICATE, null));
            PlaybackChannel next = stored.add(item, timeline.playingId());
            return new Change<>(
                    next,
                    timeline.onItemAdded(now, next.items(), next.delay()),
                    new StudioPlaylistService.AddOutcome(
                            StudioPlaylistService.AddStatus.ADDED, engine.itemView(next.item(item.id()))));
        }));
    }

    /** Shared authorization for adding and resolving a preview, before external I/O. */
    public void checkCanAdd(Actor actor, ChannelId channel) {
        studio(channel);
        PlaybackPermissions.checkAdd(audience.isInside(actor.id(), channel));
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
        SoundCloudMetadata.TrackInfo info = soundcloud.lookup(SoundCloudUrl.fromShareText(url));
        String author = info.author().strip();
        String title = info.title().strip();
        if (!author.isEmpty()) {
            String suffix = " by " + author;
            int suffixStart = title.length() - suffix.length();
            if (suffixStart >= 0 && title.regionMatches(true, suffixStart, suffix, 0, suffix.length())) {
                title = title.substring(0, suffixStart).stripTrailing();
            }
            title = author + " - " + title;
        }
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

    /**
     * Adds one of the actor's own uploads ({@code PLY-013} for an unknown or someone else's upload).
     * Any uploaded mp3 may be performed.
     */
    public ItemView addUpload(Actor actor, ChannelId channel, UploadId uploadId, boolean perform) {
        checkCanAdd(actor, channel);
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
            check(Action.REMOVE, studio, actor, stored, stored.item(itemId), inside);
            PlaybackChannel next = stored.remove(itemId);
            return Change.of(next, timeline.onItemRemoved(itemId, now, next.items(), next.delay()));
        });
    }

    /** Moves a waiting item to {@code newIndex} of the waiting list (clamped); the playing item cannot move. */
    public void move(Actor actor, ChannelId channel, ItemId itemId, int newIndex) {
        StudioRef studio = studio(channel);
        boolean inside = audience.isInside(actor.id(), channel);
        engine.change(channel, (stored, timeline, now) -> {
            check(Action.MOVE, studio, actor, stored, stored.item(itemId), inside);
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
            check(Action.SKIP, studio, actor, stored, stored.item(currentItemId), inside);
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

    /** Changes only the allocated studio policy, committing and broadcasting through the channel engine. */
    public void setQueuePolicy(Actor actor, ChannelId channel, QueuePolicy policy) {
        StudioRef studio = studio(channel);
        PlaybackPermissions.checkQueuePolicy(studio.kind(), actor.id(), studio.owner());
        engine.change(
                channel, (stored, timeline, now) -> Change.of(stored.withQueuePolicy(policy), timeline.unchanged()));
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

    private void check(
            Action action, StudioRef studio, Actor actor, PlaybackChannel stored, QueueItem item, boolean inside) {
        if (item.lane() == Lane.PLAYLIST) {
            if (action != Action.SKIP) throw ExceptionCreator.create(PlaybackErrorCode.ITEM_NOT_FOUND);
            PlaybackPermissions.checkPlaylist(studio.kind(), actor.id(), studio.owner(), actor.admin());
            return;
        }
        // Only restricted, inside checks that do not qualify for the own-item exception need studio I/O.
        // Owner short-circuits it; otherwise perform exactly one regular lookup against the locked policy/item.
        boolean needsPrivilege = inside
                && studio.kind() == StudioKindView.ALLOCATED
                && stored.queuePolicy() == QueuePolicy.OWNER_AND_REGULARS
                && (action == Action.MOVE || !item.addedBy(actor.id()));
        boolean privileged = needsPrivilege
                && (actor.id().equals(studio.owner())
                        || studios.isRegular(stored.id().studioId().orElseThrow(), actor.id()));
        PlaybackPermissions.checkModify(
                action, studio.kind(), actor.id(), item, inside, actor.admin(), stored.queuePolicy(), privileged);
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
