package com.jeeklee.loft.studio.infrastructure.persistence;

import com.jeeklee.loft.studio.domain.model.StudioStatus;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

interface JpaStudioRepository extends JpaRepository<StudioJpaEntity, String> {

    Optional<StudioJpaEntity> findByOwnerIdAndStatus(String ownerId, StudioStatus status);

    List<StudioJpaEntity> findByStatusOrderByFloorAscSlotAsc(StudioStatus status);
}
