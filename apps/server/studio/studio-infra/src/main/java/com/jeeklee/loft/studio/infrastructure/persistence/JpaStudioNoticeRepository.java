package com.jeeklee.loft.studio.infrastructure.persistence;

import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

interface JpaStudioNoticeRepository extends JpaRepository<StudioNoticeJpaEntity, String> {

    List<StudioNoticeJpaEntity> findByRecipientIdAndAckedAtIsNullOrderByCreatedAtAscIdAsc(String recipientId);
}
