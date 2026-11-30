package com.jeeklee.loft.architecture;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.jeeklee.archfixture.admin.infrastructure.config.AdminJpaConfig;
import com.jeeklee.archfixture.moderation.infrastructure.ModerationJpaConfig;
import com.jeeklee.archfixture.playback.infrastructure.QueueJpaRow;
import com.jeeklee.archfixture.playback.infrastructure.config.PlaybackJpaConfig;
import com.jeeklee.archfixture.studio.infrastructure.config.StudioPersistenceConfig;
import com.jeeklee.archfixture.track.infrastructure.config.TrackJpaConfig;
import com.jeeklee.archfixture.track.infrastructure.entity.TrackJpaEntity;
import com.jeeklee.archfixture.track.infrastructure.repository.jpa.JpaTrackRepository;
import com.jeeklee.archfixture.voice.infrastructure.config.VoiceJpaSetup;
import com.jeeklee.archfixture.world.infrastructure.entity.WorldJpaEntity;
import com.jeeklee.loft.archfixture.FixtureRootThing;
import com.jeeklee.loft.archfixture.admin.application.AdminReport;
import com.jeeklee.loft.archfixture.api.FixtureWiring;
import com.jeeklee.loft.archfixture.api.config.FixtureConfigUsesApp;
import com.jeeklee.loft.archfixture.api.realtime.WorldGateway;
import com.jeeklee.loft.archfixture.lobby.LobbyThing;
import com.jeeklee.loft.archfixture.playback.application.QueueReportsToAdmin;
import com.jeeklee.loft.archfixture.playback.application.QueueUsesInfrastructure;
import com.jeeklee.loft.archfixture.playback.application.QueueUsesStudio;
import com.jeeklee.loft.archfixture.playback.infrastructure.QueueRow;
import com.jeeklee.loft.archfixture.protocol.FixtureMessage;
import com.jeeklee.loft.archfixture.shared.FixtureShared;
import com.jeeklee.loft.archfixture.shared.FixtureSharedError;
import com.jeeklee.loft.archfixture.shared.SharedLeaksIntoStudio;
import com.jeeklee.loft.archfixture.shared.SharedUsesJackson;
import com.jeeklee.loft.archfixture.shared.SharedUsesJpa;
import com.jeeklee.loft.archfixture.shared.SharedUsesProtocol;
import com.jeeklee.loft.archfixture.shared.SharedUsesSpring;
import com.jeeklee.loft.archfixture.shared.SharedUsesWiring;
import com.jeeklee.loft.archfixture.studio.application.StudioCallsWiring;
import com.jeeklee.loft.archfixture.studio.application.StudioUsesProtocol;
import com.jeeklee.loft.archfixture.studio.application.StudioUsesRoot;
import com.jeeklee.loft.archfixture.studio.domain.StudioComponent;
import com.jeeklee.loft.archfixture.studio.domain.StudioEntity;
import com.jeeklee.loft.archfixture.studio.domain.StudioId;
import com.jeeklee.loft.archfixture.studio.domain.StudioJson;
import com.jeeklee.loft.archfixture.studio.domain.StudioPolicy;
import com.jeeklee.loft.archfixture.studio.domain.StudioPublishingPolicy;
import com.jeeklee.loft.archfixture.studio.infrastructure.StudioCompliantEntity;
import com.jeeklee.loft.archfixture.studio.infrastructure.StudioDefaultRow;
import com.jeeklee.loft.archfixture.studio.infrastructure.StudioGetterRow;
import com.jeeklee.loft.archfixture.studio.infrastructure.StudioOrdinalRow;
import com.jeeklee.loft.archfixture.studio.infrastructure.StudioRow;
import com.jeeklee.loft.archfixture.studio.infrastructure.StudioUnannotatedEmbeddable;
import com.jeeklee.loft.archfixture.studio.infrastructure.StudioUnannotatedEntity;
import com.tngtech.archunit.core.domain.JavaClasses;
import com.tngtech.archunit.core.importer.ClassFileImporter;
import com.tngtech.archunit.lang.ArchRule;
import com.tngtech.archunit.lang.EvaluationResult;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

/**
 * Proves each rule in {@link ArchitectureRules} catches a violation (and does not flag compliant code), using
 * fixtures under {@code com.jeeklee.loft.archfixture} as a stand-in package root.
 */
