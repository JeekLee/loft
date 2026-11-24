package com.jeeklee.loft.playback.application.service;

import com.jeeklee.loft.playback.application.dto.Actor;
import com.jeeklee.loft.playback.application.dto.ItemView;
import com.jeeklee.loft.playback.application.dto.PlaybackStateView;
import com.jeeklee.loft.playback.application.port.SoundCloudMetadata;
import com.jeeklee.loft.playback.application.port.UploadLookup;
import com.jeeklee.loft.playback.application.service.PlaybackEngine.Change;
import com.jeeklee.loft.playback.domain.exception.PlaybackErrorCode;
import com.jeeklee.loft.playback.domain.model.channel.ChannelId;
import com.jeeklee.loft.playback.domain.model.channel.ItemId;
import com.jeeklee.loft.playback.domain.model.channel.ListenerDelay;
import com.jeeklee.loft.playback.domain.model.channel.PlaybackChannel;
import com.jeeklee.loft.playback.domain.model.channel.QueueItem;
import com.jeeklee.loft.playback.domain.model.common.UploadId;
import com.jeeklee.loft.shared.exception.ExceptionCreator;
import java.time.Clock;
import java.util.Objects;
import java.util.OptionalInt;
import org.springframework.stereotype.Service;

/**
 * The ground-floor hall's playlist (channel {@code hall}, ruling R11): admins only ({@code PLY-006}; the HTTP layer
 * already guards {@code /api/admin/**}), SoundCloud links and uploaded mp3s and only the admin's own uploads
 * ({@code PLY-013} otherwise, like a studio queue). It loops; nothing is deleted when played.
 */
@Service
public class HallPlaylistService {

    private final PlaybackEngine engine;
    private final UploadLookup uploads;
    private final SoundCloudMetadata soundcloud;
    private final ItemIdGenerator ids;
    private final Clock clock;

    public HallPlaylistService(
            PlaybackEngine engine,
            UploadLookup uploads,
            SoundCloudMetadata soundcloud,
            ItemIdGenerator ids,
            Clock clock) {
        this.engine = engine;
        this.uploads = uploads;
        this.soundcloud = soundcloud;
        this.ids = ids;
        this.clock = clock;
    }

    public PlaybackStateView state(Actor admin) {
        requireAdmin(admin);
        return engine.stateOf(ChannelId.HALL);
    }

    public ItemView addSoundCloud(Actor admin, String url, OptionalInt durationMs) {
        requireAdmin(admin);
        QueueItem item = QueueService.soundCloudItem(admin, ChannelId.HALL, url, durationMs, soundcloud, ids, clock);
        QueueItem stored = engine.change(ChannelId.HALL, (current, timeline, now) -> {
            PlaybackChannel next = current.add(item, timeline.playingId());
            return new Change<>(next, timeline.onItemAdded(now, next.items(), next.delay()), next.item(item.id()));
        });
        return engine.itemView(Objects.requireNonNull(stored));
    }

    public ItemView add(Actor admin, UploadId uploadId) {
        requireAdmin(admin);
        return engine.uploadLocked(uploadId, () -> {
            QueueItem item = QueueService.uploadItem(admin, ChannelId.HALL, uploadId, false, ids, clock, uploads);
            QueueItem stored = engine.change(ChannelId.HALL, (current, timeline, now) -> {
                PlaybackChannel next = current.add(item, timeline.playingId());
                return new Change<>(next, timeline.onItemAdded(now, next.items(), next.delay()), next.item(item.id()));
            });
            return engine.itemView(Objects.requireNonNull(stored));
        });
    }

    /** Removes an item; removing the playing one plays the item after it. */
    public void remove(Actor admin, ItemId itemId) {
        requireAdmin(admin);
        engine.change(ChannelId.HALL, (stored, timeline, now) -> {
            PlaybackChannel next = stored.remove(itemId);
            return Change.of(next, timeline.onItemRemoved(itemId, now, next.items(), next.delay()));
        });
    }

    /** Moves an item to {@code newIndex} of the whole playlist (clamped). */
    public void move(Actor admin, ItemId itemId, int newIndex) {
        requireAdmin(admin);
        engine.change(
                ChannelId.HALL,
                (stored, timeline, now) ->
                        Change.of(stored.move(itemId, newIndex, timeline.playingId()), timeline.unchanged()));
    }

    public void setDelay(Actor admin, int delayMs) {
        requireAdmin(admin);
        ListenerDelay delay = new ListenerDelay(delayMs);
        engine.change(
                ChannelId.HALL, (stored, timeline, now) -> Change.of(stored.withDelay(delay), timeline.unchanged()));
    }

    static void requireAdmin(Actor actor) {
        if (!actor.admin()) {
            throw ExceptionCreator.create(PlaybackErrorCode.NOT_ALLOWED);
        }
    }
}
