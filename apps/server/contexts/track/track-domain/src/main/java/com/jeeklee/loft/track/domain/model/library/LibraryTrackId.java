package com.jeeklee.loft.track.domain.model.library;

import com.jeeklee.loft.shared.id.Uuids;
import java.util.UUID;
import lombok.NonNull;

public record LibraryTrackId(@NonNull String value) {
    public LibraryTrackId {
        value = Uuids.canonical(value, "LibraryTrackId");
    }

    public static LibraryTrackId of(UUID id) {
        return new LibraryTrackId(id.toString());
    }

    public UUID uuid() {
        return UUID.fromString(value);
    }
}