class ArchitectureRulesSelfTest {
    @Test
    void nullMarkedPackagesRequireTheirOwnAnnotatedPackageInfo() {
        var fixtures = new ClassFileImporter().importPackages("com.jeeklee.archfixture.nullmarked");
        var result = ArchitectureRules.packagesAreNullMarked("com.jeeklee.archfixture.nullmarked")
                .evaluate(fixtures);
        assertThat(fixtures.contain("com.jeeklee.archfixture.nullmarked.good.package-info"))
                .isTrue();
        assertThat(result.getFailureReport().getDetails()).hasSize(3);
        assertThat(result.getFailureReport().toString())
                .contains(
                        "nullmarked.missing must declare",
                        "nullmarked.good.child must declare",
                        "nullmarked.unmarked must declare")
                .doesNotContain("nullmarked.good must declare", "nullmarked.protocol must declare");
    }

    @org.junit.jupiter.api.Test
    void apiDomainBanRejectsDomainImport() {
        var rule = ArchitectureRules.apiDoesNotDependOnDomain("com.jeeklee.archfixture.apidomain");
        for (var type : java.util.List.of(
                com.jeeklee.archfixture.apidomain.bulletin.api.ApiUsesDomain.class,
                com.jeeklee.archfixture.apidomain.identity.api.BadApi.class,
                com.jeeklee.archfixture.apidomain.moderation.api.ApiUsesDomain.class,
                com.jeeklee.archfixture.apidomain.notification.api.ApiUsesDomain.class,
                com.jeeklee.archfixture.apidomain.playback.api.ApiUsesDomain.class,
                com.jeeklee.archfixture.apidomain.social.api.ApiUsesDomain.class,
                com.jeeklee.archfixture.apidomain.studio.api.ApiUsesDomain.class,
                com.jeeklee.archfixture.apidomain.track.api.ApiUsesDomain.class,
                com.jeeklee.archfixture.apidomain.voice.api.ApiUsesDomain.class,
                com.jeeklee.archfixture.apidomain.world.api.ApiUsesDomain.class)) {
            var fixture = new ClassFileImporter().importClasses(type);
            var result = rule.evaluate(fixture);
            assertThat(result.hasViolation()).as(type.getName()).isTrue();
            assertThat(result.getFailureReport().toString()).contains(type.getName());
        }
    }

    @Test
    void injectedFieldNamesRejectRolesIncludingGenericInfraAndMetaStereotypes() {
        var fixtures = com.jeeklee.archfixture.fieldnames.FieldNameFixtures.class;
        var result = ArchitectureRules.injectedFieldsNameTheirTypes("com.jeeklee.archfixture.fieldnames")
                .evaluate(new ClassFileImporter().importClasses(fixtures.getDeclaredClasses()));
        assertThat(result.hasViolation()).isTrue();
        assertThat(result.getFailureReport().toString())
                .contains(
                        "Wrong.accounts",
                        "Wrong.parser",
                        "Wrong.io",
                        "Wrong.time",
                        "Wrong.services",
                        "Wrong.statuses",
                        "Wrong.parsers",
                        "Wrong.provider",
                        "Wrong.optional",
                        "WrongConfig.service",
                        "WrongMultiplicity.first",
                        "WrongMultiplicity.second",
                        "Product.accounts")
                .doesNotContain("Correct.", "ValuesAndMultiplicity.", "StaticAndMutable.", "NonBean.");
    }

    @Test
    void applicationServicesRecognizeStereotypesAndBeanFactoriesAndRejectBeansOutsideService() {
        var fixtures = new ClassFileImporter().importPackages("com.jeeklee.archfixture.applayout");
        var result = ArchitectureRules.applicationRole("service", "com.jeeklee.archfixture.applayout")
                .evaluate(fixtures);
        assertThat(result.getFailureReport().getDetails())
                .hasSize(2)
                .anySatisfy(d -> assertThat(d).contains("NotABean"))
                .anySatisfy(d -> assertThat(d).contains("MisplacedBean"))
                .noneSatisfy(d -> assertThat(d).containsAnyOf("AnnotatedBean", "FactoryBean"));
    }

    @Test
    void realtimeRequestsMustBeActualRouteRegistrars() {
        var result = ArchitectureRules.apiLayout("com.jeeklee.archfixture.realtimeapilayout")
                .evaluate(new ClassFileImporter().importPackages("com.jeeklee.archfixture.realtimeapilayout"));
        assertThat(result.getFailureReport().getDetails()).hasSize(1);
        assertThat(result.getFailureReport().toString()).contains("BadRequests").doesNotContain("GoodRequests");
    }

