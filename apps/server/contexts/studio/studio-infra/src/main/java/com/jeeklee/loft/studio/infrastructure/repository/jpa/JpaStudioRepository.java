package com.jeeklee.loft.studio.infrastructure.repository.jpa;

import com.jeeklee.loft.studio.domain.model.studio.StudioStatus;
import com.jeeklee.loft.studio.infrastructure.entity.StudioJpaEntity;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

public interface JpaStudioRepository extends JpaRepository<StudioJpaEntity, String> {

    @Query(value = "select announcements_revision from loft.studio where id=:id", nativeQuery = true)
    long announcementsRevision(String id);

    @org.springframework.data.jpa.repository.Modifying
    @Query(
            value = "update loft.studio set announcements_revision=announcements_revision+1 where id=:id",
            nativeQuery = true)
    void bumpAnnouncementsRevision(String id);

    @Query(value = "select nextval('loft.studio_door_photo_versions')", nativeQuery = true)
    long nextDoorPhotoVersion();

    // Lock the scalar id first: upgrading a previously managed, stale @Version entity would fail before refresh.
    @Query(value = "select id from loft.studio where id=:id for update", nativeQuery = true)
    Optional<String> lockId(String id);

    Optional<StudioJpaEntity> findByOwnerIdAndStatus(String ownerId, StudioStatus status);

    List<StudioJpaEntity> findByStatusOrderByFloorAscSlotAsc(StudioStatus status);
}
