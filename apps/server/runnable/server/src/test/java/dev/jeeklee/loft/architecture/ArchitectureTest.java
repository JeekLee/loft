package dev.jeeklee.loft.architecture;

import static org.assertj.core.api.Assertions.assertThat;

import com.tngtech.archunit.core.domain.JavaClass;
import com.tngtech.archunit.core.domain.JavaClasses;
import com.tngtech.archunit.core.importer.ClassFileImporter;
import com.tngtech.archunit.core.importer.ImportOption;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import org.junit.jupiter.api.Test;

/** Checks {@link ArchitectureRules} against all production classes of every server module. */
class ArchitectureTest {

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
    void importsProductionClassesButNotTestFixtures() {
        // Every rule allows an empty "should", so an import that silently finds nothing would pass everything.
        assertThat(PRODUCTION_CLASSES.contain("dev.jeeklee.loft.api.LoftApplication"))
                .isTrue();
        assertThat(PRODUCTION_CLASSES.stream().map(JavaClass::getPackageName))
                .noneMatch(pkg -> pkg.startsWith("dev.jeeklee.loft.archfixture"));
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
    void bcSlicesRespectContextMap() {
        ArchitectureRules.BC_SLICES_RESPECT_CONTEXT_MAP.check(PRODUCTION_CLASSES);
    }

    @Test
    void sharedKernelIsIndependent() {
        ArchitectureRules.SHARED_KERNEL_IS_INDEPENDENT.check(PRODUCTION_CLASSES);
    }

    @Test
    void importsTheSharedKernelModule() {
        // The shared kernel lives in its own module; make sure its classes are on the test classpath and imported,
        // otherwise SHARED_KERNEL_IS_INDEPENDENT would pass vacuously.
        assertThat(PRODUCTION_CLASSES.contain("dev.jeeklee.loft.shared.exception.AbstractException"))
                .isTrue();
    }

    @Test
    void sharedPackageLivesOnlyInTheSharedKernelModule() {
        // A dev.jeeklee.loft.shared class compiled in a layer module would dodge the shared kernel's Gradle guard.
        assertThat(PRODUCTION_CLASSES.stream()
                        .filter(c -> c.getPackageName().startsWith(ArchitectureRules.ROOT_PACKAGE + ".shared"))
                        .filter(c -> !c.getSource()
                                .map(source -> source.getUri().toString())
                                .orElse("")
                                .contains("/shared-kernel/"))
                        .map(JavaClass::getName))
                .as("shared classes outside apps/server/shared-kernel")
                .isEmpty();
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
    void persistenceConfigPerBoundedContext() {
        ArchitectureRules.PERSISTENCE_CONFIG_PER_BC.check(PRODUCTION_CLASSES);
    }

    @Test
    void importsTheIdentityPersistenceConfig() {
        // Lives in identity-infra (runtimeOnly for identity-api); without it PERSISTENCE_CONFIG_PER_BC would flag
        // identity's entities, or pass vacuously if the infra classes were missing altogether.
        assertThat(PRODUCTION_CLASSES.contain(
                        "dev.jeeklee.loft.identity.infrastructure.persistence.IdentityPersistenceConfig"))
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
