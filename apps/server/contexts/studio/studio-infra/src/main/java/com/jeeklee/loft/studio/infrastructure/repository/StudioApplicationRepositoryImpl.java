package com.jeeklee.loft.studio.infrastructure.repository;

import com.jeeklee.loft.shared.exception.CommonErrorCode;
import com.jeeklee.loft.shared.exception.ExceptionCreator;
import com.jeeklee.loft.studio.application.repository.StudioApplicationRepository;
import com.jeeklee.loft.studio.domain.exception.StudioErrorCode;
import com.jeeklee.loft.studio.domain.model.application.ApplicationId;
import com.jeeklee.loft.studio.domain.model.application.ApplicationStatus;
import com.jeeklee.loft.studio.domain.model.application.StudioApplication;
import com.jeeklee.loft.studio.domain.model.common.MemberId;
import com.jeeklee.loft.studio.infrastructure.mapper.StudioApplicationEntityMapper;
import com.jeeklee.loft.studio.infrastructure.repository.jpa.JpaStudioApplicationRepository;
import java.util.List;
import java.util.Optional;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.stereotype.Repository;

/** JPA adapter for {@link StudioApplicationRepository} over {@code loft.studio_application}. */
@Repository
@RequiredArgsConstructor
class StudioApplicationRepositoryImpl implements StudioApplicationRepository {

    /** Partial unique index: one pending application per user. */
    static final String PENDING_UNIQUE = "studio_application_pending_uk";

    private final JpaStudioApplicationRepository jpaStudioApplicationRepository;

    @Override
    public Optional<StudioApplication> findById(ApplicationId id) {
        return jpaStudioApplicationRepository.findById(id.value()).map(StudioApplicationEntityMapper::toDomain);
    }

    @Override
    public Optional<StudioApplication> findPendingByApplicant(MemberId applicant) {
        return jpaStudioApplicationRepository
                .findByApplicantIdAndStatus(applicant.value(), ApplicationStatus.PENDING)
                .map(StudioApplicationEntityMapper::toDomain);
    }

    @Override
    public List<StudioApplication> findPending() {
        return jpaStudioApplicationRepository.findByStatusOrderBySubmittedAtAscIdAsc(ApplicationStatus.PENDING).stream()
                .map(StudioApplicationEntityMapper::toDomain)
                .toList();
    }

    @Override
    public int deletePendingByApplicant(MemberId applicant) {
        return jpaStudioApplicationRepository.deleteByApplicantIdAndStatus(
                applicant.value(), ApplicationStatus.PENDING);
    }

    @Override
    public StudioApplication save(StudioApplication application) {
        try {
            return StudioApplicationEntityMapper.toDomain(
                    jpaStudioApplicationRepository.saveAndFlush(StudioApplicationEntityMapper.toEntity(application)));
        } catch (DataIntegrityViolationException e) {
            if (Constraints.violates(e, PENDING_UNIQUE)) {
                throw ExceptionCreator.create(StudioErrorCode.ALREADY_HAS_STUDIO_OR_APPLICATION, e);
            }
            throw e;
        } catch (OptimisticLockingFailureException e) {
            throw ExceptionCreator.create(CommonErrorCode.CONFLICT, e);
        }
    }
}
