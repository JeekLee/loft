package com.jeeklee.loft.library.infrastructure.repository.jpa.custom;

import java.util.UUID;

public interface JpaLibraryOwnerRepositoryCustom {
    void lockOwner(UUID owner);
}