    @Test
    void apiLayoutRejectsMisplacedTypesAndAllowsRolePackagesAndDocumentedFeatures() {
        var fixtures = new ClassFileImporter().importPackages("com.jeeklee.archfixture.apilayout");
        var result =
                ArchitectureRules.apiLayout("com.jeeklee.archfixture.apilayout").evaluate(fixtures);
        assertThat(result.getFailureReport().getDetails()).hasSize(13);
        for (String name : new String[] {
            "MisplacedApi",
            "ClassApi",
            "MisplacedController",
            "MisplacedEndpoint",
            "WrongRequest",
            "WrongForm",
            "WrongResponse",
            "WrongView",
            "WrongConfig",
            "WrongProperties",
            "UnknownHelper",
            "WrongSecurity",
            "WrongApiGroupConfig"
        }) {
            assertThat(result.getFailureReport().toString()).contains("." + name + " must use");
        }
        assertThat(result.getFailureReport().toString())
                .doesNotContain("Good", "DevLogin", "E2eClock", "NestedResponse");
    }

    private static final ArchitectureRules.RuleSet RULES = ArchitectureRules.forRoot("com.jeeklee.loft.archfixture");

    /** Persistence fixtures live outside the application's component scan (see their package-info). */
    private static final ArchitectureRules.RuleSet PERSISTENCE_RULES =
            ArchitectureRules.forRoot("com.jeeklee.archfixture");

    private static JavaClasses classes(Class<?>... types) {
        return new ClassFileImporter().importClasses(types);
    }

    private static EvaluationResult evaluate(ArchRule rule, Class<?>... types) {
        return rule.evaluate(classes(types));
    }

    @Test
    void recordNullabilityReadsClassRetainedLombokAndTypeUseJSpecify() {
        var rule = ArchitectureRules.recordNullabilityIsExplicit("com.jeeklee.archfixture");
        var missing = evaluate(rule, com.jeeklee.archfixture.studio.domain.NullabilityFixtures.Missing.class);
        assertThat(missing.hasViolation()).isTrue();
        assertThat(missing.getFailureReport().toString()).contains("Missing.value");
        var declared = com.jeeklee.archfixture.studio.domain.NullabilityFixtures.Declared.class;
        assertThat(classes(declared).get(declared).getField("value").isAnnotatedWith("lombok.NonNull"))
                .isTrue();
        assertThat(evaluate(rule, declared).hasViolation()).isFalse();
        assertThat(evaluate(rule, com.jeeklee.archfixture.studio.application.dto.NullabilityDtos.Missing.class)
                        .hasViolation())
                .isTrue();
        assertThat(evaluate(rule, com.jeeklee.archfixture.studio.application.dto.NullabilityDtos.Declared.class)
                        .hasViolation())
                .isFalse();
        assertThatThrownBy(() ->
                        new com.jeeklee.archfixture.studio.domain.NullabilityFixtures.Declared(null, null, -1, null))
                .isInstanceOf(NullPointerException.class)
                .hasMessage("value is marked non-null but is null");
    }

    @Test
    void optionalRuleRejectsRecordComponentsAndOrdinaryFields() {
        var rule = ArchitectureRules.noOptionalFields("com.jeeklee.archfixture");
        assertThat(evaluate(rule, com.jeeklee.archfixture.studio.domain.NullabilityFixtures.Wrapped.class)
                        .hasViolation())
                .isTrue();
        assertThat(evaluate(rule, com.jeeklee.archfixture.studio.domain.NullabilityFixtures.OptionalField.class)
                        .hasViolation())
                .isTrue();
        assertThat(evaluate(rule, com.jeeklee.archfixture.studio.domain.NullabilityFixtures.Declared.class)
                        .hasViolation())
                .isFalse();
        assertThat(evaluate(rule, com.jeeklee.archfixture.studio.application.dto.NullabilityDtos.Wrapped.class)
                        .hasViolation())
                .isTrue();
    }

    @Nested
    class BcSlicesRespectContextMap {

        @Test
        void flagsDependencyOutsideTheAllowList() {
            EvaluationResult result =
                    evaluate(RULES.bcSlicesRespectContextMap(), QueueReportsToAdmin.class, AdminReport.class);

            assertThat(result.hasViolation()).isTrue();
            assertThat(result.getFailureReport().toString()).contains("playback -> admin");
        }

        @Test
        void flagsSharedDependingOnABoundedContext() {
            EvaluationResult result =
                    evaluate(RULES.bcSlicesRespectContextMap(), SharedLeaksIntoStudio.class, StudioId.class);

            assertThat(result.hasViolation()).isTrue();
            assertThat(result.getFailureReport().toString()).contains("shared -> studio");
        }

