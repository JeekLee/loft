package com.jeeklee.loft.bulletin.infrastructure.persistence;

import java.time.Instant;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

interface JpaNoticeRepository extends JpaRepository<NoticeJpaEntity, String> {
    boolean existsByCreatedAtAfter(Instant seen);

    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("update NoticeJpaEntity n set n.authorId = null, n.version = n.version + 1 where n.authorId = :author")
    int anonymize(@Param("author") String author);
}
