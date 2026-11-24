package com.jeeklee.loft.track.infrastructure.repository.jpa;

import com.jeeklee.loft.track.infrastructure.entity.*;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface JpaLibraryFolderRepository extends JpaRepository<LibraryFolderJpaEntity, UUID> {}