        @Test
        void flagsBoundedContextDependingOnTheCompositionRoot() {
            EvaluationResult result =
                    evaluate(RULES.bcSlicesRespectContextMap(), StudioCallsWiring.class, FixtureWiring.class);

            assertThat(result.hasViolation()).isTrue();
            assertThat(result.getFailureReport().toString()).contains("studio -> api");
        }

        @Test
        void flagsBoundedContextDependingOnGeneratedProtocol() {
            EvaluationResult result =
                    evaluate(RULES.bcSlicesRespectContextMap(), StudioUsesProtocol.class, FixtureMessage.class);

            assertThat(result.hasViolation()).isTrue();
            assertThat(result.getFailureReport().toString()).contains("studio -> protocol");
        }

        @Test
        void flagsBoundedContextDependingOnRootPackage() {
            EvaluationResult result =
                    evaluate(RULES.bcSlicesRespectContextMap(), StudioUsesRoot.class, FixtureRootThing.class);

            assertThat(result.hasViolation()).isTrue();
            assertThat(result.getFailureReport().toString()).contains("studio -> (root)");
        }

        @Test
        void allowsListedDirectionAndShared() {
            EvaluationResult result = evaluate(
                    RULES.bcSlicesRespectContextMap(), QueueUsesStudio.class, StudioId.class, FixtureShared.class);

            assertThat(result.hasViolation()).isFalse();
        }

        @Test
        void ignoresTheCompositionRootAsDependencySource() {
            // A class outside the 8 BCs + shared (here: the fixture composition root) is not a slice.
            EvaluationResult result = evaluate(RULES.bcSlicesRespectContextMap(), FixtureWiring.class);

            assertThat(result.hasViolation()).isFalse();
        }
    }

    @Nested
    class SharedKernelIsIndependent {

        @Test
        void flagsSharedDependingOnABoundedContext() {
            assertFlags(SharedLeaksIntoStudio.class, "StudioId", StudioId.class);
        }

        @Test
        void flagsSharedDependingOnTheCompositionRoot() {
            assertFlags(SharedUsesWiring.class, "FixtureWiring", FixtureWiring.class);
        }

        @Test
        void flagsSharedDependingOnGeneratedProtocol() {
            assertFlags(SharedUsesProtocol.class, "FixtureMessage", FixtureMessage.class);
        }

        @Test
        void flagsSpringEvenTheStereotype() {
            assertFlags(SharedUsesSpring.class, "org.springframework.stereotype.Service");
        }

        @Test
        void flagsJpa() {
            assertFlags(SharedUsesJpa.class, "jakarta.persistence.Embeddable");
        }

        @Test
        void flagsJackson() {
            assertFlags(SharedUsesJackson.class, "com.fasterxml.jackson.annotation.JsonProperty");
        }

        @Test
        void allowsSharedTypesUsingEachOtherAndTheJdk() {
            assertThat(evaluate(RULES.sharedKernelIsIndependent(), FixtureShared.class, FixtureSharedError.class)
                            .hasViolation())
                    .isFalse();
        }

        @Test
        void ignoresBoundedContextsDependingOnShared() {
            assertThat(evaluate(RULES.sharedKernelIsIndependent(), QueueUsesStudio.class, FixtureShared.class)
                            .hasViolation())
                    .isFalse();
        }

        private void assertFlags(Class<?> fixture, String target, Class<?>... others) {
            Class<?>[] types = new Class<?>[others.length + 1];
            types[0] = fixture;
            System.arraycopy(others, 0, types, 1, others.length);
            EvaluationResult result = evaluate(RULES.sharedKernelIsIndependent(), types);

            assertThat(result.hasViolation()).isTrue();
            assertThat(result.getFailureReport().toString()).contains(target);
        }
    }

    @Nested
    class StorageIsInfrastructure {
        @Test
        void flagsApplicationDomainApiAndKernelCallers() {
            for (Class<?> caller : new Class<?>[] {
                com.jeeklee.loft.archfixture.studio.application.AppUsesStorage.class,
                com.jeeklee.loft.archfixture.studio.domain.DomainUsesStorage.class,
                com.jeeklee.loft.archfixture.studio.api.ApiUsesStorage.class,
                com.jeeklee.loft.archfixture.shared.KernelUsesStorage.class
            }) {
                assertThat(evaluate(
                                        RULES.storageIsInfrastructure(),
                                        caller,
                                        com.jeeklee.loft.archfixture.shared.setting.storage.FixtureStorage.class)
                                .hasViolation())
                        .isTrue();
            }
        }

