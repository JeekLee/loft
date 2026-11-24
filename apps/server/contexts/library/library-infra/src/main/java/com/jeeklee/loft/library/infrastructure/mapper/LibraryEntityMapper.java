package com.jeeklee.loft.library.infrastructure.mapper;

import com.jeeklee.loft.library.domain.model.common.MemberId;
import com.jeeklee.loft.library.domain.model.library.*;
import com.jeeklee.loft.library.domain.model.track.*;
import com.jeeklee.loft.library.infrastructure.entity.*;
import java.time.Instant;
import java.util.*;

public final class LibraryEntityMapper {
    private LibraryEntityMapper() {}

    public static LibraryFolder toDomain(LibraryFolderJpaEntity row) {
        return new LibraryFolder(row.id(), row.parentId(), row.name(), row.createdAt());
    }

    public static LibraryEntry toDomain(LibraryTrackJpaEntity row, Track track, Map<UUID, Instant> memberships) {
        return new LibraryEntry(
                new LibraryTrack(
                        LibraryTrackId.of(row.id()),
                        MemberId.of(UUID.fromString(row.ownerId())),
                        TrackId.of(row.trackId()),
                        row.createdAt(),
                        memberships),
                track);
    }

    public static LibraryFolderJpaEntity toEntity(UUID owner, LibraryFolder folder, int depth) {
        return new LibraryFolderJpaEntity(
                folder.id(), owner.toString(), folder.parentId(), folder.name(), depth, folder.createdAt());
    }

    public static LibraryTrackJpaEntity toEntity(UUID owner, LibraryEntry item) {
        return new LibraryTrackJpaEntity(
                item.id(), owner.toString(), item.saved().track().uuid(), item.addedAt());
    }
}
