package dev.jeeklee.loft.architecture;

import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.members;
import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses;

import com.tngtech.archunit.core.domain.Dependency;
import com.tngtech.archunit.core.domain.JavaAnnotation;
import com.tngtech.archunit.core.domain.JavaClass;
import com.tngtech.archunit.core.domain.JavaEnumConstant;
import com.tngtech.archunit.core.domain.JavaMember;
import com.tngtech.archunit.lang.ArchCondition;
import com.tngtech.archunit.lang.ArchRule;
import com.tngtech.archunit.lang.CompositeArchRule;
import com.tngtech.archunit.lang.ConditionEvents;
import com.tngtech.archunit.lang.SimpleConditionEvent;
import com.tngtech.archunit.library.dependencies.Slice;
import com.tngtech.archunit.library.dependencies.SliceAssignment;
import com.tngtech.archunit.library.dependencies.SliceIdentifier;
import com.tngtech.archunit.library.dependencies.SlicesRuleDefinition;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

/**
 * Architecture rules for the server. {@link ArchitectureTest} checks them against production classes and
 * {@link ArchitectureRulesSelfTest} proves each one catches a violation.
 *
 * <p>Rules are built per package root ({@link #forRoot(String)}) so the self-test can run the very same rules
 * against fixtures under a different root.
 */
public final class ArchitectureRules {

    public static final String ROOT_PACKAGE = "dev.jeeklee.loft";

    /** The shared kernel: every BC may depend on it, it depends on no BC. */
    static final String SHARED = "shared";

    private static final String ENUMERATED = "jakarta.persistence.Enumerated";

    /**
     * BC allow-list. Copied verbatim from the "허용 의존 방향" table in {@code docs/CONTEXT_MAP.md}, which is the
     * single source of truth — change that table first, then this map, in the same PR. {@link ArchitectureTest}
     * fails if the two drift apart.
     *
     * <p>Only these 8 BCs and {@code shared} are slices. The non-BC top-level packages ({@code api} composition
     * root, generated {@code protocol}) are outside slicing — see CONTEXT_MAP "BC 가 아닌 최상위 패키지".
     */
    static final Map<String, Set<String>> ALLOWED_BC_DEPENDENCIES = Map.of(
            "admin", Set.of("studio", "identity", "playback"),
            "studio", Set.of("identity"),
            "playback", Set.of("studio", "media"),
            "voice", Set.of("world", "studio"),
            "moderation", Set.of("identity"),
            "world", Set.of("identity"),
            "media", Set.of("identity"),
            "identity", Set.of());

    private static final RuleSet PRODUCTION = forRoot(ROOT_PACKAGE);

    /** BCs (and {@code shared}) depend only on what {@code docs/CONTEXT_MAP.md} allows. */
    public static final ArchRule BC_SLICES_RESPECT_CONTEXT_MAP = PRODUCTION.bcSlicesRespectContextMap();

    /** Domain model has no Spring (except {@code @Service} domain services), JPA or Jackson. */
    public static final ArchRule DOMAIN_IS_FRAMEWORK_FREE = PRODUCTION.domainIsFrameworkFree();

    /** {@code @Enumerated} only with {@code EnumType.STRING} (the annotation's default is ORDINAL). */
    public static final ArchRule ENUMS_PERSISTED_AS_STRING = PRODUCTION.enumsPersistedAsString();

    /** Application layer does not reach into infrastructure adapters or the api layer. */
    public static final ArchRule APPLICATION_DOES_NOT_DEPEND_ON_INFRASTRUCTURE =
            PRODUCTION.applicationDoesNotDependOnInfrastructure();

    private ArchitectureRules() {}

    public record RuleSet(
            ArchRule bcSlicesRespectContextMap,
            ArchRule domainIsFrameworkFree,
            ArchRule enumsPersistedAsString,
            ArchRule applicationDoesNotDependOnInfrastructure) {}

    public static RuleSet forRoot(String rootPackage) {
        return new RuleSet(
                bcSlicesRespectContextMap(rootPackage),
                domainIsFrameworkFree(rootPackage),
                enumsPersistedAsString(rootPackage),
                applicationDoesNotDependOnInfrastructure(rootPackage));
    }

    private static ArchRule bcSlicesRespectContextMap(String root) {
        return SlicesRuleDefinition.slices()
                .assignedFrom(new BoundedContextSlices(root))
                .should(respectContextMap(root))
                .allowEmptyShould(true)
                .because("BC dependencies must follow docs/CONTEXT_MAP.md");
    }

