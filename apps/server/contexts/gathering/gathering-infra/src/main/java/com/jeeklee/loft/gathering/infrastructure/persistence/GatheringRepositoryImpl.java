package com.jeeklee.loft.gathering.infrastructure.persistence;

import com.jeeklee.loft.gathering.domain.model.gathering.StudioGathering;

import com.jeeklee.loft.gathering.application.repository.GatheringRepository;
import com.jeeklee.loft.gathering.domain.exception.GatheringErrorCode;
import com.jeeklee.loft.shared.exception.ExceptionCreator;
import jakarta.persistence.EntityManager;
import java.sql.SQLException;
import java.time.Instant;
import java.util.*;
import org.springframework.stereotype.Repository;

@Repository
class GatheringRepositoryImpl implements GatheringRepository {
    private final JpaGatheringRepository jpa;
    private final EntityManager em;

    GatheringRepositoryImpl(JpaGatheringRepository jpa, EntityManager em) {
        this.jpa = jpa;
        this.em = em;
    }

    @Override
    public void lock(String key) {
        em.createNativeQuery("select 1 from pg_advisory_xact_lock(hashtextextended(:key,0))")
                .setParameter("key", "gathering:" + key)
                .getSingleResult();
        em.clear();
    }

    @Override
    public Optional<StudioGathering> find(String id) {
        return jpa.findById(id).map(GatheringEntityMapper::toDomain);
    }

    @Override
    public Optional<StudioGathering> byClient(UUID actor, UUID client) {
        return jpa.findByCreatedByAndClientId(actor, client).map(GatheringEntityMapper::toDomain);
    }

    @Override
    public List<StudioGathering> venue(String key) {
        return jpa.findByVenueKey(key).stream()
                .map(GatheringEntityMapper::toDomain)
                .toList();
    }

    @Override
    public List<String> ownerVenues(UUID owner) {
        return jpa.ownerVenues(owner);
    }

    @Override
    public StudioGathering save(StudioGathering g) {
        try {
            return GatheringEntityMapper.toDomain(jpa.saveAndFlush(GatheringEntityMapper.toEntity(g)));
        } catch (RuntimeException e) {
            for (Throwable cause = e; cause != null; cause = cause.getCause())
                if (cause instanceof SQLException sql && "23P01".equals(sql.getSQLState()))
                    throw ExceptionCreator.create(GatheringErrorCode.OVERLAP, e);
            throw e;
        }
    }

    @Override
    public int purge(Instant cutoff, int limit) {
        @SuppressWarnings("unchecked")
        List<Object[]> candidates = em.createNativeQuery(
                        "select id,venue_key from loft.gathering where coalesce(cancelled_at,effective_ends_at)<:cutoff order by coalesce(cancelled_at,effective_ends_at),id limit :limit",
                        Object[].class)
                .setParameter("cutoff", cutoff)
                .setParameter("limit", Math.min(limit, 500))
                .getResultList();
        if (candidates.isEmpty()) return 0;
        candidates.stream().map(row -> (String) row[1]).distinct().sorted().forEach(this::lock);
        return jpa.purge(cutoff, candidates.stream().map(row -> (String) row[0]).toList());
    }
}
