package com.jeeklee.loft.track.api.request;

import com.jeeklee.loft.track.application.port.TrackPlayback.Target;
import jakarta.validation.constraints.*;
import java.util.*;
import org.jspecify.annotations.Nullable;

public final class LibraryRequests {
    private LibraryRequests() {}

    public record FolderCreate(
            @NotNull String name, @Nullable UUID parentId) {}

    public record FolderRename(@NotNull String name) {}

    public record FolderMove(@Nullable UUID parentId) {}

    public record Resolve(@NotNull String input) {}

    public record SoundCloudSave(
            @NotNull String url,
            @NotNull Integer durationMs,
            @NotNull @Size(max = 200) List<@NotNull UUID> folderIds) {}

    public record UploadSave(
            @NotNull UUID uploadId,
            @NotNull @Size(max = 200) List<@NotNull UUID> folderIds) {}

    public record Folders(@NotNull @Size(max = 200) List<@NotNull UUID> folderIds) {}

    public record EnqueueBatch(
            @NotBlank @Size(max = 36) String studioId,
            @NotNull Target target,
            @NotNull List<@NotNull UUID> itemIds) {}

    public record Enqueue(
            @NotBlank @Size(max = 36) String studioId,
            @Nullable Boolean perform) {}
}
