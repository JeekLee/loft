package com.jeeklee.loft.library.infrastructure.entity;

import jakarta.persistence.*;
import java.io.Serializable;
import java.util.*;
import org.jspecify.annotations.Nullable;

@Embeddable
public class LibraryMembershipJpaKey implements Serializable {
    @Column(name = "library_track_id", nullable = false)
    private UUID libraryTrackId;

    @Column(name = "folder_id", nullable = false)
    private UUID folderId;

    @SuppressWarnings("NullAway.Init")
    protected LibraryMembershipJpaKey() {}

    public LibraryMembershipJpaKey(UUID libraryTrackId, UUID folderId) {
        this.libraryTrackId = libraryTrackId;
        this.folderId = folderId;
    }

    public UUID libraryTrackId() {
        return libraryTrackId;
    }

    public UUID folderId() {
        return folderId;
    }

    @Override
    public boolean equals(@Nullable Object other) {
        return other instanceof LibraryMembershipJpaKey that
                && libraryTrackId.equals(that.libraryTrackId)
                && folderId.equals(that.folderId);
    }

    @Override
    public int hashCode() {
        return Objects.hash(libraryTrackId, folderId);
    }
}
