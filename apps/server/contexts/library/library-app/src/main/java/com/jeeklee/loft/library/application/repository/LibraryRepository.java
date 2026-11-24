package com.jeeklee.loft.library.application.repository;

import com.jeeklee.loft.library.domain.model.library.Library;
import java.util.UUID;

/** Caller holds a transaction; owner lock precedes every read/write of a collection. */
public interface LibraryRepository {
    void lock(UUID owner);

    /** Removes collection data and SoundCloud tracks under the owner lock; uploads must be removed first. */
    void deleteAccount(UUID owner);

    Library load(UUID owner);

    /** Persists only differences from the snapshot loaded under the same owner lock. */
    void save(UUID owner, Library before, Library after);
}
