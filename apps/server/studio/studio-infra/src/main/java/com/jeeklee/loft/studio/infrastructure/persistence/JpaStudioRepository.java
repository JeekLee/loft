package com.jeeklee.loft.studio.infrastructure.persistence;

import com.jeeklee.loft.studio.domain.model.StudioStatus;
import jakarta.persistence.LockModeType;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;

interface JpaStudioRepository extends JpaRepository<StudioJpaEntity, String> {

    @Query(value = "select nextval('loft.studio_door_photo_versions')", nativeQuery = true)
    long nextDoorPhotoVersion();

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select s from StudioJpaEntity s where s.id = :id")
    Optional<StudioJpaEntity> lockById(String id);

    Optional<StudioJpaEntity> findByOwnerIdAndStatus(String ownerId, StudioStatus status);

    List<StudioJpaEntity> findByStatusOrderByFloorAscSlotAsc(StudioStatus status);
}
