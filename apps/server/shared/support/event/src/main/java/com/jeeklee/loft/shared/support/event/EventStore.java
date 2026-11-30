package com.jeeklee.loft.shared.support.event;

import com.fasterxml.jackson.databind.JsonNode;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;

/** All statements deliberately use PostgreSQL row locks, JSONB and ON CONFLICT. */
public final class EventStore {
    private final JdbcTemplate jdbcTemplate;
    private final EventJson eventJson;
    private final EventRegistry eventRegistry;
    private final EventProperties eventProperties;
    private final EventMetrics eventMetrics;
    private final TransactionTemplate transactionTemplate;
    private final EventBackoff backoff;

    public EventStore(
            JdbcTemplate jdbcTemplate,
            EventJson eventJson,
            EventRegistry eventRegistry,
            EventProperties eventProperties,
            EventMetrics eventMetrics,
            PlatformTransactionManager transactionManager) {
        this.jdbcTemplate = jdbcTemplate;
        this.eventJson = eventJson;
        this.eventRegistry = eventRegistry;
        this.eventProperties = eventProperties;
        this.eventMetrics = eventMetrics;
        transactionTemplate = new TransactionTemplate(transactionManager);
        transactionTemplate.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
        backoff = new EventBackoff(eventProperties);
    }

    public void registerConsumers() {
        transactionTemplate.executeWithoutResult(tx -> {
            for (var listener : eventRegistry.all()) {
                var old = jdbcTemplate.queryForList(
                        "SELECT event_name,ordering_group FROM loft.integration_event_consumer WHERE consumer_id=?",
                        listener.consumer());
                if (!old.isEmpty()
                        && (!listener.name().equals(old.getFirst().get("event_name"))
                                || !java.util.Objects.equals(
                                        listener.group().isEmpty() ? null : listener.group(),
                                        old.getFirst().get("ordering_group"))))
                    throw new IllegalStateException("Consumer id cannot change its event name or ordering group");
                jdbcTemplate.update(
                        "INSERT INTO loft.integration_event_consumer(consumer_id,event_name,ordering_group) VALUES (?,?,?) ON CONFLICT (consumer_id) DO NOTHING",
                        listener.consumer(),
                        listener.name(),
                        listener.group().isEmpty() ? null : listener.group());
                jdbcTemplate.update("""
                        UPDATE loft.integration_event_delivery d SET status='FAILED',last_error_code='UNRESOLVED_CONSUMER',
                        lease_token=NULL,lease_until=NULL FROM loft.integration_event e
                        WHERE e.event_id=d.event_id AND d.consumer_id=? AND d.status <> 'COMPLETED'
                        AND (e.schema_version <> ? OR e.name <> ?)
                        """, listener.consumer(), listener.version(), listener.name());
            }
            List<String> unresolved = jdbcTemplate.queryForList(
                    "SELECT DISTINCT consumer_id FROM loft.integration_event_delivery WHERE status <> 'COMPLETED'",
                    String.class);
            for (String id : unresolved) {
                if (eventRegistry.all().stream().noneMatch(l -> l.consumer().equals(id))) {
                    jdbcTemplate.update(
                            "UPDATE loft.integration_event_delivery SET status='FAILED',last_error_code='UNRESOLVED_CONSUMER',lease_token=NULL,lease_until=NULL WHERE consumer_id=? AND status <> 'COMPLETED'",
                            id);
                }
            }
        });
    }

