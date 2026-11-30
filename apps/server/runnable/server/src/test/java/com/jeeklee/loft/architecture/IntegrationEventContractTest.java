package com.jeeklee.loft.architecture;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.jeeklee.loft.shared.support.event.IntegrationEventListener;
import com.jeeklee.loft.shared.support.event.contract.IntegrationEventContracts;
import com.tngtech.archunit.core.importer.ClassFileImporter;
import com.tngtech.archunit.core.importer.ImportOption;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

/** Discovers every production consumer against producer schemas. Adding a listener without adding a test-only producer manifest fails here. */
class IntegrationEventContractTest {
    @Test
    void productionContracts() throws Exception {
        var classes = new ClassFileImporter()
                .withImportOption(ImportOption.Predefined.DO_NOT_INCLUDE_TESTS)
                .withImportOption(
                        location -> !location.contains("/testFixtures/") && !location.contains("-test-fixtures.jar"))
                .importPackages("com.jeeklee.loft");
        var consumers = new ArrayList<IntegrationEventContracts.Consumer>();
        for (var type : classes)
            for (var method : type.getMethods()) {
                if (!method.isAnnotatedWith(IntegrationEventListener.class)) continue;
                assertThat(type.getPackageName())
                        .as("consumer listener package")
                        .endsWith(".api.event");
                assertThat(method.getRawParameterTypes().getFirst().getPackageName())
                        .as("consumer record package")
                        .endsWith(".api.event");
                var annotation = method.getAnnotationOfType(IntegrationEventListener.class);
                consumers.add(new IntegrationEventContracts.Consumer(
                        annotation.value(),
                        annotation.schemaVersion(),
                        Class.forName(method.getRawParameterTypes().getFirst().getName())));
            }
        IntegrationEventContracts.check(
                new ObjectMapper().findAndRegisterModules(),
                List.of(
                        new IntegrationEventContracts.Producer(
                                "notification.view-changed",
                                1,
                                com.jeeklee.loft.notification.infrastructure.external.realtime.NotificationChangePushes
                                        .Changed.class,
                                new com.jeeklee.loft.notification.infrastructure.external.realtime
                                        .NotificationChangePushes.Changed("user", java.util.List.of(), 1)),
                        new IntegrationEventContracts.Producer(
                                "studio.announcements-changed",
                                1,
                                com.jeeklee.loft.studio.api.event.LegacyAnnouncementEvents.Announcements.class,
                                new com.jeeklee.loft.studio.api.event.LegacyAnnouncementEvents.Announcements("studio")),
                        new IntegrationEventContracts.Producer(
                                "studio.gatherings-changed",
                                1,
                                com.jeeklee.loft.studio.infrastructure.external.realtime.StudioGatheringChanges
                                        .Gatherings.class,
                                new com.jeeklee.loft.studio.infrastructure.external.realtime.StudioGatheringChanges
                                        .Gatherings(true)),
                        new IntegrationEventContracts.Producer(
                                "world.stage-began",
                                1,
                                com.jeeklee.loft.world.application.event.StageFact.class,
                                new com.jeeklee.loft.world.application.event.StageFact(
                                        "studio",
                                        "item",
                                        "01890a5d-ac96-774b-bcce-b302099a8057",
                                        1,
                                        "epoch",
                                        "STAGE_REMOVED")),
                        new IntegrationEventContracts.Producer(
                                "world.stage-ended",
                                1,
                                com.jeeklee.loft.world.application.event.StageFact.class,
                                new com.jeeklee.loft.world.application.event.StageFact(
                                        "studio",
                                        "item",
                                        "01890a5d-ac96-774b-bcce-b302099a8057",
                                        1,
                                        "epoch",
                                        "STAGE_REMOVED")),
                        new IntegrationEventContracts.Producer(
                                "social.friends-changed",
                                1,
                                com.jeeklee.loft.social.infrastructure.external.realtime.SocialChangePushes.Friends
                                        .class,
                                new com.jeeklee.loft.social.infrastructure.external.realtime.SocialChangePushes.Friends(
                                        java.util.Set.of("user"), "ACCEPTED")),
                        new IntegrationEventContracts.Producer(
                                "social.messages-changed",
                                1,
                                com.jeeklee.loft.social.infrastructure.external.realtime.SocialChangePushes.Message
                                        .class,
                                new com.jeeklee.loft.social.infrastructure.external.realtime.SocialChangePushes.Message(
                                        "user",
                                        new com.jeeklee.loft.social.application.dto.MessagesChange(
                                                new com.jeeklee.loft.social.application.dto.ConversationSummary(
                                                        "c",
                                                        new com.jeeklee.loft.social.application.dto.Counterpart(
                                                                java.util.UUID.randomUUID(), null, null, false, true),
                                                        null,
                                                        0,
                                                        false,
                                                        null),
                                                java.util.List.of(),
                                                null,
                                                0))),
                        new IntegrationEventContracts.Producer(
                                "world.baseline-queued",
                                1,
                                com.jeeklee.loft.world.api.event.LegacyAudienceEvents.Baseline.class,
                                new com.jeeklee.loft.world.api.event.LegacyAudienceEvents.Baseline(
                                        "user", "connection", "hall", 1, 1)),
                        new IntegrationEventContracts.Producer(
                                "world.space-occupancy-changed",
                                1,
                                com.jeeklee.loft.world.api.event.LegacyAudienceEvents.Occupancy.class,
                                new com.jeeklee.loft.world.api.event.LegacyAudienceEvents.Occupancy("studio", true)),
                        new IntegrationEventContracts.Producer(
                                com.jeeklee.loft.identity.application.event.AccountDeleted.NAME,
                                1,
                                com.jeeklee.loft.identity.application.event.AccountDeleted.class,
                                new com.jeeklee.loft.identity.application.event.AccountDeleted(
                                        "01890a5d-ac96-774b-bcce-b302099a8057", 1795737600000L)),
                        new IntegrationEventContracts.Producer(
                                "identity.nickname-changed",
                                1,
                                com.jeeklee.loft.identity.api.event.LegacyProfileEvents.User.class,
                                new com.jeeklee.loft.identity.api.event.LegacyProfileEvents.User("user")),
                        new IntegrationEventContracts.Producer(
                                "identity.avatar-changed",
                                1,
                                com.jeeklee.loft.identity.api.event.LegacyProfileEvents.User.class,
                                new com.jeeklee.loft.identity.api.event.LegacyProfileEvents.User("user")),
                        new IntegrationEventContracts.Producer(
                                "identity.user-deleted",
                                1,
                                com.jeeklee.loft.identity.api.event.LegacyProfileEvents.User.class,
                                new com.jeeklee.loft.identity.api.event.LegacyProfileEvents.User("user")),
                        new IntegrationEventContracts.Producer(
                                "social.user-blocked",
                                1,
                                com.jeeklee.loft.social.api.event.LegacyBlockEvents.Block.class,
                                new com.jeeklee.loft.social.api.event.LegacyBlockEvents.Block("blocker", "blocked")),
                        new IntegrationEventContracts.Producer(
                                "social.user-unblocked",
                                1,
                                com.jeeklee.loft.social.api.event.LegacyBlockEvents.Block.class,
                                new com.jeeklee.loft.social.api.event.LegacyBlockEvents.Block("blocker", "blocked")),
                        new IntegrationEventContracts.Producer(
                                "studio.directory-changed",
                                1,
                                com.jeeklee.loft.studio.api.event.LegacyDirectoryEvents.Studio.class,
                                new com.jeeklee.loft.studio.api.event.LegacyDirectoryEvents.Studio("studio")),
                        new IntegrationEventContracts.Producer(
                                "studio.directory-closed",
                                1,
                                com.jeeklee.loft.studio.api.event.LegacyDirectoryEvents.Studio.class,
                                new com.jeeklee.loft.studio.api.event.LegacyDirectoryEvents.Studio("studio")),
                        new IntegrationEventContracts.Producer(
                                "studio.floor-added",
                                1,
                                com.jeeklee.loft.studio.api.event.LegacyDirectoryEvents.Floor.class,
                                new com.jeeklee.loft.studio.api.event.LegacyDirectoryEvents.Floor("3"))),
                consumers);
    }

    public record Producer(long id, String ignored) {}

    public record Consumer(long id) {}

    @Test
    void fixtureContract() {
        IntegrationEventContracts.check(
                new ObjectMapper(),
                List.of(new IntegrationEventContracts.Producer(
                        "fixture.fact", 1, Producer.class, new Producer(1, "extra"))),
                List.of(new IntegrationEventContracts.Consumer("fixture.fact", 1, Consumer.class)));
    }
}
