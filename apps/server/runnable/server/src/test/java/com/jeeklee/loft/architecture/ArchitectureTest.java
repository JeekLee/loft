package com.jeeklee.loft.architecture;

import static org.assertj.core.api.Assertions.assertThat;

import com.tngtech.archunit.core.domain.JavaClass;
import com.tngtech.archunit.core.domain.JavaClasses;
import com.tngtech.archunit.core.importer.ClassFileImporter;
import com.tngtech.archunit.core.importer.ImportOption;
import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.FileVisitResult;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.SimpleFileVisitor;
import java.nio.file.attribute.BasicFileAttributes;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import org.junit.jupiter.api.Test;

/** Checks {@link ArchitectureRules} against all production classes of every server module. */
class ArchitectureTest {
    @Test
    void packagesAreNullMarked() {
        assertThat(PRODUCTION_CLASSES.contain("com.jeeklee.loft.api.package-info"))
                .isTrue();
        ArchitectureRules.PACKAGES_ARE_NULL_MARKED.check(PRODUCTION_CLASSES);
    }

    @Test
    void productionSourcePackagesAreNullMarked() throws IOException {
        Path repository = CONTEXT_MAP.getParent().getParent();
        Set<Path> packages = new TreeSet<>();
        Files.walkFileTree(repository, new SimpleFileVisitor<>() {
            @Override
            public FileVisitResult preVisitDirectory(Path directory, BasicFileAttributes attributes) {
                return Set.of("build", ".gradle", ".git", "node_modules")
                                .contains(directory.getFileName().toString())
                        ? FileVisitResult.SKIP_SUBTREE
                        : FileVisitResult.CONTINUE;
            }

            @Override
            public FileVisitResult visitFile(Path path, BasicFileAttributes attributes) {
                String name = path.toString().replace(File.separator, "/");
                if (name.endsWith(".java")
                        && name.contains("/src/main/java/com/jeeklee/loft/")
                        && !name.contains("/src/main/java/com/jeeklee/loft/protocol/")) packages.add(path.getParent());
                return FileVisitResult.CONTINUE;
            }
        });
        assertThat(packages)
                .as("production source packages, including package-info-only packages")
                .isNotEmpty();
        List<String> missing = new ArrayList<>();
        Pattern nullMarked = Pattern.compile("(?m)^\\s*@(?:org\\.jspecify\\.annotations\\.)?NullMarked\\b");
        for (Path directory : packages) {
            Path descriptor = directory.resolve("package-info.java");
            String source = Files.exists(descriptor) ? Files.readString(descriptor) : "";
            // Documentation mentioning the annotation must not satisfy the source contract.
            source = source.replaceAll("(?s)/\\*.*?\\*/|//[^\\r\\n]*", "");
            if (!nullMarked.matcher(source).find())
                missing.add(repository.relativize(descriptor).toString());
        }
        assertThat(missing)
                .as("production package-info.java files missing @NullMarked (ADR-0050)")
                .isEmpty();
    }

    @Test
    void apiDoesNotDependOnDomain() {
        ArchitectureRules.apiDoesNotDependOnDomain(ArchitectureRules.ROOT_PACKAGE)
                .check(PRODUCTION_CLASSES);
    }

    @Test
    void voiceIdentityExceptionIsOnlyTheLegacyDeletionEvent() {
        Set<String> edges = new TreeSet<>();
        for (var type : PRODUCTION_CLASSES) {
            if (!type.getPackageName().startsWith("com.jeeklee.loft.voice.")) continue;
            for (var dependency : type.getDirectDependenciesFromSelf()) {
                if (dependency.getTargetClass().getPackageName().startsWith("com.jeeklee.loft.identity.")) {
                    edges.add(type.getName() + " -> "
                            + dependency.getTargetClass().getName());
                }
            }
        }
        assertThat(edges)
                .containsExactly("com.jeeklee.loft.voice.api.event.VoiceAccountRemoval"
                        + " -> com.jeeklee.loft.identity.application.event.UserDeletedEvent");
    }

    // Keep package-info.class imports: runtime-visible @NullMarked is the package default (ADR-0050).
    // DO_NOT_INCLUDE_TESTS filters locations only; no package-info exclusion is applied.
    /** Production classes only: test sources, the self-test fixtures and java-test-fixtures source sets are excluded. */
    private static final JavaClasses PRODUCTION_CLASSES = new ClassFileImporter()
            .withImportOption(ImportOption.Predefined.DO_NOT_INCLUDE_TESTS)
            .withImportOption(
                    location -> !location.contains("/testFixtures/") && !location.contains("-test-fixtures.jar"))
            .importPackages(ArchitectureRules.ROOT_PACKAGE);