    /** Called only inside the publisher's MANDATORY transaction. */
    public void insert(EventEnvelope event, JsonNode payload, List<EventRegistry.Listener> listeners) {
        Long sequence = null;
        if (event.orderingKey() != null) {
            sequence = jdbcTemplate.queryForObject(
                    "INSERT INTO loft.integration_event_key(ordering_key,last_sequence) VALUES (?,1) ON CONFLICT(ordering_key) DO UPDATE SET last_sequence=loft.integration_event_key.last_sequence+1 RETURNING last_sequence",
                    Long.class,
                    event.orderingKey());
        }
        jdbcTemplate.update(
                "INSERT INTO loft.integration_event(event_id,name,schema_version,payload,occurred_at,ordering_key,key_sequence,correlation_id) VALUES (?,?,?,?::jsonb,?::timestamptz,?,?,?)",
                event.eventId(),
                event.name(),
                event.schemaVersion(),
                payload.toString(),
                event.occurredAt().toString(),
                event.orderingKey(),
                sequence,
                event.correlationId());
        for (var listener : listeners) {
            jdbcTemplate.update(
                    "INSERT INTO loft.integration_event_delivery(event_id,consumer_id,status) VALUES (?,?,'PENDING')",
                    event.eventId(),
                    listener.consumer());
        }
    }

    public List<Claim> claim() {
        return claim(eventProperties.batchSize());
    }

    public List<Claim> claim(int limit) {
        List<Claim> result = transactionTemplate.execute(tx -> {
            // Expired leases still respect row locks held by live listener transactions.
            var expired = jdbcTemplate.query(
                    """
                    UPDATE loft.integration_event_delivery d SET status=CASE WHEN attempts+1 >= ? THEN 'FAILED' ELSE 'RETRY' END,
                    attempts=attempts+1,last_error_code='LEASE_EXPIRED',lease_token=NULL,lease_until=NULL
                    WHERE (d.event_id,d.consumer_id) IN (SELECT event_id,consumer_id FROM loft.integration_event_delivery
                    WHERE status='IN_FLIGHT' AND lease_until < now() FOR UPDATE SKIP LOCKED LIMIT ?)
                    RETURNING d.event_id,d.consumer_id,d.status,
                    (SELECT name FROM loft.integration_event e WHERE e.event_id=d.event_id),d.attempts
                    """,
                    (rs, row) -> new Expired(
                            rs.getObject(1, UUID.class),
                            rs.getString(2),
                            rs.getString(3),
                            rs.getString(4),
                            rs.getInt(5)),
                    eventProperties.maxAttempts(),
                    eventProperties.batchSize());
            for (var lease : expired) {
                jdbcTemplate.update(
                        "UPDATE loft.integration_event_delivery SET next_attempt_at=now()+(? * interval '1 millisecond') WHERE event_id=? AND consumer_id=?",
                        backoff.delay(lease.attempts()).toMillis(),
                        lease.eventId(),
                        lease.consumer());
                eventMetrics.count(
                        lease.status().equals("FAILED") ? "failed" : "retry",
                        lease.name(),
                        lease.consumer(),
                        lease.status());
                org.slf4j.LoggerFactory.getLogger(EventStore.class)
                        .warn(
                                "Integration delivery eventId={} consumer={} error=LEASE_EXPIRED",
                                lease.eventId(),
                                lease.consumer());
            }
            UUID token = UUID.randomUUID();
            return jdbcTemplate.query(
                    """
                    WITH candidates AS (
                      SELECT d.event_id,d.consumer_id FROM loft.integration_event_delivery d
                      JOIN loft.integration_event e USING(event_id)
                      WHERE d.status IN ('PENDING','RETRY') AND d.next_attempt_at <= now()
                      AND NOT EXISTS (
                        SELECT 1 FROM loft.integration_event earlier JOIN loft.integration_event_delivery prior USING(event_id)
                        JOIN loft.integration_event_consumer pc ON pc.consumer_id=prior.consumer_id
                        JOIN loft.integration_event_consumer dc ON dc.consumer_id=d.consumer_id
                        WHERE (prior.consumer_id=d.consumer_id OR (dc.ordering_group IS NOT NULL AND pc.ordering_group=dc.ordering_group)) AND earlier.ordering_key=e.ordering_key
                        AND earlier.key_sequence < e.key_sequence AND prior.status <> 'COMPLETED')
                      ORDER BY e.created_at,e.event_id FOR UPDATE OF d SKIP LOCKED LIMIT ?
                    ) UPDATE loft.integration_event_delivery d SET status='IN_FLIGHT',lease_token=?,
                      lease_until=now()+(? * interval '1 millisecond') FROM candidates c
                    WHERE d.event_id=c.event_id AND d.consumer_id=c.consumer_id RETURNING d.event_id,d.consumer_id,d.lease_token
                    """,
                    (rs, row) -> new Claim(rs.getObject(1, UUID.class), rs.getString(2), rs.getObject(3, UUID.class)),
                    limit,
                    token,
                    eventProperties.lease().toMillis());
        });
        return result == null ? List.of() : result;
    }

