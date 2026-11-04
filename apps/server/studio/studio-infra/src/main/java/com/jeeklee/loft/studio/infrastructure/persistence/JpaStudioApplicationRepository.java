package com.jeeklee.loft.studio.infrastructure.persistence;

import com.jeeklee.loft.studio.domain.model.ApplicationStatus;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

interface JpaStudioApplicationRepository extends JpaRepository<StudioApplicationJpaEntity, String> {

    Optional<StudioApplicationJpaEntity> findByApplicantIdAndStatus(String applicantId, ApplicationStatus status);

    List<StudioApplicationJpaEntity> findByStatusOrderBySubmittedAtAscIdAsc(ApplicationStatus status);
}
