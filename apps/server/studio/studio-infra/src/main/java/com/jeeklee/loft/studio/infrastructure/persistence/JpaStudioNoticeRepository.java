package com.jeeklee.loft.studio.infrastructure.persistence;

import jakarta.persistence.LockModeType;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;

interface JpaStudioNoticeRepository extends JpaRepository<StudioNoticeJpaEntity, String> {

    @Override
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    Optional<StudioNoticeJpaEntity> findById(String id);

    List<StudioNoticeJpaEntity> findByRecipientIdAndAckedAtIsNullOrderByCreatedAtAscIdAsc(String recipientId);
}