    public void deliver(Claim claim) {
        try {
            transactionTemplate.executeWithoutResult(tx -> {
                List<Stored> rows = jdbcTemplate.query(
                        """
                        SELECT e.*,d.attempts FROM loft.integration_event_delivery d JOIN loft.integration_event e USING(event_id)
                        WHERE d.event_id=? AND d.consumer_id=? AND d.status='IN_FLIGHT' AND d.lease_token=?
                        AND d.lease_until > now() FOR UPDATE OF d
                        """, (rs, row) -> stored(rs), claim.eventId(), claim.consumer(), claim.token());
                if (rows.isEmpty()) return;
                Stored stored = rows.getFirst();
                var listener = eventRegistry.consumer(claim.consumer());
                if (!listener.name().equals(stored.envelope().name())
                        || listener.version() != stored.envelope().schemaVersion())
                    throw new IllegalStateException("Consumer schema version unavailable");
                // This locked delivery is the execution gate: reclaim/renew cannot race the handler, even after lease
                // expiry.
                jdbcTemplate.update(
                        "UPDATE loft.integration_event_delivery SET lease_until=now()+(? * interval '1 millisecond') WHERE event_id=? AND consumer_id=?",
                        eventProperties.lease().toMillis(),
                        claim.eventId(),
                        claim.consumer());
                int receipt = jdbcTemplate.update(
                        "INSERT INTO loft.integration_event_receipt(consumer_id,event_id) VALUES (?,?) ON CONFLICT DO NOTHING",
                        claim.consumer(),
                        claim.eventId());
                long start = System.nanoTime();
                if (receipt == 1)
                    eventRegistry.invoke(
                            listener,
                            stored.payload(),
                            new DeliveryContext(
                                    stored.envelope(),
                                    stored.attempts() + 1,
                                    stored.producerTransactionId(),
                                    stored.producerSnapshot()));
                else eventMetrics.count("duplicate", listener.name(), listener.consumer(), "COMPLETED");
                jdbcTemplate.update(
                        "UPDATE loft.integration_event_delivery SET status='COMPLETED',completed_at=now(),lease_token=NULL,lease_until=NULL,last_error_code=NULL WHERE event_id=? AND consumer_id=?",
                        claim.eventId(),
                        claim.consumer());
                // Serialize completion aggregation on the event so simultaneous fanout completions cannot miss each
                // other.
                jdbcTemplate.queryForObject(
                        "SELECT event_id FROM loft.integration_event WHERE event_id=? FOR UPDATE",
                        UUID.class,
                        claim.eventId());
                jdbcTemplate.update(
                        "UPDATE loft.integration_event e SET completed_at=now() WHERE event_id=? AND NOT EXISTS (SELECT 1 FROM loft.integration_event_delivery d WHERE d.event_id=e.event_id AND d.status <> 'COMPLETED')",
                        claim.eventId());
                eventMetrics.count("delivered", listener.name(), listener.consumer(), "COMPLETED");
                eventMetrics.time(
                        "handler.duration",
                        listener.name(),
                        listener.consumer(),
                        "COMPLETED",
                        System.nanoTime() - start);
                eventMetrics.time(
                        "delivery.lag",
                        listener.name(),
                        listener.consumer(),
                        "COMPLETED",
                        Math.max(
                                0,
                                java.time.Duration.between(stored.envelope().occurredAt(), Instant.now())
                                        .toNanos()));
            });
        } catch (RuntimeException failure) {
            fail(claim, failure.getClass().getSimpleName());
        }
    }

