package com.jeeklee.loft.track.api.response;

import com.jeeklee.loft.track.application.dto.LibraryView;
import com.jeeklee.loft.track.application.port.TrackPlayback;
import com.jeeklee.loft.track.application.service.LibraryBatchEnqueue;
import io.swagger.v3.oas.annotations.media.Schema;
import java.time.Instant;
import java.util.*;
import org.jspecify.annotations.Nullable;

public final class LibraryResponses {
    private LibraryResponses() {}

    @Schema(name = "LibraryBatchAdded")
    public record BatchAdded(
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED)
            UUID itemId,

            @Schema(requiredMode = Schema.RequiredMode.REQUIRED)
            Queued queued) {}

    @Schema(name = "LibraryBatchSkipped")
    public record BatchSkipped(
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED)
            UUID itemId,

            @Schema(requiredMode = Schema.RequiredMode.REQUIRED)
            LibraryBatchEnqueue.Reason reason,

            @Schema(requiredMode = Schema.RequiredMode.REQUIRED)
            String code) {}

    @Schema(name = "LibraryBatchResult")
    public record BatchResult(
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED)
            List<BatchAdded> added,

            @Schema(requiredMode = Schema.RequiredMode.REQUIRED)
            List<BatchSkipped> skipped) {
        public static BatchResult of(LibraryBatchEnqueue.Result result) {
            return new BatchResult(
                    result.added().stream()
                            .map(a -> new BatchAdded(a.itemId(), Queued.of(a.queued())))
                            .toList(),
                    result.skipped().stream()
                            .map(s -> new BatchSkipped(s.itemId(), s.reason(), s.code()))
                            .toList());
        }
    }

    @Schema(name = "LibraryFolder")
    public record Folder(
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED)
            UUID id,

            @Schema(requiredMode = Schema.RequiredMode.REQUIRED, nullable = true) @Nullable
            UUID parentId,

            @Schema(requiredMode = Schema.RequiredMode.REQUIRED)
            String name,

            @Schema(requiredMode = Schema.RequiredMode.REQUIRED)
            Instant createdAt) {
        public static Folder of(LibraryView.Folder f) {
            return new Folder(f.id(), f.parentId(), f.name(), f.createdAt());
        }
    }

    @Schema(name = "LibraryLimits")
    public record Limits(
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED)
            int maxItems,

            @Schema(requiredMode = Schema.RequiredMode.REQUIRED)
            int maxFolders,

            @Schema(requiredMode = Schema.RequiredMode.REQUIRED)
            int maxDepth,

            @Schema(requiredMode = Schema.RequiredMode.REQUIRED)
            int folderNameMax) {}

    @Schema(name = "LibraryItem")
    public record Item(
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED)
            UUID id,

            @Schema(
                    requiredMode = Schema.RequiredMode.REQUIRED,
                    allowableValues = {"UPLOAD", "SOUNDCLOUD"})
            String source,

            @Schema(requiredMode = Schema.RequiredMode.REQUIRED, nullable = true) @Nullable
            UUID uploadId,

            @Schema(requiredMode = Schema.RequiredMode.REQUIRED, nullable = true) @Nullable
            String trackId,

            @Schema(requiredMode = Schema.RequiredMode.REQUIRED, nullable = true) @Nullable
            String url,

            @Schema(requiredMode = Schema.RequiredMode.REQUIRED)
            String title,

            @Schema(requiredMode = Schema.RequiredMode.REQUIRED, nullable = true) @Nullable
            String artist,

            @Schema(requiredMode = Schema.RequiredMode.REQUIRED)
            int durationMs,

            @Schema(requiredMode = Schema.RequiredMode.REQUIRED, nullable = true) @Nullable
            String artworkUrl,

            @Schema(requiredMode = Schema.RequiredMode.REQUIRED)
            boolean hasCover,

            @Schema(requiredMode = Schema.RequiredMode.REQUIRED)
            boolean playable,

            @Schema(requiredMode = Schema.RequiredMode.REQUIRED)
            List<UUID> folderIds,

            @Schema(requiredMode = Schema.RequiredMode.REQUIRED)
            Map<UUID, Instant> folderAddedAt,

            @Schema(requiredMode = Schema.RequiredMode.REQUIRED)
            Instant addedAt) {
        public static Item of(LibraryView.Item i) {
            return new Item(
                    i.id(),
                    i.source(),
                    i.uploadId(),
                    i.trackId(),
                    i.url(),
                    i.title(),
                    i.artist(),
                    i.durationMs(),
                    i.artworkUrl(),
                    i.hasCover(),
                    i.playable(),
                    i.folderIds(),
                    i.folderAddedAt(),
                    i.addedAt());
        }
    }

    @Schema(name = "Library")
    public record Bag(
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED)
            List<Folder> folders,

            @Schema(requiredMode = Schema.RequiredMode.REQUIRED)
            List<Item> items,

            @Schema(requiredMode = Schema.RequiredMode.REQUIRED)
            Limits limits) {
        public static Bag of(LibraryView v) {
            return new Bag(
                    v.folders().stream().map(Folder::of).toList(),
                    v.items().stream().map(Item::of).toList(),
                    new Limits(
                            v.limits().maxItems(),
                            v.limits().maxFolders(),
                            v.limits().maxDepth(),
                            v.limits().folderNameMax()));
        }
    }

    @Schema(name = "LibrarySoundCloudResolved")
    public record Resolved(
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED)
            String url,

            @Schema(requiredMode = Schema.RequiredMode.REQUIRED)
            String trackId,

            @Schema(requiredMode = Schema.RequiredMode.REQUIRED)
            String title,

            @Schema(requiredMode = Schema.RequiredMode.REQUIRED)
            String artist,

            @Schema(requiredMode = Schema.RequiredMode.REQUIRED, nullable = true) @Nullable
            String artworkUrl) {
        public static Resolved of(TrackPlayback.Resolved r) {
            return new Resolved(r.url(), r.trackId(), r.title(), r.artist(), r.artworkUrl());
        }
    }

    @Schema(name = "LibraryPlaybackAddedBy")
    public record AddedBy(
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED)
            String id,

            @Schema(requiredMode = Schema.RequiredMode.REQUIRED)
            String name) {}

    @Schema(name = "LibraryPlaybackItem")
    public record Queued(
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED)
            String id,

            @Schema(
                    requiredMode = Schema.RequiredMode.REQUIRED,
                    allowableValues = {"UPLOAD", "SOUNDCLOUD"})
            String source,

            @Schema(requiredMode = Schema.RequiredMode.REQUIRED)
            String sourceRef,

            @Schema(requiredMode = Schema.RequiredMode.REQUIRED)
            String title,

            @Schema(requiredMode = Schema.RequiredMode.REQUIRED)
            int durationMs,

            @Schema(requiredMode = Schema.RequiredMode.REQUIRED, nullable = true) @Nullable
            String thumbnailUrl,

            @Schema(requiredMode = Schema.RequiredMode.REQUIRED)
            AddedBy addedBy,

            @Schema(requiredMode = Schema.RequiredMode.REQUIRED)
            boolean perform,

            @Schema(requiredMode = Schema.RequiredMode.REQUIRED)
            boolean hasCover,

            @Schema(requiredMode = Schema.RequiredMode.REQUIRED, nullable = true) @Nullable
            String sourceUrl) {
        public static Queued of(TrackPlayback.Queued q) {
            return new Queued(
                    q.id(),
                    q.source(),
                    q.sourceRef(),
                    q.title(),
                    q.durationMs(),
                    q.thumbnailUrl(),
                    new AddedBy(q.addedBy().id(), q.addedBy().name()),
                    q.perform(),
                    q.hasCover(),
                    q.sourceUrl());
        }
    }
}
