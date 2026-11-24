package com.jeeklee.loft.track.infrastructure.repository.jpa.custom;

import java.util.UUID;

public interface JpaLibraryOwnerRepositoryCustom {
    void lockOwner(UUID owner);
}