    /**
     * The build passes the absolute path as {@code loft.contextMap} (runnable/server/build.gradle.kts). Without it (e.g. an
     * IDE runner that bypasses Gradle) we walk up from the working directory to the repository's docs/.
     */
    private static final Path CONTEXT_MAP = locateContextMap();

    @Test
    void injectedFieldsNameTheirTypes() {
        ArchitectureRules.INJECTED_FIELDS_NAME_THEIR_TYPES.check(PRODUCTION_CLASSES);
    }

    @Test
    void recordsDeclareNullabilityAndDoNotStoreOptional() {
        ArchitectureRules.RECORD_NULLABILITY_IS_EXPLICIT.check(PRODUCTION_CLASSES);
        ArchitectureRules.NO_OPTIONAL_FIELDS.check(PRODUCTION_CLASSES);
    }

    @Test
    void beanStyleUsesConstructorInjection() {
        ArchitectureRules.NO_AUTOWIRED.check(PRODUCTION_CLASSES);
        ArchitectureRules.APPLICATION_BEANS_ARE_SERVICES.check(PRODUCTION_CLASSES);
        ArchitectureRules.BEANS_USE_LOMBOK_CONSTRUCTORS.check(PRODUCTION_CLASSES);
    }

    @Test
    void importsProductionClassesButNotTestFixtures() {
        // Every rule allows an empty "should", so an import that silently finds nothing would pass everything.
        assertThat(PRODUCTION_CLASSES.contain("com.jeeklee.loft.api.LoftApplication"))
                .isTrue();
        assertThat(PRODUCTION_CLASSES.stream().map(JavaClass::getPackageName))
                .noneMatch(pkg -> pkg.startsWith("com.jeeklee.loft.archfixture"));
        // Test fixtures of a <bc>-api module (java-test-fixtures, e.g. identity's in-memory repository) are not
        // production code either.
        assertThat(PRODUCTION_CLASSES.stream()
                        .filter(c -> c.getSource()
                                .map(source -> source.getUri().toString())
                                .orElse("")
                                .matches(".*(/testFixtures/|-test-fixtures\\.jar).*"))
                        .map(JavaClass::getName))
                .as("test fixture classes imported as production")
                .isEmpty();
    }

    @Test
    void applicationServicesAreBeans() {
        ArchitectureRules.APPLICATION_SERVICES_ARE_BEANS.check(PRODUCTION_CLASSES);
    }

    @Test
    void applicationRecordsAreDtos() {
        ArchitectureRules.APPLICATION_RECORDS_ARE_DTOS.check(PRODUCTION_CLASSES);
    }

    @Test
    void applicationEnumsAreEnums() {
        ArchitectureRules.APPLICATION_ENUMS_ARE_ENUMS.check(PRODUCTION_CLASSES);
    }

    @Test
    void applicationPortsAreInterfaces() {
        ArchitectureRules.APPLICATION_PORTS_ARE_INTERFACES.check(PRODUCTION_CLASSES);
    }

    @Test
    void applicationExceptionsHavePackage() {
        ArchitectureRules.APPLICATION_EXCEPTIONS_HAVE_PACKAGE.check(PRODUCTION_CLASSES);
    }

    @Test
    void apiLayout() {
        ArchitectureRules.API_LAYOUT.check(PRODUCTION_CLASSES);
    }

    @Test
    void applicationLayout() {
        ArchitectureRules.APPLICATION_LAYOUT.check(PRODUCTION_CLASSES);
    }

    @Test
    void bcSlicesRespectContextMap() {
        ArchitectureRules.BC_SLICES_RESPECT_CONTEXT_MAP.check(PRODUCTION_CLASSES);
    }

    @Test
    void sharedKernelIsIndependent() {
        ArchitectureRules.SHARED_KERNEL_IS_INDEPENDENT.check(PRODUCTION_CLASSES);
    }

    @Test
    void storageIsInfrastructure() {
        assertThat(PRODUCTION_CLASSES.contain("com.jeeklee.loft.shared.setting.storage.ObjectStore"))
                .isTrue();
        assertThat(PRODUCTION_CLASSES.contain("com.jeeklee.loft.shared.support.concurrency.PgAdvisoryLocks"))
                .isTrue();
        ArchitectureRules.STORAGE_IS_INFRASTRUCTURE.check(PRODUCTION_CLASSES);
    }

