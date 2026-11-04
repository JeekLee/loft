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

    /** Production classes only: test sources (including the self-test fixtures) are excluded. */
    private static final JavaClasses PRODUCTION_CLASSES = new ClassFileImporter()
            .withImportOption(ImportOption.Predefined.DO_NOT_INCLUDE_TESTS)
            .importPackages(ArchitectureRules.ROOT_PACKAGE);

    /** Gradle runs tests with the module directory (apps/server/loft-api) as working directory. */
    private static final Path CONTEXT_MAP = Path.of("../../../docs/CONTEXT_MAP.md");

    @Test
    void importsProductionClassesButNotTestFixtures() {
        // Every rule allows an empty "should", so an import that silently finds nothing would pass everything.
        assertThat(PRODUCTION_CLASSES.contain("dev.jeeklee.loft.api.LoftApplication"))
                .isTrue();
        assertThat(PRODUCTION_CLASSES.stream().map(JavaClass::getPackageName))
                .noneMatch(pkg -> pkg.startsWith("dev.jeeklee.loft.archfixture"));
    }

    @Test
    void bcSlicesRespectContextMap() {
        ArchitectureRules.BC_SLICES_RESPECT_CONTEXT_MAP.check(PRODUCTION_CLASSES);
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
    void allowListMatchesContextMap() throws IOException {
        assertThat(ArchitectureRules.ALLOWED_BC_DEPENDENCIES).isEqualTo(readContextMapAllowList());
    }

    /** Parses the "허용 의존 방향" table: rows like {@code | `admin` | `studio`, `identity` |}. */
    private static Map<String, Set<String>> readContextMapAllowList() throws IOException {
        List<String> lines = Files.readAllLines(CONTEXT_MAP, StandardCharsets.UTF_8);
        int start = lines.indexOf("## 허용 의존 방향");
        assertThat(start).as("'## 허용 의존 방향' section in %s", CONTEXT_MAP).isNotNegative();

        Pattern row = Pattern.compile("^\\|\\s*`([a-z]+)`\\s*\\|(.*)\\|\\s*$");
        Pattern bc = Pattern.compile("`([a-z]+)`");
        Map<String, Set<String>> allowList = new HashMap<>();
        for (String line : lines.subList(start + 1, lines.size())) {
            if (line.startsWith("## ")) {
                break;
            }
            Matcher matcher = row.matcher(line);
            if (matcher.matches()) {
                Matcher targets = bc.matcher(matcher.group(2));
                Set<String> allowed = targets.results().map(r -> r.group(1)).collect(Collectors.toSet());
                allowList.put(matcher.group(1), allowed);
            }
        }
        assertThat(allowList).as("BC rows parsed from %s", CONTEXT_MAP).isNotEmpty();
        return allowList;
    }
}