        @Test
        void allowsInfrastructureCompositionRootAndSpringInStorage() {
            assertThat(evaluate(
                                    RULES.storageIsInfrastructure(),
                                    com.jeeklee.loft.archfixture.studio.infrastructure.InfraUsesStorage.class,
                                    com.jeeklee.loft.archfixture.api.FixtureWiresStorage.class,
                                    com.jeeklee.loft.archfixture.shared.setting.storage.FixtureStorage.class)
                            .hasViolation())
                    .isFalse();
            assertThat(evaluate(
                                    RULES.sharedKernelIsIndependent(),
                                    com.jeeklee.loft.archfixture.shared.setting.storage.FixtureStorage.class)
                            .hasViolation())
                    .isFalse();
        }

        @Test
        void flagsSecurityDependingOnABoundedContext() {
            var result = evaluate(
                    RULES.storageIsInfrastructure(),
                    com.jeeklee.loft.archfixture.shared.support.security.SecurityUsesIdentity.class,
                    StudioId.class);
            assertThat(result.hasViolation()).isTrue();
            assertThat(result.getFailureReport().toString()).contains("SecurityUsesIdentity");
        }

        @Test
        void securityChainBelongsToSupportRatherThanABoundedContext() {
            var result = evaluate(
                    RULES.storageIsInfrastructure(),
                    com.jeeklee.loft.archfixture.identity.api.security.BcOwnedChain.class);
            assertThat(result.hasViolation()).isTrue();
            assertThat(result.getFailureReport().toString()).contains("BcOwnedChain");
            assertThat(evaluate(
                                    RULES.storageIsInfrastructure(),
                                    com.jeeklee.loft.archfixture.shared.support.security.SharedOwnedChain.class)
                            .hasViolation())
                    .isFalse();
        }

        @Test
        void flagsStorageDependingOnABoundedContext() {
            assertThat(evaluate(
                                    RULES.storageIsInfrastructure(),
                                    com.jeeklee.loft.archfixture.shared.setting.storage.StorageUsesStudio.class,
                                    StudioId.class)
                            .hasViolation())
                    .isTrue();
        }

        @Test
        void kernelCannotDependOnStorage() {
            assertThat(evaluate(
                                    RULES.sharedKernelIsIndependent(),
                                    com.jeeklee.loft.archfixture.shared.KernelUsesStorage.class,
                                    com.jeeklee.loft.archfixture.shared.setting.storage.FixtureStorage.class)
                            .hasViolation())
                    .isTrue();
        }
    }

    @Test
    void realtimeIsIndependentButBcApiMayRegisterHandlers() {
        for (var rule : java.util.List.of(RULES.storageIsInfrastructure(), RULES.bcSlicesRespectContextMap())) {
            assertThat(evaluate(
                                    rule,
                                    com.jeeklee.loft.archfixture.shared.support.realtime.RealtimeUsesProtocol.class,
                                    FixtureMessage.class)
                            .hasViolation())
                    .isFalse();
        }
        assertThat(evaluate(
                                RULES.storageIsInfrastructure(),
                                com.jeeklee.loft.archfixture.shared.support.realtime.RealtimeUsesStudio.class,
                                StudioId.class)
                        .hasViolation())
                .isTrue();
        assertThat(evaluate(
                                RULES.storageIsInfrastructure(),
                                com.jeeklee.loft.archfixture.studio.api.ApiUsesRealtime.class,
                                com.jeeklee.loft.archfixture.shared.support.realtime.FixtureRealtime.class)
                        .hasViolation())
                .isFalse();
        assertThat(evaluate(
                                RULES.sharedKernelIsIndependent(),
                                com.jeeklee.loft.archfixture.shared.support.realtime.FixtureRealtime.class)
                        .hasViolation())
                .isFalse();
    }

    @Nested
    class DomainIsFrameworkFree {

        @Test
        void flagsJpaOnDomainClass() {
            assertThat(evaluate(RULES.domainIsFrameworkFree(), StudioEntity.class)
                            .hasViolation())
                    .isTrue();
        }

        @Test
        void flagsJacksonOnDomainClass() {
            assertThat(evaluate(RULES.domainIsFrameworkFree(), StudioJson.class).hasViolation())
                    .isTrue();
        }

        @Test
        void flagsSpringOnNonServiceDomainClass() {
            assertThat(evaluate(RULES.domainIsFrameworkFree(), StudioComponent.class)
                            .hasViolation())
                    .isTrue();
        }

