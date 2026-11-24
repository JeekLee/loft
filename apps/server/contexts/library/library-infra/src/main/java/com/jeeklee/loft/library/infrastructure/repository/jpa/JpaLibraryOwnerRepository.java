package com.jeeklee.loft.library.infrastructure.repository.jpa;

import com.jeeklee.loft.library.infrastructure.entity.*;
import com.jeeklee.loft.library.infrastructure.repository.jpa.custom.JpaLibraryOwnerRepositoryCustom;
import org.springframework.data.jpa.repository.JpaRepository;

public interface JpaLibraryOwnerRepository
        extends JpaRepository<LibraryOwnerJpaEntity, String>, JpaLibraryOwnerRepositoryCustom {}