    private static ArchRule domainIsFrameworkFree(String root) {
        String domain = root + "..domain..";
        ArchRule noSpring = noClasses()
                .that()
                .resideInAPackage(domain)
                .and()
                .areNotAnnotatedWith("org.springframework.stereotype.Service")
                .should()
                .dependOnClassesThat()
                .resideInAPackage("org.springframework..");
        ArchRule noJpaOrJackson = noClasses()
                .that()
                .resideInAPackage(domain)
                .should()
                .dependOnClassesThat()
                .resideInAnyPackage("jakarta.persistence..", "com.fasterxml.jackson..");
        return CompositeArchRule.of(noSpring)
                .and(noJpaOrJackson)
                .allowEmptyShould(true)
                .because("the domain model is plain Java; JPA entities live in infrastructure (ADR-0001)");
    }

    private static ArchRule enumsPersistedAsString(String root) {
        return members()
                .that()
                .areDeclaredInClassesThat()
                .resideInAPackage(root + "..")
                .and()
                .areAnnotatedWith(ENUMERATED)
                .should(useEnumTypeString())
                .allowEmptyShould(true)
                .because("ORDINAL breaks silently when enum constants are reordered");
    }

    private static ArchRule applicationDoesNotDependOnInfrastructure(String root) {
        return noClasses()
                .that()
                .resideInAPackage(root + "..application..")
                .should()
                .dependOnClassesThat()
                .resideInAnyPackage(root + "..infrastructure..", root + "..api..")
                .allowEmptyShould(true)
                .because("use cases talk to adapters through ports they own");
    }

    // --- BC slicing ---

    /** The BC (or {@code shared}) a class belongs to, or empty for non-BC packages (api, protocol, ...). */
    private static Optional<String> sliceOf(String root, JavaClass javaClass) {
        return topLevelPackage(root, javaClass).filter(ArchitectureRules::isSlice);
    }

    private static boolean isSlice(String topLevel) {
        return SHARED.equals(topLevel) || ALLOWED_BC_DEPENDENCIES.containsKey(topLevel);
    }

    /** First package segment below {@code root}, empty if the class is not under {@code root}. */
    private static Optional<String> topLevelPackage(String root, JavaClass javaClass) {
        String pkg = javaClass.getBaseComponentType().getPackageName();
        if (pkg.equals(root)) {
            return Optional.of("(root)");
        }
        if (!pkg.startsWith(root + ".")) {
            return Optional.empty();
        }
        String rest = pkg.substring(root.length() + 1);
        int dot = rest.indexOf('.');
        return Optional.of(dot < 0 ? rest : rest.substring(0, dot));
    }

    private static boolean isAllowed(String from, String to) {
        if (from.equals(to)) {
            return true;
        }
        if (SHARED.equals(to)) {
            return true;
        }
        return ALLOWED_BC_DEPENDENCIES.getOrDefault(from, Set.of()).contains(to);
    }

    private static ArchCondition<Slice> respectContextMap(String root) {
        return new ArchCondition<>("only depend on what docs/CONTEXT_MAP.md allows") {
            @Override
            public void check(Slice slice, ConditionEvents events) {
                String from = slice.getNamePart(1);
                for (Dependency dependency : slice.getDependenciesFromSelf()) {
                    // Anything under root counts: another BC, shared, or a non-BC package (api, protocol)
                    // which no BC may depend on.
                    Optional<String> to = topLevelPackage(root, dependency.getTargetClass());
                    if (to.isPresent() && !isAllowed(from, to.get())) {
                        events.add(SimpleConditionEvent.violated(
                                dependency,
                                from + " -> " + to.get() + " is not allowed by docs/CONTEXT_MAP.md: "
                                        + dependency.getDescription()));
                    }
                }
            }
        };
    }

    private static final class BoundedContextSlices implements SliceAssignment {
        private final String root;

        BoundedContextSlices(String root) {
            this.root = root;
        }

        @Override
        public SliceIdentifier getIdentifierOf(JavaClass javaClass) {
            return sliceOf(root, javaClass).map(SliceIdentifier::of).orElseGet(SliceIdentifier::ignore);
        }

        @Override
        public String getDescription() {
            return "bounded contexts and shared under " + root;
        }
    }

    // --- enum persistence ---

    private static ArchCondition<JavaMember> useEnumTypeString() {
        return new ArchCondition<>("use @Enumerated(EnumType.STRING)") {
            @Override
            public void check(JavaMember member, ConditionEvents events) {
                JavaAnnotation<? extends JavaMember> enumerated = member.getAnnotationOfType(ENUMERATED);
                // get() includes the annotation's default value (ORDINAL) when none is declared.
                Object value = enumerated.get("value").orElse(null);
                boolean isString = value instanceof JavaEnumConstant constant && "STRING".equals(constant.name());
                events.add(new SimpleConditionEvent(
                        member, isString, member.getFullName() + " uses @Enumerated(" + value + ")"));
            }
        };
    }
}