    @Test
    void importsTheSharedKernelModule() {
        // The shared kernel lives in its own module; make sure its classes are on the test classpath and imported,
        // otherwise SHARED_KERNEL_IS_INDEPENDENT would pass vacuously.
        assertThat(PRODUCTION_CLASSES.contain("com.jeeklee.loft.shared.exception.AbstractException"))
                .isTrue();
    }

    @Test
    void sharedPackageLivesInItsSharedModule() {
        // A com.jeeklee.loft.shared class compiled in a layer module would dodge the shared kernel's Gradle guard.
        assertThat(PRODUCTION_CLASSES.stream()
                        .filter(c -> c.getPackageName().startsWith(ArchitectureRules.ROOT_PACKAGE + ".shared"))
                        .filter(c -> !c.getSource()
                                .map(source -> source.getUri().toString())
                                .orElse("")
                                .contains(expectedModuleDirectory(c.getPackageName())))
                        .map(JavaClass::getName))
                .as("shared classes outside their kernel, setting or support module")
                .isEmpty();
    }

    @Test
    void everyClassLivesInTheModuleItsPackageNames() {
        // ADR-0011: <bc>.domain -> contexts/<bc>/<bc>-domain, application -> -app, api -> -api, infrastructure ->
        // -infra;
        // api.. -> runnable/server, protocol.. -> shared/protocol, shared.. -> shared/kernel. The Gradle module rules
        // (loft.module-boundaries) only hold if the code sits in the module its package claims.
        assertThat(PRODUCTION_CLASSES.stream()
                        .filter(c -> !c.getSource()
                                .map(source -> source.getUri().toString())
                                .orElse("")
                                .contains(expectedModuleDirectory(c.getPackageName())))
                        .map(c -> c.getName() + " (expected under "
                                + expectedModuleDirectory(c.getPackageName()) + ", found "
                                + c.getSource()
                                        .map(source -> source.getUri().toString())
                                        .orElse("?") + ")"))
                .as("classes outside the module their package names")
                .isEmpty();
    }

    @Test
    void expectedModuleDirectoryFollowsThePackage() {
        assertThat(expectedModuleDirectory("com.jeeklee.loft.identity.domain.model"))
                .isEqualTo("/contexts/identity/identity-domain/");
        assertThat(expectedModuleDirectory("com.jeeklee.loft.notification.application.port"))
                .isEqualTo("/contexts/notification/notification-app/");
        assertThat(expectedModuleDirectory("com.jeeklee.loft.world.application.port"))
                .isEqualTo("/contexts/world/world-app/");
        assertThat(expectedModuleDirectory("com.jeeklee.loft.identity.infrastructure.persistence"))
                .isEqualTo("/contexts/identity/identity-infra/");
        assertThat(expectedModuleDirectory("com.jeeklee.loft.identity.api.security"))
                .isEqualTo("/contexts/identity/identity-api/");
        assertThat(expectedModuleDirectory("com.jeeklee.loft.api.realtime")).isEqualTo("/runnable/server/");
        assertThat(expectedModuleDirectory("com.jeeklee.loft.protocol.v1")).isEqualTo("/shared/protocol/");
        assertThat(expectedModuleDirectory("com.jeeklee.loft.shared.exception")).isEqualTo("/shared/kernel/");
        assertThat(expectedModuleDirectory("com.jeeklee.loft.shared.setting.storage"))
                .isEqualTo("/shared/setting/storage/");
        assertThat(expectedModuleDirectory("com.jeeklee.loft.shared.setting.storage.config"))
                .isEqualTo("/shared/setting/storage/");
        assertThat(expectedModuleDirectory("com.jeeklee.loft.shared.setting.database"))
                .isEqualTo("/shared/setting/database/");
        assertThat(expectedModuleDirectory("com.jeeklee.loft.shared.support.concurrency"))
                .isEqualTo("/shared/support/concurrency/");
        assertThat(expectedModuleDirectory("com.jeeklee.loft.shared.support.realtime"))
                .isEqualTo("/shared/support/realtime/");
        assertThat(expectedModuleDirectory("com.jeeklee.loft.shared.support.realtime.connection"))
                .isEqualTo("/shared/support/realtime/");
        // A BC class outside the four layer packages belongs to no module.
        assertThat(expectedModuleDirectory("com.jeeklee.loft.identity")).isEqualTo("<no module>");
        assertThat(expectedModuleDirectory("com.jeeklee.loft.identity.util")).isEqualTo("<no module>");
    }

