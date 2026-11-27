package com.jeeklee.loft.architecture;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.jeeklee.loft.shared.support.event.IntegrationEventListener;
import com.jeeklee.loft.shared.support.event.contract.IntegrationEventContracts;
import com.tngtech.archunit.core.importer.ClassFileImporter;
import com.tngtech.archunit.core.importer.ImportOption;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

/** No business producers yet. Adding a listener without adding a test-only producer manifest fails here. */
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
                var annotation = method.getAnnotationOfType(IntegrationEventListener.class);
                consumers.add(new IntegrationEventContracts.Consumer(
                        annotation.value(),
                        annotation.schemaVersion(),
                        Class.forName(method.getRawParameterTypes().getFirst().getName())));
            }
        IntegrationEventContracts.check(new ObjectMapper().findAndRegisterModules(), List.of(), consumers);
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
