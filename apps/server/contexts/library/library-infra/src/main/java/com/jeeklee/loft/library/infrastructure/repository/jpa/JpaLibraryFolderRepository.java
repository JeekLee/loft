package com.jeeklee.loft.library.infrastructure.repository.jpa;

import com.jeeklee.loft.library.infrastructure.entity.*;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface JpaLibraryFolderRepository extends JpaRepository<LibraryFolderJpaEntity, UUID> {}