    private static String expectedModuleDirectory(String packageName) {
        String[] parts = packageName
                .substring(Math.min(packageName.length(), ArchitectureRules.ROOT_PACKAGE.length() + 1))
                .split("\\.");
        String top = parts[0];
        switch (top) {
            case "api":
                return "/runnable/server/";
            case "protocol":
                return "/shared/protocol/";
            case "shared":
                if (parts.length > 2 && parts[1].equals("setting") && parts[2].equals("redis"))
                    return "/shared/setting/redis/";
                if (parts.length > 2 && parts[1].equals("setting") && parts[2].equals("database"))
                    return "/shared/setting/database/";
                if (parts.length > 2 && parts[1].equals("setting") && parts[2].equals("storage"))
                    return "/shared/setting/storage/";
                if (parts.length > 2
                        && parts[1].equals("support")
                        && Set.of("concurrency", "security", "event", "realtime")
                                .contains(parts[2])) return "/shared/support/" + parts[2] + "/";
                return "/shared/kernel/";
            default:
                break;
        }
        String layer = parts.length > 1 ? parts[1] : "";
        String module = switch (layer) {
            case "domain" -> "domain";
            case "application" -> "app";
            case "api" -> "api";
            case "infrastructure" -> "infra";
            default -> "";
        };
        return module.isEmpty() ? "<no module>" : "/contexts/" + top + "/" + top + "-" + module + "/";
    }

    @Test
    void compositionRootUsesBcInternalsOnlyInRealtime() {
        org.assertj.core.api.Assertions.assertThat(PRODUCTION_CLASSES.stream()
                        .filter(type -> type.getPackageName().equals("com.jeeklee.loft.api.realtime"))
                        .filter(type -> !type.getName().contains("$")
                                && !type.getSimpleName().equals("package-info"))
                        .map(type -> type.getSimpleName())
                        .collect(java.util.stream.Collectors.toSet()))
                .isNotEmpty()
                .isEqualTo(ArchitectureRules.RUNNABLE_REALTIME_ADAPTERS);
        ArchitectureRules.COMPOSITION_ROOT_USES_BC_INTERNALS_ONLY_IN_REALTIME.check(PRODUCTION_CLASSES);
    }

    @Test
    void runnableCannotReachTheWorldExecutionHost() {
        com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses()
                .that()
                .resideInAPackage("com.jeeklee.loft.api..")
                .should()
                .dependOnClassesThat()
                .resideInAnyPackage(
                        "com.jeeklee.loft.world.infrastructure..",
                        "com.jeeklee.loft.world.application..",
                        "com.jeeklee.loft.world.domain..")
                .check(PRODUCTION_CLASSES);
        com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses()
                .that()
                .resideInAPackage("com.jeeklee.loft.api..")
                .should()
                .dependOnClassesThat()
                .haveFullyQualifiedName("com.jeeklee.loft.world.application.port.WorldExecution")
                .check(PRODUCTION_CLASSES);
    }

    @Test
    void infrastructureCallsOtherContextsOnlyThroughInternalApiContracts() {
        String root = "com.jeeklee.loft.";
        for (var type : PRODUCTION_CLASSES) {
            if (!type.getPackageName().contains(".infrastructure.")) continue;
            String from = type.getPackageName().substring(root.length()).split("\\.")[0];
            for (var dependency : type.getDirectDependenciesFromSelf()) {
                var target = dependency.getTargetClass();
                String pkg = target.getPackageName();
                if (!pkg.startsWith(root) || !pkg.contains(".api.")) continue;
                String to = pkg.substring(root.length()).split("\\.")[0];
                if (from.equals(to)) continue;
                assertThat(pkg).as(dependency.getDescription()).startsWith(root + to + ".api.internal");
                assertThat(target.isInterface() || target.isRecord() || target.isEnum())
                        .as(dependency.getDescription())
                        .isTrue();
            }
        }
    }

    @Test
    void internalWorldBoundariesExposeOnlyPrimitiveContracts() {
        for (Class<?> type : java.util.List.of(
                com.jeeklee.loft.world.api.internal.WorldAccess.class,
                com.jeeklee.loft.world.api.internal.WorldPlaybackAccess.class,
                com.jeeklee.loft.identity.api.internal.WorldProfiles.class,
                com.jeeklee.loft.social.api.internal.WorldSocial.class,
                com.jeeklee.loft.social.api.internal.NotificationSocial.class,
                com.jeeklee.loft.studio.api.internal.WorldStudios.class,
                com.jeeklee.loft.studio.api.internal.StudioGatherings.class,
                com.jeeklee.loft.studio.api.internal.StudioBanAccess.class)) {
            for (var method : type.getMethods())
                assertThat(method.toGenericString()).doesNotContain(".application.", ".domain.", ".infrastructure.");
            for (var nested : type.getDeclaredClasses())
                if (nested.isRecord())
                    for (var component : nested.getRecordComponents())
                        assertThat(component.getGenericType().getTypeName())
                                .doesNotContain(".application.", ".domain.", ".infrastructure.");
        }
    }

