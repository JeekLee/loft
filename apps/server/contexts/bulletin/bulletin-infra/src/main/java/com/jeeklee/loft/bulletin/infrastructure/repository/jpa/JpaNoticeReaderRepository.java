package com.jeeklee.loft.bulletin.infrastructure.repository.jpa;

import com.jeeklee.loft.bulletin.infrastructure.entity.NoticeReaderJpaEntity;
import java.time.Instant;
import org.jspecify.annotations.Nullable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface JpaNoticeReaderRepository extends JpaRepository<NoticeReaderJpaEntity, String> {
    @Modifying
    @Query(
            value =
                    "insert into loft.bulletin_reader(user_id,last_seen_at) values (:user,:seen) on conflict(user_id) do update set last_seen_at = greatest(bulletin_reader.last_seen_at, excluded.last_seen_at)",
            nativeQuery = true)
    int upsert(@Param("user") String user, @Param("seen") @Nullable Instant seen);
}
