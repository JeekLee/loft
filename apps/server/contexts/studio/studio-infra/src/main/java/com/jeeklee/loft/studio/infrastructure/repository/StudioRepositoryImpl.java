package com.jeeklee.loft.studio.infrastructure.repository;

import com.jeeklee.loft.shared.exception.CommonErrorCode;
import com.jeeklee.loft.shared.exception.ExceptionCreator;
import com.jeeklee.loft.studio.application.repository.StudioRepository;
import com.jeeklee.loft.studio.domain.exception.StudioErrorCode;
import com.jeeklee.loft.studio.domain.model.common.MemberId;
import com.jeeklee.loft.studio.domain.model.studio.Studio;
import com.jeeklee.loft.studio.domain.model.studio.StudioId;
import com.jeeklee.loft.studio.domain.model.studio.StudioStatus;
import com.jeeklee.loft.studio.infrastructure.entity.StudioJpaEntity;
import com.jeeklee.loft.studio.infrastructure.mapper.StudioEntityMapper;
import com.jeeklee.loft.studio.infrastructure.repository.jpa.JpaStudioRepository;
import java.util.List;
import java.util.Optional;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.stereotype.Repository;

/** JPA adapter for {@link StudioRepository} over {@code loft.studio}. */
@Repository
@RequiredArgsConstructor
class StudioRepositoryImpl implements StudioRepository {

    /** Partial unique index: one active studio per owner ("1인 1작업실"). */
    static final String OWNER_ACTIVE_UNIQUE = "studio_owner_active_uk";

    /** Partial unique index: one active studio per slot. */
    static final String LOCATION_ACTIVE_UNIQUE = "studio_location_active_uk";

    private final JpaStudioRepository jpaStudioRepository;
    private final jakarta.persistence.EntityManager entityManager;

    @Override
    public long announcementsRevision(StudioId id) {
        return jpaStudioRepository.announcementsRevision(id.value());
    }

    @Override
    public void bumpAnnouncementsRevision(StudioId id) {
        jpaStudioRepository.bumpAnnouncementsRevision(id.value());
    }

    @Override
    public long nextDoorPhotoVersion(long previous) {
        return Math.max(Math.incrementExact(previous), jpaStudioRepository.nextDoorPhotoVersion());
    }

    @Override
    public Optional<Studio> lockById(StudioId id) {
        return jpaStudioRepository.lockId(id.value()).map(lockedId -> {
            // The SQL row lock is already held; refresh must precede any managed-entity version comparison.
            StudioJpaEntity entity =
                    java.util.Objects.requireNonNull(entityManager.find(StudioJpaEntity.class, lockedId));
            entityManager.refresh(entity);
            return StudioEntityMapper.toDomain(entity);
        });
    }

    @Override
    public Optional<Studio> findById(StudioId id) {
        return jpaStudioRepository.findById(id.value()).map(StudioEntityMapper::toDomain);
    }

    @Override
    public Optional<Studio> findActiveByOwner(MemberId owner) {
        return jpaStudioRepository
                .findByOwnerIdAndStatus(owner.value(), StudioStatus.ALLOCATED)
                .map(StudioEntityMapper::toDomain);
    }

    @Override
    public List<Studio> findActive() {
        return jpaStudioRepository.findByStatusOrderByFloorAscSlotAsc(StudioStatus.ALLOCATED).stream()
                .map(StudioEntityMapper::toDomain)
                .toList();
    }

    @Override
    public Studio save(Studio studio) {
        try {
            return StudioEntityMapper.toDomain(jpaStudioRepository.saveAndFlush(StudioEntityMapper.toEntity(studio)));
        } catch (DataIntegrityViolationException e) {
            if (Constraints.violates(e, OWNER_ACTIVE_UNIQUE)) {
                throw ExceptionCreator.create(StudioErrorCode.ALREADY_HAS_STUDIO_OR_APPLICATION, e);
            }
            if (Constraints.violates(e, LOCATION_ACTIVE_UNIQUE)) {
                // Approvals are serialized by the allocation lock, so this is a race with a manual write.
                throw ExceptionCreator.create(CommonErrorCode.CONFLICT, e);
            }
            // Any other constraint (checks, not null, lengths) means the code drifted from the schema: a bug, 500.
            throw e;
        } catch (OptimisticLockingFailureException e) {
            throw ExceptionCreator.create(CommonErrorCode.CONFLICT, e);
        }
    }
}