    @Test
    void worldFacadeAndItsRequestsExposeNoDomainOrActorTypes() {
        for (var method : com.jeeklee.loft.world.application.service.WorldFacade.class.getDeclaredMethods()) {
            if (!java.lang.reflect.Modifier.isPublic(method.getModifiers())) continue;
            assertThat(method.toGenericString()).doesNotContain(".domain.", ".actor.", ".infrastructure.");
        }
        for (var type : com.jeeklee.loft.world.application.dto.WorldInput.class.getDeclaredClasses()) {
            for (var component : type.getRecordComponents()) {
                assertThat(component.getGenericType().getTypeName())
                        .doesNotContain(".domain.", ".actor.", ".infrastructure.");
            }
        }
    }

    @Test
    void domainIsFrameworkFree() {
        ArchitectureRules.DOMAIN_IS_FRAMEWORK_FREE.check(PRODUCTION_CLASSES);
    }

    @Test
    void enumsPersistedAsString() {
        ArchitectureRules.ENUMS_PERSISTED_AS_STRING.check(PRODUCTION_CLASSES);
    }

    @Test
    void applicationDoesNotDependOnInfrastructure() {
        ArchitectureRules.APPLICATION_DOES_NOT_DEPEND_ON_INFRASTRUCTURE.check(PRODUCTION_CLASSES);
    }

    @Test
    void topLevelPackagesAreKnown() {
        ArchitectureRules.TOP_LEVEL_PACKAGES_ARE_KNOWN.check(PRODUCTION_CLASSES);
    }

    @Test
    void infrastructureLayout() {
        ArchitectureRules.INFRASTRUCTURE_LAYOUT.check(PRODUCTION_CLASSES);
    }

    @Test
    void jpaConfigPerBoundedContext() {
        ArchitectureRules.JPA_CONFIG_PER_BC.check(PRODUCTION_CLASSES);
    }

    @Test
    void importsTheIdentityJpaConfig() {
        // Lives in identity-infra (runtimeOnly for identity-api); without it JPA_CONFIG_PER_BC would flag
        // identity's entities, or pass vacuously if the infra classes were missing altogether.
        assertThat(PRODUCTION_CLASSES.contain("com.jeeklee.loft.identity.infrastructure.config.IdentityJpaConfig"))
                .isTrue();
    }

    @Test
    void allowListMatchesContextMap() throws IOException {
        assertThat(ArchitectureRules.ALLOWED_BC_DEPENDENCIES).isEqualTo(readContextMapAllowList());
    }

    /** Parses the "허용 의존 방향" table: rows like {@code | `admin` | `studio`, `identity` |}. */
    private static Map<String, Set<String>> readContextMapAllowList() throws IOException {
        List<String> lines = Files.readAllLines(CONTEXT_MAP, StandardCharsets.UTF_8);
        int start = lines.indexOf("## 허용 의존 방향");
        assertThat(start).as("'## 허용 의존 방향' section in %s", CONTEXT_MAP).isNotNegative();

        Pattern bc = Pattern.compile("`([a-z]+)`");
        Map<String, Set<String>> allowList = new HashMap<>();
        for (String line : lines.subList(start + 1, lines.size())) {
            if (line.startsWith("## ")) {
                break;
            }
            // Only the first two cells count, so a later column (e.g. a reason) cannot widen the allow-list.
            String[] cells = line.split("\\|", -1);
            if (!line.startsWith("|") || cells.length < 3) {
                continue;
            }
            Matcher source = bc.matcher(cells[1].trim());
            if (source.matches()) {
                Set<String> allowed =
                        bc.matcher(cells[2]).results().map(r -> r.group(1)).collect(Collectors.toSet());
                allowList.put(source.group(1), allowed);
            }
        }
        assertThat(allowList).as("BC rows parsed from %s", CONTEXT_MAP).isNotEmpty();
        return allowList;
    }

    private static Path locateContextMap() {
        String configured = System.getProperty("loft.contextMap");
        if (configured != null) {
            return Path.of(configured);
        }
        Path relative = Path.of("docs", "CONTEXT_MAP.md");
        for (Path dir = Path.of("").toAbsolutePath(); dir != null; dir = dir.getParent()) {
            if (Files.isRegularFile(dir.resolve(relative))) {
                return dir.resolve(relative);
            }
        }
        throw new IllegalStateException("docs/CONTEXT_MAP.md not found; set -Dloft.contextMap");
    }
}