        @Test
        void flagsServiceDomainClassUsingSpringBeyondTheStereotype() {
            EvaluationResult result = evaluate(RULES.domainIsFrameworkFree(), StudioPublishingPolicy.class);

            assertThat(result.hasViolation()).isTrue();
            assertThat(result.getFailureReport().toString()).contains("ApplicationEventPublisher");
        }

        @Test
        void allowsPlainDomainClassAndServiceDomainService() {
            assertThat(evaluate(RULES.domainIsFrameworkFree(), StudioId.class, StudioPolicy.class)
                            .hasViolation())
                    .isFalse();
        }
    }

    @Nested
    class EnumsPersistedAsString {

        @Test
        void flagsExplicitOrdinal() {
            assertFlagsEnumMember(StudioOrdinalRow.class, "StudioOrdinalRow.status");
        }

        @Test
        void flagsBareEnumeratedWhichDefaultsToOrdinal() {
            assertFlagsEnumMember(StudioDefaultRow.class, "StudioDefaultRow.status");
        }

        @Test
        void flagsOrdinalOnGetter() {
            assertFlagsEnumMember(StudioGetterRow.class, "StudioGetterRow.getStatus()");
        }

        @Test
        void flagsUnannotatedEnumFieldOfEntity() {
            assertFlagsEnumMember(StudioUnannotatedEntity.class, "StudioUnannotatedEntity.status");
        }

        @Test
        void flagsUnannotatedEnumFieldOfEmbeddable() {
            assertFlagsEnumMember(StudioUnannotatedEmbeddable.class, "StudioUnannotatedEmbeddable.lockState");
        }

        @Test
        void allowsString() {
            assertThat(evaluate(RULES.enumsPersistedAsString(), StudioRow.class).hasViolation())
                    .isFalse();
        }

        @Test
        void allowsStringAndNonPersistentEnumFieldsOfEntity() {
            assertThat(evaluate(RULES.enumsPersistedAsString(), StudioCompliantEntity.class)
                            .hasViolation())
                    .isFalse();
        }

        private void assertFlagsEnumMember(Class<?> fixture, String member) {
            EvaluationResult result = evaluate(RULES.enumsPersistedAsString(), fixture);

            assertThat(result.hasViolation()).isTrue();
            assertThat(result.getFailureReport().toString()).contains(member);
        }
    }

    @Nested
    class ApplicationDoesNotDependOnInfrastructure {

        @Test
        void flagsApplicationDependingOnInfrastructure() {
            assertThat(evaluate(
                                    RULES.applicationDoesNotDependOnInfrastructure(),
                                    QueueUsesInfrastructure.class,
                                    QueueRow.class)
                            .hasViolation())
                    .isTrue();
        }

        @Test
        void flagsApplicationDependingOnApi() {
            assertThat(evaluate(
                                    RULES.applicationDoesNotDependOnInfrastructure(),
                                    StudioCallsWiring.class,
                                    FixtureWiring.class)
                            .hasViolation())
                    .isTrue();
        }

        @Test
        void allowsApplicationDependingOnDomainAndShared() {
            assertThat(evaluate(
                                    RULES.applicationDoesNotDependOnInfrastructure(),
                                    QueueUsesStudio.class,
                                    StudioId.class,
                                    FixtureShared.class)
                            .hasViolation())
                    .isFalse();
        }
    }

    @Nested
    class TopLevelPackagesAreKnown {

        @Test
        void flagsUnknownTopLevelPackage() {
            EvaluationResult result = evaluate(RULES.topLevelPackagesAreKnown(), LobbyThing.class);

            assertThat(result.hasViolation()).isTrue();
            assertThat(result.getFailureReport().toString()).contains("'lobby'");
        }

        @Test
        void flagsClassDirectlyInTheRootPackage() {
            EvaluationResult result = evaluate(RULES.topLevelPackagesAreKnown(), FixtureRootThing.class);

            assertThat(result.hasViolation()).isTrue();
            assertThat(result.getFailureReport().toString()).contains("'(root)'");
        }

        @Test
        void allowsBoundedContextsSharedApiAndProtocol() {
            EvaluationResult result = evaluate(
                    RULES.topLevelPackagesAreKnown(),
                    StudioId.class,
                    QueueUsesStudio.class,
                    FixtureShared.class,
                    FixtureWiring.class,
                    FixtureMessage.class);

            assertThat(result.hasViolation()).isFalse();
        }
    }

    @Nested
    class CompositionRootUsesNoBcInternals {

