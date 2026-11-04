package com.jeeklee.loft.studio.infrastructure.persistence;

import com.jeeklee.loft.shared.exception.CommonErrorCode;
import com.jeeklee.loft.shared.exception.ExceptionCreator;
import com.jeeklee.loft.studio.application.repository.StudioRepository;
import com.jeeklee.loft.studio.domain.exception.StudioErrorCode;
import com.jeeklee.loft.studio.domain.model.MemberId;
import com.jeeklee.loft.studio.domain.model.Studio;
import com.jeeklee.loft.studio.domain.model.StudioId;
import com.jeeklee.loft.studio.domain.model.StudioStatus;
import java.util.List;
import java.util.Optional;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.stereotype.Repository;

/** JPA adapter for {@link StudioRepository} over {@code loft.studio}. */
@Repository
class StudioRepositoryImpl implements StudioRepository {

    /** Partial unique index: one active studio per owner ("1인 1작업실"). */
    static final String OWNER_ACTIVE_UNIQUE = "studio_owner_active_uk";

    private final JpaStudioRepository jpa;

    StudioRepositoryImpl(JpaStudioRepository jpa) {
        this.jpa = jpa;
    }

    @Override
    public Optional<Studio> findById(StudioId id) {
        return jpa.findById(id.value()).map(StudioEntityMapper::toDomain);
    }

    @Override
    public Optional<Studio> findActiveByOwner(MemberId owner) {
        return jpa.findByOwnerIdAndStatus(owner.value(), StudioStatus.ALLOCATED).map(StudioEntityMapper::toDomain);
    }

    @Override
    public List<Studio> findActive() {
        return jpa.findByStatusOrderByFloorAscSlotAsc(StudioStatus.ALLOCATED).stream()
                .map(StudioEntityMapper::toDomain)
                .toList();
    }

    @Override
    public Studio save(Studio studio) {
        try {
            return StudioEntityMapper.toDomain(jpa.saveAndFlush(StudioEntityMapper.toEntity(studio)));
        } catch (DataIntegrityViolationException e) {
            if (Constraints.violates(e, OWNER_ACTIVE_UNIQUE)) {
                throw ExceptionCreator.create(StudioErrorCode.ALREADY_HAS_STUDIO_OR_APPLICATION, e);
            }
            // studio_location_active_uk: approvals are serialized, so only a bug or a manual write gets here.
            throw ExceptionCreator.create(CommonErrorCode.CONFLICT, e);
        } catch (OptimisticLockingFailureException e) {
            throw ExceptionCreator.create(CommonErrorCode.CONFLICT, e);
        }
    }
}
