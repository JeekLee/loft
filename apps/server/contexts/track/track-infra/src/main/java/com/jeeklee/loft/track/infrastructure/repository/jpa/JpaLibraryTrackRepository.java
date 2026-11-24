package com.jeeklee.loft.track.infrastructure.repository.jpa;

import com.jeeklee.loft.track.infrastructure.entity.*;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface JpaLibraryTrackRepository extends JpaRepository<LibraryTrackJpaEntity, UUID> {}