        @Test
        void flagsAWorldGatewayRestoredInRunnableRealtime() {
            EvaluationResult result =
                    evaluate(RULES.compositionRootUsesNoBcInternals(), WorldGateway.class, AdminReport.class);
            assertThat(result.hasViolation()).isTrue();
            assertThat(result.getFailureReport().toString()).contains("WorldGateway");
        }

        @Test
        void flagsAWorldHostRestoredInRunnableRealtime() {
            EvaluationResult result = evaluate(
                    RULES.compositionRootUsesNoBcInternals(),
                    com.jeeklee.loft.archfixture.api.realtime.WorldRuntime.class,
                    AdminReport.class);
            assertThat(result.hasViolation()).isTrue();
            assertThat(result.getFailureReport().toString()).contains("WorldRuntime");
        }

        @Test
        void flagsAnIdentityAdapterRestoredInRunnableRealtime() {
            EvaluationResult result = evaluate(
                    RULES.compositionRootUsesNoBcInternals(),
                    com.jeeklee.loft.archfixture.api.realtime.RealtimeLoginCheck.class,
                    AdminReport.class);
            assertThat(result.hasViolation()).isTrue();
            assertThat(result.getFailureReport().toString()).contains("RealtimeLoginCheck");
        }

        @Test
        void flagsPlaybackRestoredInRunnable() {
            assertThat(evaluate(
                                    RULES.compositionRootUsesNoBcInternals(),
                                    com.jeeklee.loft.archfixture.api.realtime.PlaybackRequests.class,
                                    AdminReport.class)
                            .hasViolation())
                    .isTrue();
        }

        @Test
        void flagsReportContextWiringRestoredInRunnable() {
            assertThat(evaluate(
                                    RULES.compositionRootUsesNoBcInternals(),
                                    com.jeeklee.loft.archfixture.api.realtime.WorldAudienceBeans.class,
                                    AdminReport.class)
                            .hasViolation())
                    .isTrue();
        }

        @Test
        void flagsVoiceAccountRemovalRestoredInRunnable() {
            assertThat(evaluate(
                                    RULES.compositionRootUsesNoBcInternals(),
                                    com.jeeklee.loft.archfixture.api.realtime.VoiceAccountRemoval.class,
                                    AdminReport.class)
                            .hasViolation())
                    .isTrue();
        }

        @Test
        void flagsSocialPushRestoredInRunnable() {
            assertThat(evaluate(
                                    RULES.compositionRootUsesNoBcInternals(),
                                    com.jeeklee.loft.archfixture.api.realtime.WorldFriendNotifier.class,
                                    AdminReport.class)
                            .hasViolation())
                    .isTrue();
        }

        @Test
        void flagsNotificationPushRestoredInRunnable() {
            assertThat(evaluate(
                                    RULES.compositionRootUsesNoBcInternals(),
                                    com.jeeklee.loft.archfixture.api.realtime.WorldNotificationPusher.class,
                                    AdminReport.class)
                            .hasViolation())
                    .isTrue();
        }

        @Test
        void flagsStudioPushRestoredInRunnable() {
            assertThat(evaluate(
                                    RULES.compositionRootUsesNoBcInternals(),
                                    com.jeeklee.loft.archfixture.api.realtime.WorldAnnouncementPusher.class,
                                    AdminReport.class)
                            .hasViolation())
                    .isTrue();
        }

        @Test
        void flagsOtherCompositionRootCodeUsingApplicationTypes() {
            EvaluationResult result =
                    evaluate(RULES.compositionRootUsesNoBcInternals(), FixtureConfigUsesApp.class, AdminReport.class);

            assertThat(result.hasViolation()).isTrue();
            assertThat(result.getFailureReport().toString()).contains("FixtureConfigUsesApp");
        }
    }

    @org.junit.jupiter.params.ParameterizedTest
    @org.junit.jupiter.params.provider.CsvSource({
        "SampleJpaEntity, entity",
        "SampleJpaKey, entity",
        "SampleEntityMapper, mapper",
        "JpaSampleRepository, repository.jpa",
        "SampleRepositoryImpl, repository",
        "SampleDaoImpl, dao",
        "SampleConfig, config",
        "SampleProperties, config",
        "SampleListener, listener",
        "SampleTransactionalListener, listener",
        "SampleJob, scheduler"
    })
    void infrastructureLayoutRejectsWrongRolesAndAllowsCorrectOnes(String name, String role) throws Exception {
        String prefix = "com.jeeklee.archfixture.studio.infrastructure.";
        EvaluationResult bad =
                evaluate(PERSISTENCE_RULES.infrastructureLayout(), Class.forName(prefix + "wrong." + name));
        assertThat(bad.hasViolation()).isTrue();
        assertThat(bad.getFailureReport().toString()).contains("infrastructure." + role);
        assertThat(evaluate(PERSISTENCE_RULES.infrastructureLayout(), Class.forName(prefix + role + "." + name))
                        .hasViolation())
                .isFalse();
    }

