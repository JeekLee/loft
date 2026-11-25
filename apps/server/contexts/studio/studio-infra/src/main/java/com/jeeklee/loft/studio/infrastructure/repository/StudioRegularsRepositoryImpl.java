package com.jeeklee.loft.studio.infrastructure.repository;

import com.jeeklee.loft.studio.application.repository.StudioRegularsRepository;
import com.jeeklee.loft.studio.domain.model.common.MemberId;
import com.jeeklee.loft.studio.domain.model.regulars.StudioRegulars;
import com.jeeklee.loft.studio.domain.model.studio.StudioId;
import jakarta.persistence.EntityManager;
import java.time.Instant;
import java.util.HashMap;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Repository;

@Repository
@RequiredArgsConstructor
class StudioRegularsRepositoryImpl implements StudioRegularsRepository {
    private final EntityManager entityManager;

    public StudioRegulars lock(StudioId id) {
        entityManager
                .createNativeQuery("select id from loft.studio where id = :id for update")
                .setParameter("id", id.value())
                .getResultList();
        return find(id);
    }

    public StudioRegulars find(StudioId id) {
        var members = new HashMap<MemberId, Instant>();
        for (Object raw : entityManager
                .createNativeQuery("select member_id, added_at from loft.studio_regular where studio_id = :id")
                .setParameter("id", id.value())
                .getResultList()) {
            Object[] row = (Object[]) raw;
            members.put(new MemberId(row[0].toString()), (Instant) row[1]);
        }
        return new StudioRegulars(id, members);
    }

    @Override
    public void insert(StudioId studio, MemberId member, Instant addedAt) {
        entityManager
                .createNativeQuery(
                        "insert into loft.studio_regular(studio_id,member_id,added_at) values (:id,:member,:at) on conflict(studio_id,member_id) do nothing")
                .setParameter("id", studio.value())
                .setParameter("member", UUID.fromString(member.value()))
                .setParameter("at", addedAt)
                .executeUpdate();
    }

    @Override
    public void remove(StudioId studio, MemberId member) {
        entityManager
                .createNativeQuery("delete from loft.studio_regular where studio_id = :id and member_id = :member")
                .setParameter("id", studio.value())
                .setParameter("member", UUID.fromString(member.value()))
                .executeUpdate();
    }

    @Override
    public void deleteStudio(StudioId studio) {
        entityManager
                .createNativeQuery("delete from loft.studio_regular where studio_id = :id")
                .setParameter("id", studio.value())
                .executeUpdate();
    }

    public void deleteMember(MemberId member) {
        entityManager
                .createNativeQuery("delete from loft.studio_regular where member_id = :member")
                .setParameter("member", UUID.fromString(member.value()))
                .executeUpdate();
    }
}
