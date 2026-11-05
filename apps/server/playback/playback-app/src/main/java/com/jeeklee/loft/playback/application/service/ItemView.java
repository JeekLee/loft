package com.jeeklee.loft.playback.application.service;

import com.jeeklee.loft.playback.application.port.UploadLookup.UploadRef;
import com.jeeklee.loft.playback.domain.model.ItemId;
import com.jeeklee.loft.playback.domain.model.ItemSource;
import com.jeeklee.loft.playback.domain.model.LyricsKind;
import com.jeeklee.loft.playback.domain.model.MemberId;
import com.jeeklee.loft.playback.domain.model.QueueItem;
import org.jspecify.annotations.Nullable;

/**
 * An item as clients see it (proto {@code PlaybackItem}, HTTP {@code ItemDto}). Never carries a media URL (ruling
 * R9): uploads are fetched through the audience-checked media endpoint.
 *
 * @param lyrics and {@code hasCover}: an upload's current values (NONE/false for SoundCloud or a vanished upload)
 */
public record ItemView(
        ItemId id,
        ItemSource source,
        String sourceRef,
        String title,
        int durationMs,
        @Nullable String thumbnailUrl,
        MemberId addedBy,
        String addedByName,
        boolean perform,
        LyricsKind lyrics,
        boolean hasCover,
        @Nullable String sourceUrl) {

    public ItemView(
            ItemId id,
            ItemSource source,
            String sourceRef,
            String title,
            int durationMs,
            @Nullable String thumbnailUrl,
            MemberId addedBy,
            String addedByName,
            boolean perform,
            LyricsKind lyrics,
            boolean hasCover) {
        this(
                id,
                source,
                sourceRef,
                title,
                durationMs,
                thumbnailUrl,
                addedBy,
                addedByName,
                perform,
                lyrics,
                hasCover,
                null);
    }

    public static ItemView of(QueueItem item, @Nullable UploadRef upload) {
        return new ItemView(
                item.id(),
                item.source(),
                item.sourceRef(),
                item.title(),
                item.duration().ms(),
                item.thumbnailUrl(),
                item.addedBy(),
                item.addedByName(),
                item.perform(),
                upload == null ? LyricsKind.NONE : upload.lyricsKind(),
                upload != null && upload.hasCover(),
                item.sourceUrl());
    }
}