    @Test
    void infrastructureLayoutRejectsLegacyFeaturePackages() {
        EvaluationResult result = evaluate(PERSISTENCE_RULES.infrastructureLayout(), QueueJpaRow.class);
        assertThat(result.hasViolation()).isTrue();
        assertThat(result.getFailureReport().toString()).contains("external.<target>");
    }

    @Nested
    class JpaConfigPerBoundedContext {

        @Test
        void allowsAConfigScanningExactlyItsOwnEntityAndRepositoryPackages() {
            EvaluationResult result = evaluate(
                    PERSISTENCE_RULES.jpaConfigPerBoundedContext(),
                    TrackJpaConfig.class,
                    TrackJpaEntity.class,
                    JpaTrackRepository.class);

            assertThat(result.hasViolation()).isFalse();
        }

        @Test
        void flagsAnEntityInABoundedContextWithoutConfig() {
            EvaluationResult result = evaluate(PERSISTENCE_RULES.jpaConfigPerBoundedContext(), WorldJpaEntity.class);

            assertThat(result.hasViolation()).isTrue();
            assertThat(result.getFailureReport().toString()).contains("WorldJpaConfig");
        }

        @Test
        void flagsARepositoryInABoundedContextWithoutConfig() {
            // JpaTrackRepository alone: its BC's config is not among the classes.
            EvaluationResult result =
                    evaluate(PERSISTENCE_RULES.jpaConfigPerBoundedContext(), JpaTrackRepository.class);

            assertThat(result.hasViolation()).isTrue();
            assertThat(result.getFailureReport().toString()).contains("TrackJpaConfig");
        }

        @Test
        void flagsAMisnamedConfig() {
            EvaluationResult result = evaluate(PERSISTENCE_RULES.jpaConfigPerBoundedContext(), VoiceJpaSetup.class);

            assertThat(result.hasViolation()).isTrue();
            assertThat(result.getFailureReport().toString()).contains("VoiceJpaConfig");
        }

        @Test
        void flagsTheOldPersistenceConfigName() {
            EvaluationResult result =
                    evaluate(PERSISTENCE_RULES.jpaConfigPerBoundedContext(), StudioPersistenceConfig.class);

            assertThat(result.hasViolation()).isTrue();
            assertThat(result.getFailureReport().toString()).contains("StudioJpaConfig");
        }

        @Test
        void flagsAConfigOutsideTheTechnicalPackage() {
            EvaluationResult result =
                    evaluate(PERSISTENCE_RULES.jpaConfigPerBoundedContext(), ModerationJpaConfig.class);

            assertThat(result.hasViolation()).isTrue();
            assertThat(result.getFailureReport().toString())
                    .contains("com.jeeklee.archfixture.moderation.infrastructure.config");
        }

        @Test
        void flagsAConfigScanningOutsideItsOwnTechnicalPackages() {
            EvaluationResult result = evaluate(
                    PERSISTENCE_RULES.jpaConfigPerBoundedContext(), AdminJpaConfig.class, TrackJpaEntity.class);

            assertThat(result.hasViolation()).isTrue();
            assertThat(result.getFailureReport().toString())
                    .contains("EntityScan scans com.jeeklee.archfixture.track.infrastructure.entity")
                    .contains("EnableJpaRepositories scans com.jeeklee.archfixture.admin.infrastructure");
        }

        @Test
        void flagsAConfigMissingConfigurationOrRepositories() {
            EvaluationResult result = evaluate(PERSISTENCE_RULES.jpaConfigPerBoundedContext(), PlaybackJpaConfig.class);

            assertThat(result.hasViolation()).isTrue();
            assertThat(result.getFailureReport().toString())
                    .contains("@Configuration")
                    .contains("@EnableJpaRepositories");
        }

        @Test
        void flagsAnEntityOutsideTheTechnicalPackage() {
            EvaluationResult result = evaluate(
                    PERSISTENCE_RULES.jpaConfigPerBoundedContext(), QueueJpaRow.class, PlaybackJpaConfig.class);

            assertThat(result.getFailureReport().toString())
                    .contains("QueueJpaRow")
                    .contains("com.jeeklee.archfixture.playback.infrastructure.entity");
        }
    }
}
