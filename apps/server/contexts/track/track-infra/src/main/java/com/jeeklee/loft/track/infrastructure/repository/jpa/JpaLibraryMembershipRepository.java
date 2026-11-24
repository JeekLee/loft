package com.jeeklee.loft.track.infrastructure.repository.jpa;

import com.jeeklee.loft.track.infrastructure.entity.*;
import org.springframework.data.jpa.repository.JpaRepository;

public interface JpaLibraryMembershipRepository
        extends JpaRepository<LibraryMembershipJpaEntity, LibraryMembershipJpaKey> {}