    private Stored stored(ResultSet rs) throws SQLException {
        return new Stored(
                new EventEnvelope(
                        rs.getObject("event_id", UUID.class),
                        rs.getString("name"),
                        rs.getInt("schema_version"),
                        rs.getTimestamp("occurred_at").toInstant(),
                        rs.getString("ordering_key"),
                        rs.getString("correlation_id")),
                eventJson.read(rs.getString("payload")),
                rs.getInt("attempts"),
                rs.getString("producer_xid"),
                rs.getString("producer_snapshot"));
    }

    private void fail(Claim claim, String error) {
        transactionTemplate.executeWithoutResult(tx -> {
            List<Integer> attempts = jdbcTemplate.queryForList(
                    "SELECT attempts FROM loft.integration_event_delivery WHERE event_id=? AND consumer_id=? AND lease_token=? AND status='IN_FLIGHT' FOR UPDATE",
                    Integer.class,
                    claim.eventId(),
                    claim.consumer(),
                    claim.token());
            if (attempts.isEmpty()) return;
            int attempt = attempts.getFirst() + 1;
            String status = attempt >= eventProperties.maxAttempts() ? "FAILED" : "RETRY";
            jdbcTemplate.update(
                    "UPDATE loft.integration_event_delivery SET status=?,attempts=?,next_attempt_at=now()+(? * interval '1 millisecond'),lease_token=NULL,lease_until=NULL,last_error_code=? WHERE event_id=? AND consumer_id=? AND lease_token=?",
                    status,
                    attempt,
                    backoff.delay(attempt).toMillis(),
                    error,
                    claim.eventId(),
                    claim.consumer(),
                    claim.token());
            String name = jdbcTemplate.queryForObject(
                    "SELECT name FROM loft.integration_event WHERE event_id=?", String.class, claim.eventId());
            eventMetrics.count(
                    status.equals("FAILED") ? "failed" : "retry",
                    name == null ? "unknown" : name,
                    claim.consumer(),
                    status);
            org.slf4j.LoggerFactory.getLogger(EventStore.class)
                    .warn(
                            "Integration delivery eventId={} consumer={} error={}",
                            claim.eventId(),
                            claim.consumer(),
                            error);
        });
    }

    /** Explicit internal operation: same identity only, no skip and no endpoint. */
    public void redeliver(UUID eventId, String consumer, String actor, String reason) {
        if (actor.isBlank() || actor.length() > 160 || reason.isBlank() || reason.length() > 500)
            throw new IllegalArgumentException("Redelivery requires actor and reason");
        var listener = eventRegistry.consumer(consumer);
        transactionTemplate.executeWithoutResult(tx -> {
            var metadata = jdbcTemplate.queryForMap(
                    "SELECT name,schema_version FROM loft.integration_event WHERE event_id=?", eventId);
            if (!listener.name().equals(metadata.get("name"))
                    || listener.version() != ((Number) metadata.getOrDefault("schema_version", 0)).intValue())
                throw new IllegalArgumentException(
                        "Redelivery requires a registered handler for the retained event schema");
            int changed = jdbcTemplate.update(
                    "UPDATE loft.integration_event_delivery SET status='RETRY',attempts=0,next_attempt_at=now(),lease_token=NULL,lease_until=NULL,last_error_code=NULL WHERE event_id=? AND consumer_id=? AND status='FAILED'",
                    eventId,
                    consumer);
            if (changed != 1) throw new IllegalArgumentException("Only retained FAILED deliveries may be redelivered");
            jdbcTemplate.update(
                    "INSERT INTO loft.integration_event_redelivery(event_id,consumer_id,actor,reason) VALUES (?,?,?,?)",
                    eventId,
                    consumer,
                    actor,
                    reason);
        });
    }

