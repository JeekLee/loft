package com.jeeklee.loft.library.domain.model.library;

import com.jeeklee.loft.shared.id.Uuids;
import java.util.UUID;

public record LibraryTrackId(String value) {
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
