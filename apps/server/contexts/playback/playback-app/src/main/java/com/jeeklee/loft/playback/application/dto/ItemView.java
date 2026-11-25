package com.jeeklee.loft.playback.application.dto;

import com.jeeklee.loft.playback.application.port.UploadLookup.UploadRef;
import com.jeeklee.loft.playback.domain.model.channel.ItemId;
import com.jeeklee.loft.playback.domain.model.channel.ItemSource;
import com.jeeklee.loft.playback.domain.model.channel.QueueItem;
import com.jeeklee.loft.playback.domain.model.common.MemberId;
import lombok.NonNull;
import org.jspecify.annotations.Nullable;

/**
 * An item as clients see it (proto {@code PlaybackItem}, HTTP {@code ItemDto}). Never carries a media URL (ruling
 * R9): uploads are fetched through the audience-checked media endpoint.
 *
 */
public record ItemView(
        @NonNull ItemId id,
        @NonNull ItemSource source,
        @NonNull String sourceRef,
        @NonNull String title,
        int durationMs,
        @Nullable String thumbnailUrl,
        @NonNull MemberId addedBy,
        @NonNull String addedByName,
        boolean perform,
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
            boolean hasCover) {
        this(id, source, sourceRef, title, durationMs, thumbnailUrl, addedBy, addedByName, perform, hasCover, null);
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
                upload != null && upload.hasCover(),
                item.sourceUrl());
    }
}