    public void cleanup() {
        long start = System.nanoTime();
        transactionTemplate.executeWithoutResult(tx -> {
            List<UUID> ids = jdbcTemplate.queryForList(
                    "SELECT e.event_id FROM loft.integration_event e WHERE completed_at < now()-(? * interval '1 millisecond') AND NOT EXISTS (SELECT 1 FROM loft.integration_event_delivery d WHERE d.event_id=e.event_id AND d.status <> 'COMPLETED') ORDER BY completed_at FOR UPDATE SKIP LOCKED LIMIT ?",
                    UUID.class,
                    eventProperties.eventRetention().toMillis(),
                    eventProperties.batchSize());
            for (UUID id : ids) {
                jdbcTemplate.update(
                        "DELETE FROM loft.integration_event_delivery WHERE event_id=? AND status='COMPLETED'", id);
                jdbcTemplate.update("DELETE FROM loft.integration_event WHERE event_id=?", id);
            }
            // A receipt remains while any retained event can still be replayed, including FAILED.
            jdbcTemplate.update(
                    "DELETE FROM loft.integration_event_receipt r WHERE (consumer_id,event_id) IN (SELECT consumer_id,event_id FROM loft.integration_event_receipt old WHERE processed_at < now()-(? * interval '1 millisecond') AND NOT EXISTS (SELECT 1 FROM loft.integration_event e WHERE e.event_id=old.event_id) LIMIT ?)",
                    eventProperties.receiptRetention().toMillis(),
                    eventProperties.batchSize());
        });
        eventMetrics.time("cleanup.duration", "all", "all", "COMPLETED", System.nanoTime() - start);
    }

    public Map<String, Object> backlog() {
        for (var listener : eventRegistry.all()) {
            Long blocked = jdbcTemplate.queryForObject("""
                    SELECT count(*) FROM loft.integration_event_delivery d JOIN loft.integration_event e USING(event_id)
                    WHERE d.consumer_id=? AND d.status <> 'COMPLETED' AND EXISTS (
                    SELECT 1 FROM loft.integration_event earlier JOIN loft.integration_event_delivery prior USING(event_id)
                    JOIN loft.integration_event_consumer pc ON pc.consumer_id=prior.consumer_id
                        JOIN loft.integration_event_consumer dc ON dc.consumer_id=d.consumer_id
                        WHERE (prior.consumer_id=d.consumer_id OR (dc.ordering_group IS NOT NULL AND pc.ordering_group=dc.ordering_group)) AND earlier.ordering_key=e.ordering_key
                    AND earlier.key_sequence < e.key_sequence AND prior.status <> 'COMPLETED')
                    """, Long.class, listener.consumer());
            eventMetrics.gauge(
                    "blocked", listener.name(), listener.consumer(), "BLOCKED", blocked == null ? 0 : blocked);
        }
        return jdbcTemplate.queryForMap("""
                SELECT count(*) FILTER (WHERE d.status='FAILED') AS failed,
                count(*) FILTER (WHERE d.status='IN_FLIGHT' AND d.lease_until < now()) AS expired_leases,
                coalesce(max(extract(epoch FROM now()-e.created_at)) FILTER (WHERE d.status <> 'COMPLETED'),0) AS oldest_pending_seconds,
                count(DISTINCT d.consumer_id) FILTER (WHERE d.status <> 'COMPLETED' AND d.last_error_code='UNRESOLVED_CONSUMER') AS unresolved_consumers
                FROM loft.integration_event_delivery d JOIN loft.integration_event e USING(event_id)
                """);
    }

    public record Claim(UUID eventId, String consumer, UUID token) {}

    private record Stored(
            EventEnvelope envelope,
            JsonNode payload,
            int attempts,
            @org.jspecify.annotations.Nullable String producerTransactionId,
            @org.jspecify.annotations.Nullable String producerSnapshot) {}

    private record Expired(UUID eventId, String consumer, String status, String name, int attempts) {}
}
