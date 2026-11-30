package com.jeeklee.loft.architecture;

import static org.assertj.core.api.Assertions.assertThat;

import com.jeeklee.loft.shared.support.event.IntegrationEventListener;
import com.jeeklee.loft.shared.support.event.contract.IntegrationEventContracts;
import com.tngtech.archunit.core.importer.ClassFileImporter;
import com.tngtech.archunit.core.importer.ImportOption;
import java.time.Instant;
import java.util.*;
import org.junit.jupiter.api.Test;

class NotificationConsumerManifestTest {
    static final Map<String, String> EVENTS = Map.ofEntries(
            Map.entry("friend-request-sent", "social.friend-request-sent"),
            Map.entry("friend-request-accepted", "social.friend-request-accepted"),
            Map.entry("friend-request-closed", "social.friend-request-closed"),
            Map.entry("friendship-ended", "social.friendship-ended"),
            Map.entry("message-sent", "social.message-sent"),
            Map.entry("conversation-read", "social.conversation-read"),
            Map.entry("messages-forgotten", "social.messages-forgotten"),
            Map.entry("messages-redacted", "social.messages-redacted"),
            Map.entry("application-approved", "studio.application-approved"),
            Map.entry("application-rejected", "studio.application-rejected"),
            Map.entry("studio-revoked", "studio.revoked"));

    @Test
    void exactDurableManifestAndNoProducerAppDependency() {
        var classes = new ClassFileImporter()
                .withImportOption(ImportOption.Predefined.DO_NOT_INCLUDE_TESTS)
                .importPackages("com.jeeklee.loft");
        var actual = new TreeMap<String, String>();
        for (var type : classes)
            for (var method : type.getMethods()) {
                if (!method.isAnnotatedWith(IntegrationEventListener.class)) continue;
                var a = method.getAnnotationOfType(IntegrationEventListener.class);
                if (!a.group().equals("notification.business")) continue;
                assertThat(type.getPackageName()).isEqualTo("com.jeeklee.loft.notification.api.event");
                assertThat(actual.put(a.consumer(), a.value())).isNull();
            }
        var expected = new TreeMap<String, String>();
        EVENTS.forEach((id, name) -> expected.put("notification." + id, name));
        assertThat(actual).containsExactlyInAnyOrderEntriesOf(expected);
        com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses()
                .that()
                .resideInAPackage("..notification..")
                .should()
                .dependOnClassesThat()
                .resideInAPackage("..social.application..")
                .check(classes);
    }

    static List<IntegrationEventContracts.Producer> producers() throws Exception {
        var result = new ArrayList<IntegrationEventContracts.Producer>();
        String social = "com.jeeklee.loft.social.infrastructure.external.event.OutboxIntegrationEvents$";
        String studio = "com.jeeklee.loft.studio.infrastructure.external.event.OutboxIntegrationEvents$";
        var records = Map.ofEntries(
                Map.entry("friend-request-sent", "Request"),
                Map.entry("friend-request-accepted", "Accepted"),
                Map.entry("friend-request-closed", "Closed"),
                Map.entry("friendship-ended", "Ended"),
                Map.entry("message-sent", "Sent"),
                Map.entry("conversation-read", "Read"),
                Map.entry("messages-forgotten", "Forgotten"),
                Map.entry("messages-redacted", "Redacted"),
                Map.entry("application-approved", "Approved"),
                Map.entry("application-rejected", "Rejected"),
                Map.entry("studio-revoked", "Revoked"));
        for (var entry : EVENTS.entrySet()) {
            Class<?> type = Class.forName(
                    (entry.getValue().startsWith("social.") ? social : studio) + records.get(entry.getKey()));
            var fields = type.getRecordComponents();
            Object[] values = new Object[fields.length];
            for (int i = 0; i < fields.length; i++) {
                Class<?> t = fields[i].getType();
                values[i] = t == String.class
                        ? "sample"
                        : t == UUID.class
                                ? new UUID(0, 1)
                                : t == Instant.class
                                        ? Instant.EPOCH
                                        : t == int.class ? 1 : t == boolean.class ? true : List.of();
            }
            Object sample = type.getDeclaredConstructors()[0].newInstance(values);
            result.add(new IntegrationEventContracts.Producer(entry.getValue(), 1, type, sample));
        }
        return result;
    }
}
