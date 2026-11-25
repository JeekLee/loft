package com.jeeklee.loft.studio.infrastructure.repository;

import com.jeeklee.loft.studio.application.repository.StudioBanRepository;
import com.jeeklee.loft.studio.domain.model.common.MemberId;
import com.jeeklee.loft.studio.domain.model.studio.StudioId;
import jakarta.persistence.EntityManager;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Repository;

@Repository
@RequiredArgsConstructor
class StudioBanRepositoryImpl implements StudioBanRepository {
    private final EntityManager entityManager;

    public Optional<Instant> until(StudioId studio, MemberId member) {
        var rows = entityManager
                .createNativeQuery(
                        "select until from loft.studio_ban where studio_id = :id and member_id = :member",
                        Instant.class)
                .setParameter("id", studio.value())
                .setParameter("member", UUID.fromString(member.value()))
                .getResultList();
        return rows.isEmpty() ? Optional.empty() : Optional.of((Instant) rows.getFirst());
    }

    public void upsert(StudioId studio, MemberId member, Instant until) {
        // Share the end/regular-write lock: a dispatched kick may arrive after return/revoke committed.
        var active = entityManager
                .createNativeQuery("select id from loft.studio where id = :id and status = 'ALLOCATED' for update")
                .setParameter("id", studio.value())
                .getResultList();
        if (active.isEmpty()) return;
        entityManager
                .createNativeQuery(
                        "insert into loft.studio_ban(studio_id,member_id,until) values (:id,:member,:until) on conflict(studio_id,member_id) do update set until=excluded.until")
                .setParameter("id", studio.value())
                .setParameter("member", UUID.fromString(member.value()))
                .setParameter("until", until)
                .executeUpdate();
    }

    @Override
    public void deleteStudio(StudioId studio) {
        entityManager
                .createNativeQuery("delete from loft.studio_ban where studio_id = :id")
                .setParameter("id", studio.value())
                .executeUpdate();
    }

    public void deleteMember(MemberId member) {
        entityManager
                .createNativeQuery("delete from loft.studio_ban where member_id = :member")
                .setParameter("member", UUID.fromString(member.value()))
                .executeUpdate();
    }
}
