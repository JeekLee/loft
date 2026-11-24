package com.jeeklee.loft.track.infrastructure.repository.jpa;

import com.jeeklee.loft.track.infrastructure.entity.*;
import com.jeeklee.loft.track.infrastructure.repository.jpa.custom.JpaLibraryOwnerRepositoryCustom;
import org.springframework.data.jpa.repository.JpaRepository;

public interface JpaLibraryOwnerRepository
        extends JpaRepository<LibraryOwnerJpaEntity, String>, JpaLibraryOwnerRepositoryCustom {}
