package com.jeeklee.loft.studio.infrastructure.external.event;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.jeeklee.loft.shared.support.event.*;
import com.jeeklee.loft.studio.application.event.*;
import com.jeeklee.loft.studio.application.port.IntegrationEvents;
import java.time.*;
import java.util.*;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

@Component("studioOutboxIntegrationEvents")
@RequiredArgsConstructor
@org.springframework.transaction.annotation.Transactional(
        propagation = org.springframework.transaction.annotation.Propagation.MANDATORY)
public class OutboxIntegrationEvents implements IntegrationEvents {
    private final IntegrationEventPublisher integrationEventPublisher;
    private final ObjectMapper objectMapper;
    private final Clock clock;

    private IntegrationEventPublisher.Event event(String name, String key, Object fact) {
        return new IntegrationEventPublisher.Event(
                new EventEnvelope(UUID.randomUUID(), name, 1, clock.instant(), key, null),
                objectMapper.valueToTree(fact));
    }

    private void publish(String name, String key, Object fact) {
        var e = event(name, key, fact);
        integrationEventPublisher.publish(e.envelope(), e.payload());
    }

    public record Approved(
            String applicationId, String applicantId, String studioId, String name, int floor, int slot) {}

    public record Rejected(String applicationId, String applicantId, String name, String reason) {}

    public record Revoked(String studioId, String ownerId, String name, int floor, int slot, String reason) {}

    @Override
    public void publish(StudioApplicationApproved f) {
        publish(
                "studio.application-approved",
                "studio:decisions:" + f.applicantIdValue(),
                new Approved(
                        f.applicationIdValue(),
                        f.applicantIdValue(),
                        f.studioIdValue(),
                        f.nameValue(),
                        f.floorValue(),
                        f.slotValue()));
    }

    @Override
    public void publish(StudioApplicationRejected f) {
        publish(
                "studio.application-rejected",
                "studio:decisions:" + f.applicantIdValue(),
                new Rejected(f.applicationIdValue(), f.applicantIdValue(), f.nameValue(), f.reasonValue()));
    }

    @Override
    public void publish(StudioRevoked f) {
        publish(
                "studio.revoked",
                "studio:decisions:" + f.ownerIdValue(),
                new Revoked(
                        f.studioIdValue(),
                        f.ownerIdValue(),
                        f.nameValue(),
                        f.floorValue(),
                        f.slotValue(),
                        f.reasonValue()));
    }
}
