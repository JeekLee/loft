package com.jeeklee.loft.library.application.repository;

import com.jeeklee.loft.library.domain.model.Library;
import java.util.UUID;

/** Caller holds a transaction; owner lock precedes every read/write of a collection. */
public interface LibraryRepository {
    void lock(UUID owner);

    Library load(UUID owner);

    void save(UUID owner, Library library);
}
