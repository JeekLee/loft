package com.jeeklee.loft.library.infrastructure.repository.jpa;

import com.jeeklee.loft.library.infrastructure.entity.*;
import org.springframework.data.jpa.repository.JpaRepository;

public interface JpaLibraryMembershipRepository
        extends JpaRepository<LibraryMembershipJpaEntity, LibraryMembershipJpaKey> {}
