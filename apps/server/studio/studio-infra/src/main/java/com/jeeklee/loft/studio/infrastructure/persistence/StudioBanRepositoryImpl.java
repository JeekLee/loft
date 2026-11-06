package com.jeeklee.loft.studio.infrastructure.persistence;

import com.jeeklee.loft.studio.application.repository.StudioBanRepository;
import com.jeeklee.loft.studio.domain.model.*;
import jakarta.persistence.EntityManager;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import org.springframework.stereotype.Repository;

@Repository
class StudioBanRepositoryImpl implements StudioBanRepository {
    private final EntityManager em;

    StudioBanRepositoryImpl(EntityManager em) {
        this.em = em;
    }

    public Optional<Instant> until(StudioId studio, MemberId member) {
        var rows = em.createNativeQuery(
                        "select until from loft.studio_ban where studio_id = :id and member_id = :member",
                        Instant.class)
                .setParameter("id", studio.value())
                .setParameter("member", UUID.fromString(member.value()))
                .getResultList();
        return rows.isEmpty() ? Optional.empty() : Optional.of((Instant) rows.getFirst());
    }

    public void upsert(StudioId studio, MemberId member, Instant until) {
        em.createNativeQuery(
                        "insert into loft.studio_ban(studio_id,member_id,until) values (:id,:member,:until) on conflict(studio_id,member_id) do update set until=excluded.until")
                .setParameter("id", studio.value())
                .setParameter("member", UUID.fromString(member.value()))
                .setParameter("until", until)
                .executeUpdate();
    }

    public void deleteMember(MemberId member) {
        em.createNativeQuery("delete from loft.studio_ban where member_id = :member")
                .setParameter("member", UUID.fromString(member.value()))
                .executeUpdate();
    }
}
