package com.jeeklee.loft.studio.infrastructure.repository.jpa;

import com.jeeklee.loft.studio.domain.model.application.ApplicationStatus;
import com.jeeklee.loft.studio.infrastructure.entity.StudioApplicationJpaEntity;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface JpaStudioApplicationRepository extends JpaRepository<StudioApplicationJpaEntity, String> {

    Optional<StudioApplicationJpaEntity> findByApplicantIdAndStatus(String applicantId, ApplicationStatus status);

    @Modifying
    @Query("delete from StudioApplicationJpaEntity a where a.applicantId = :applicantId and a.status = :status")
    int deleteByApplicantIdAndStatus(
            @Param("applicantId") String applicantId, @Param("status") ApplicationStatus status);

    List<StudioApplicationJpaEntity> findByStatusOrderBySubmittedAtAscIdAsc(ApplicationStatus status);
}
