// Explicit exceptions and rule scope: docs/ARCHITECTURE_EXCEPTIONS.md (update together).
package com.jeeklee.loft.architecture;

import static com.tngtech.archunit.base.DescribedPredicate.not;
import static com.tngtech.archunit.core.domain.JavaClass.Predicates.resideInAPackage;
import static com.tngtech.archunit.core.domain.properties.CanBeAnnotated.Predicates.annotatedWith;
import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.classes;
import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.fields;
import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.members;
import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses;

import com.tngtech.archunit.base.DescribedPredicate;
import com.tngtech.archunit.core.domain.Dependency;
import com.tngtech.archunit.core.domain.JavaAnnotation;
import com.tngtech.archunit.core.domain.JavaClass;
import com.tngtech.archunit.core.domain.JavaEnumConstant;
import com.tngtech.archunit.core.domain.JavaField;
import com.tngtech.archunit.core.domain.JavaMember;
import com.tngtech.archunit.core.domain.JavaModifier;
import com.tngtech.archunit.core.domain.JavaParameterizedType;
import com.tngtech.archunit.core.domain.JavaType;
import com.tngtech.archunit.lang.ArchCondition;
import com.tngtech.archunit.lang.ArchRule;
import com.tngtech.archunit.lang.CompositeArchRule;
import com.tngtech.archunit.lang.ConditionEvents;
import com.tngtech.archunit.lang.SimpleConditionEvent;
import com.tngtech.archunit.library.dependencies.Slice;
import com.tngtech.archunit.library.dependencies.SliceAssignment;
import com.tngtech.archunit.library.dependencies.SliceIdentifier;
import com.tngtech.archunit.library.dependencies.SlicesRuleDefinition;
import java.beans.Introspector;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * Architecture rules for the server. {@link ArchitectureTest} checks them against production classes and
 * {@link ArchitectureRulesSelfTest} proves each one catches a violation.
 *
 * <p>Rules are built per package root ({@link #forRoot(String)}) so the self-test can run the very same rules
 * against fixtures under a different root.
 */
public final class ArchitectureRules {

    static final List<String> API_DOMAIN_FREE_CONTEXTS = List.of(
            "identity",
            "studio",
            "social",
            "notification",
            "moderation",
            "bulletin",
            "playback",
            "track",
            "voice",
            "world");

    static ArchRule apiDoesNotDependOnDomain(String root) {
        String[] packages = API_DOMAIN_FREE_CONTEXTS.stream()
                .map(bc -> root + "." + bc + ".api..")
                .toArray(String[]::new);
        return noClasses()
                .that()
                .resideInAnyPackage(packages)
                .should()
                .dependOnClassesThat()
                .resideInAnyPackage("..domain..")
                .allowEmptyShould(true);
    }

    public static final String ROOT_PACKAGE = "com.jeeklee.loft";

    /**
     * The shared kernel ({@code shared-kernel} module): every BC may depend on it, it depends on no BC, no
     * non-BC package and no framework.
     */
    static final String SHARED = "shared";

    /** Framework packages the shared kernel must not touch (its module is JDK + Lombok + JSpecify only). */
    private static final String[] SHARED_KERNEL_FORBIDDEN_FRAMEWORKS = {
        "org.springframework..", "jakarta..", "javax.persistence..", "com.fasterxml.jackson.."
    };

    private static final String ENUMERATED = "jakarta.persistence.Enumerated";
    private static final String TRANSIENT = "jakarta.persistence.Transient";
    private static final String ENTITY = "jakarta.persistence.Entity";
    private static final String EMBEDDABLE = "jakarta.persistence.Embeddable";
    private static final String MAPPED_SUPERCLASS = "jakarta.persistence.MappedSuperclass";
    private static final String CONFIGURATION = "org.springframework.context.annotation.Configuration";
    private static final String ENTITY_SCAN = "org.springframework.boot.autoconfigure.domain.EntityScan";
    private static final String ENABLE_JPA_REPOSITORIES =
            "org.springframework.data.jpa.repository.config.EnableJpaRepositories";
    private static final String SPRING_DATA_REPOSITORY = "org.springframework.data.repository.Repository";
    private static final DescribedPredicate<JavaClass> ENUM_TYPE =
            DescribedPredicate.describe("an enum", JavaClass::isEnum);

    /**
     * Top-level packages under the root that are not BCs. From CONTEXT_MAP "BC 가 아닌 최상위 패키지": the
     * {@code api} composition root and the generated {@code protocol} code.
     */
    static final Set<String> NON_BC_TOP_LEVEL_PACKAGES = Set.of("api", "protocol");

    /**
     * BC allow-list. Copied verbatim from the "허용 의존 방향" table in {@code docs/CONTEXT_MAP.md}, which is the
     * single source of truth — change that table first, then this map, in the same PR. {@link ArchitectureTest}
     * fails if the two drift apart.
     *
     * <p>Only these 11 BCs and {@code shared} are slices. The non-BC top-level packages ({@code api} composition
     * root, generated {@code protocol}) are outside slicing — see CONTEXT_MAP "BC 가 아닌 최상위 패키지".
     */
    static final Map<String, Set<String>> ALLOWED_BC_DEPENDENCIES = Map.ofEntries(
            Map.entry("admin", Set.of("studio", "identity", "playback")),
            Map.entry("studio", Set.of("identity", "social", "world")),
            Map.entry("playback", Set.of("studio", "track", "identity", "world")),
            Map.entry("voice", Set.of("world", "studio")),
            Map.entry("moderation", Set.of("identity", "studio", "world")),
            Map.entry("world", Set.of("identity", "studio", "social")),
            Map.entry("bulletin", Set.of("identity")),
            Map.entry("track", Set.of("playback", "identity")),
            Map.entry("notification", Set.of("identity", "studio", "social", "playback", "world")),
            Map.entry("social", Set.of("identity", "studio", "moderation", "world")),
            Map.entry("identity", Set.of()));

    private static final RuleSet PRODUCTION = forRoot(ROOT_PACKAGE);

    public static final ArchRule NO_AUTOWIRED = noAutowired(ROOT_PACKAGE);
    public static final ArchRule APPLICATION_BEANS_ARE_SERVICES = applicationBeansAreServices(ROOT_PACKAGE);
    public static final ArchRule BEANS_USE_LOMBOK_CONSTRUCTORS = beansUseLombokConstructors(ROOT_PACKAGE);
    public static final ArchRule INJECTED_FIELDS_NAME_THEIR_TYPES = injectedFieldsNameTheirTypes(ROOT_PACKAGE);

    public static final ArchRule PACKAGES_ARE_NULL_MARKED = packagesAreNullMarked(ROOT_PACKAGE);

    static ArchRule packagesAreNullMarked(String root) {
        return classes()
                .that()
                .resideInAPackage(root + "..")
                .and()
                .resideOutsideOfPackage(root + ".protocol..")
                .should(new ArchCondition<JavaClass>("have a package-info annotated @NullMarked (ADR-0050)") {
                    private final Set<String> marked = new java.util.HashSet<>();
                    private final Set<String> checked = new java.util.HashSet<>();

                    @Override
                    public void init(Collection<JavaClass> all) {
                        marked.clear();
                        checked.clear();
                        all.stream()
                                .filter(c -> c.getSimpleName().equals("package-info"))
                                .filter(c -> c.isAnnotatedWith("org.jspecify.annotations.NullMarked"))
                                .map(JavaClass::getPackageName)
                                .forEach(marked::add);
                    }

                    @Override
                    public void check(JavaClass type, ConditionEvents events) {
                        String pkg = type.getPackageName();
                        if (!checked.add(pkg)) return;
                        events.add(new SimpleConditionEvent(
                                type,
                                marked.contains(pkg),
                                pkg + " must declare @NullMarked in its own package-info.java"));
                    }
                })
                .allowEmptyShould(true);
    }

    static ArchRule injectedFieldsNameTheirTypes(String root) {
        return classes()
                .that()
                .resideInAPackage(root + "..")
                .should(
                        new ArchCondition<JavaClass>(
                                "name constructor-injected bean fields after their types (ADR-0046)") {
                            private final Set<JavaClass> products = new java.util.HashSet<>();

                            @Override
                            public void init(Collection<JavaClass> all) {
                                products.clear();
                                all.stream()
                                        .flatMap(c -> c.getMethods().stream())
                                        .filter(m -> m.isAnnotatedWith("org.springframework.context.annotation.Bean"))
                                        .map(m -> m.getRawReturnType())
                                        .filter(c -> !c.getConstructors().isEmpty()
                                                && c.getConstructors().stream()
                                                        .allMatch(k -> k.isAnnotatedWith("lombok.Generated")))
                                        .forEach(products::add);
                            }

                            @Override
                            public void check(JavaClass type, ConditionEvents events) {
                                if (!type.isAnnotatedWith("org.springframework.stereotype.Component")
                                        && !type.isMetaAnnotatedWith("org.springframework.stereotype.Component")
                                        && !products.contains(type)) return;
                                for (JavaField field : type.getFields()) {
                                    if (!ConstructorInjectedFields.includes(field)) continue;
                                    String raw = field.getRawType().getName();
                                    if (raw.equals("java.util.Optional")) {
                                        events.add(SimpleConditionEvent.violated(
                                                field, field.getFullName() + " must not store Optional (ADR-0044)"));
                                        continue;
                                    }
                                    if (valueField(field)) continue;
                                    String expected = dependencyName(field.getType());
                                    long same = type.getFields().stream()
                                            .filter(ConstructorInjectedFields::includes)
                                            .filter(f -> f.getRawType().equals(field.getRawType()))
                                            .filter(f ->
                                                    dependencyName(f.getType()).equals(expected))
                                            .count();
                                    boolean valid = field.getName().equals(expected);
                                    if (same > 1) {
                                        String qualifier = field.tryGetAnnotationOfType(
                                                        "org.springframework.beans.factory.annotation.Qualifier")
                                                .map(a -> a.get("value")
                                                        .map(Object::toString)
                                                        .orElse(""))
                                                .orElse("");
                                        String name = field.getName();
                                        valid = name.equals(qualifier)
                                                || (name.length() > expected.length()
                                                        && name.endsWith(Character.toUpperCase(expected.charAt(0))
                                                                + expected.substring(1)));
                                    }
                                    events.add(new SimpleConditionEvent(
                                            field,
                                            valid,
                                            field.getFullName() + " must be named " + expected
                                                    + (same > 1
                                                            ? " with a descriptive prefix, or its @Qualifier bean name"
                                                            : "")));
                                }
                            }
                        })
                .allowEmptyShould(true);
    }

    private static boolean valueField(JavaField field) {
        return field.isAnnotatedWith("org.springframework.beans.factory.annotation.Value")
                || field.getRawType().isPrimitive()
                || Set.of(
                                "java.lang.String",
                                "java.lang.Boolean",
                                "java.lang.Byte",
                                "java.lang.Short",
                                "java.lang.Integer",
                                "java.lang.Long",
                                "java.lang.Float",
                                "java.lang.Double",
                                "java.lang.Character",
                                "java.time.Duration",
                                "java.nio.file.Path")
                        .contains(field.getRawType().getName());
    }

    private static String dependencyName(JavaType type) {
        String raw = type.toErasure().getName();
        if (type instanceof JavaParameterizedType generic
                && generic.getActualTypeArguments().size() == 1) {
            String element = Introspector.decapitalize(
                    generic.getActualTypeArguments().getFirst().toErasure().getSimpleName());
            if (Set.of("java.util.List", "java.util.Set", "java.util.Collection")
                    .contains(raw)) {
                return element + (element.endsWith("s") ? "List" : "s");
            }
            if (raw.equals("org.springframework.beans.factory.ObjectProvider")) return element + "Provider";
        }
        return Introspector.decapitalize(type.toErasure().getSimpleName());
    }

    static ArchRule noAutowired(String root) {
        return noClasses()
                .that()
                .resideInAPackage(root + "..")
                .should()
                .dependOnClassesThat()
                .haveFullyQualifiedName("org.springframework.beans.factory.annotation.Autowired")
                .allowEmptyShould(true)
                .because("constructor injection uses Lombok, never @Autowired (ADR-0041)");
    }

    static ArchRule applicationBeansAreServices(String root) {
        return classes()
                .that()
                .resideInAPackage(root + ".*.application.service..")
                .should(new ArchCondition<JavaClass>("annotate application beans @Service (ADR-0041)") {
                    @Override
                    public void check(JavaClass type, ConditionEvents events) {
                        if (!applicationBean(type)) return;
                        events.add(new SimpleConditionEvent(
                                type,
                                type.isAnnotatedWith("org.springframework.stereotype.Service"),
                                type.getName() + " must use @Service"));
                    }
                })
                .allowEmptyShould(true);
    }

    static ArchRule beansUseLombokConstructors(String root) {
        return classes()
                .that()
                .resideInAPackage(root + "..")
                .should(
                        new ArchCondition<JavaClass>(
                                "declare at most one constructor, generated by Lombok when there are final instance fields (ADR-0041)") {
                            @Override
                            public void check(JavaClass type, ConditionEvents events) {
                                // @Bean products may be third-party objects; the stereotype owns the injection
                                // boundary.
                                if (!type.isAnnotatedWith("org.springframework.stereotype.Component")
                                        && !type.isMetaAnnotatedWith("org.springframework.stereotype.Component"))
                                    return;
                                boolean finals = type.getFields().stream()
                                        .anyMatch(f -> f.getModifiers().contains(JavaModifier.FINAL)
                                                && !f.getModifiers().contains(JavaModifier.STATIC));
                                boolean generated = type.getConstructors().stream()
                                        .allMatch(c -> c.isAnnotatedWith("lombok.Generated"));
                                boolean valid = type.getConstructors().size() <= 1 && (!finals || generated);
                                events.add(
                                        new SimpleConditionEvent(
                                                type,
                                                valid,
                                                type.getName()
                                                        + " must use @RequiredArgsConstructor without hand-written/test-seam constructors"));
                            }
                        })
                .allowEmptyShould(true);
    }

    /** BCs (and {@code shared}) depend only on what {@code docs/CONTEXT_MAP.md} allows. */
    public static final ArchRule BC_SLICES_RESPECT_CONTEXT_MAP = PRODUCTION.bcSlicesRespectContextMap();

    /** Domain model has no Spring (except {@code @Service} domain services), JPA or Jackson. */
    public static final ArchRule DOMAIN_IS_FRAMEWORK_FREE = PRODUCTION.domainIsFrameworkFree();

    /**
     * Enums are persisted as {@code EnumType.STRING}: every {@code @Enumerated} says STRING (the annotation's
     * default is ORDINAL), and every enum field of a JPA-managed class carries {@code @Enumerated} (an
     * unannotated enum attribute is also persisted as ORDINAL).
     */
    public static final ArchRule ENUMS_PERSISTED_AS_STRING = PRODUCTION.enumsPersistedAsString();

    /** Application layer does not reach into infrastructure adapters or the api layer. */
    public static final ArchRule APPLICATION_DOES_NOT_DEPEND_ON_INFRASTRUCTURE =
            PRODUCTION.applicationDoesNotDependOnInfrastructure();

    /** Every class under the root is in one of the 12 BCs, {@code shared}, {@code api} or {@code protocol}. */
    public static final ArchRule TOP_LEVEL_PACKAGES_ARE_KNOWN = PRODUCTION.topLevelPackagesAreKnown();

    /**
     * The shared kernel depends only on itself and the JDK: no BC, no {@code api}/{@code protocol} or other
     * top-level package, no Spring, Jakarta or Jackson.
     */
    public static final ArchRule SHARED_KERNEL_IS_INDEPENDENT = PRODUCTION.sharedKernelIsIndependent();

    /** Each BC with JPA code registers it in its own {@code <Bc>JpaConfig} (M1 review m14, ADR-0011 naming). */
    public static final ArchRule JPA_CONFIG_PER_BC = PRODUCTION.jpaConfigPerBoundedContext();

    /**
     * runnable:server may depend on {@code <bc>-app} (Gradle) only for the realtime adapter: composition-root code
     * outside {@code api.realtime} uses a BC through its {@code <bc>.api} types only, never its application, domain
     * or infrastructure (ADR-0011, CONTEXT_MAP "BC 가 아닌 최상위 패키지").
     */
    public static final ArchRule COMPOSITION_ROOT_USES_BC_INTERNALS_ONLY_IN_REALTIME =
            PRODUCTION.compositionRootUsesBcInternalsOnlyInRealtime();

    /** Shared storage is independent of BCs and usable only by infrastructure and the composition root. */
    public static final ArchRule STORAGE_IS_INFRASTRUCTURE = PRODUCTION.storageIsInfrastructure();

    /** Technical roles, rather than features or counterpart BCs, determine infra packages (ADR-0037). */
    public static final ArchRule INFRASTRUCTURE_LAYOUT = PRODUCTION.infrastructureLayout();

    /** JDBC collection adapters are replaced by QueryDSL/JPA in BC modules (ADR-0037). */
    public static final ArchRule NO_CONTEXT_JDBC = noContextJdbc(ROOT_PACKAGE);

    /** QueryDSL is an implementation detail of infrastructure, never a port or domain type. */
    public static final ArchRule QUERYDSL_ONLY_IN_INFRASTRUCTURE = querydslOnlyInInfrastructure(ROOT_PACKAGE);

    static ArchRule noContextJdbc(String root) {
        return noClasses()
                .that()
                .resideInAPackage(root + ".*..")
                .and()
                .resideOutsideOfPackages(root + ".shared..", root + ".api..", root + ".protocol..")
                .should()
                .dependOnClassesThat()
                .haveNameMatching(
                        "org\\.springframework\\.jdbc\\..*(JdbcTemplate|JdbcClient|NamedParameterJdbcTemplate).*")
                .allowEmptyShould(true)
                .because("BC persistence uses QueryDSL/JPA in ..infrastructure.. (ADR-0037)");
    }

    static ArchRule querydslOnlyInInfrastructure(String root) {
        return noClasses()
                .that()
                .resideInAPackage(root + "..")
                .and()
                .resideOutsideOfPackage(root + ".*.infrastructure..")
                .should()
                .dependOnClassesThat()
                .resideInAnyPackage("com.querydsl..", "io.github.openfeign.querydsl..")
                .allowEmptyShould(true)
                .because("QueryDSL types belong only in ..infrastructure.. (ADR-0037)");
    }

    // ADR-0045: self-contained API layout rules; feature exceptions are intentionally exact.
    public static final ArchRule API_LAYOUT = apiLayout(ROOT_PACKAGE);

    static ArchRule apiLayout(String root) {
        return classes()
                .that()
                .resideInAPackage(root + ".*.api..")
                .should(new ArchCondition<JavaClass>("use API role packages (ADR-0045)") {
                    @Override
                    public void check(JavaClass type, ConditionEvents events) {
                        if (type.getSimpleName().equals("package-info")
                                || type.getEnclosingClass().isPresent()) return;
                        String relative = type.getPackageName().substring(root.length() + 1);
                        String bc = relative.substring(0, relative.indexOf('.'));
                        String role = relative.substring((bc + ".api").length());
                        String name = type.getSimpleName();
                        boolean feature = (bc.equals("identity")
                                        && Set.of(".security", ".auth", ".session", ".dev")
                                                .contains(role))
                                || (bc.equals("studio") && role.equals(".e2e"));
                        boolean valid = Set.of(
                                                ".api",
                                                ".controller",
                                                ".request",
                                                ".response",
                                                ".config",
                                                ".event",
                                                ".internal",
                                                ".realtime")
                                        .contains(role)
                                || feature;
                        if (name.endsWith("Api")) valid &= type.isInterface() && role.equals(".api");
                        if (name.endsWith("Controller")
                                || type.isAnnotatedWith("org.springframework.web.bind.annotation.RestController")
                                || type.isMetaAnnotatedWith("org.springframework.web.bind.annotation.RestController"))
                            valid &= role.equals(".controller")
                                    || (bc.equals("identity") && role.equals(".dev"))
                                    || (bc.equals("studio") && role.equals(".e2e"));
                        if (name.endsWith("Request") || name.endsWith("Requests") || name.endsWith("Form"))
                            valid &= role.equals(".request")
                                    || (bc.equals("identity") && role.equals(".dev"))
                                    || (name.endsWith("Requests")
                                            && role.equals(".realtime")
                                            && type.isAssignableTo(
                                                    "com.jeeklee.loft.shared.support.realtime.RealtimeRouteRegistrar"));
                        if (name.endsWith("Response") || name.endsWith("Responses") || name.endsWith("View"))
                            valid &= role.equals(".response");
                        if (name.endsWith("ApiGroupConfig")
                                || type.isAnnotatedWith(
                                        "org.springframework.boot.context.properties.ConfigurationProperties"))
                            valid &= role.equals(".config");
                        if (type.isAnnotatedWith(CONFIGURATION) || type.isMetaAnnotatedWith(CONFIGURATION))
                            valid &= role.equals(".config") || (bc.equals("identity") && role.equals(".security"));
                        events.add(new SimpleConditionEvent(
                                type, valid, type.getName() + " must use its api role package (ADR-0045)"));
                    }
                })
                .allowEmptyShould(true);
    }

    /** Application roles follow ADR-0040; the world actor is an explicit exception. */
    public static final ArchRule APPLICATION_SERVICES_ARE_BEANS = applicationRole("service");

    public static final ArchRule APPLICATION_RECORDS_ARE_DTOS = applicationRole("record");
    public static final ArchRule APPLICATION_ENUMS_ARE_ENUMS = applicationRole("enum");
    public static final ArchRule APPLICATION_PORTS_ARE_INTERFACES = applicationRole("port");
    public static final ArchRule APPLICATION_EXCEPTIONS_HAVE_PACKAGE = applicationRole("exception");
    public static final ArchRule APPLICATION_LAYOUT = applicationRole("layout");

    private static boolean applicationBean(JavaClass type) {
        return type.isAnnotatedWith("org.springframework.stereotype.Component")
                || type.isMetaAnnotatedWith("org.springframework.stereotype.Component")
                || type.getDirectDependenciesToSelf().stream()
                        .flatMap(d -> d.getOriginClass().getMethods().stream())
                        .anyMatch(m -> m.isAnnotatedWith("org.springframework.context.annotation.Bean")
                                && m.getRawReturnType().equals(type));
    }

    private static ArchRule applicationRole(String rule) {
        return applicationRole(rule, ROOT_PACKAGE);
    }

    static ArchRule applicationRole(String rule, String root) {
        return classes()
                .that()
                .resideInAPackage(root + ".*.application..")
                .should(
                        new ArchCondition<JavaClass>(
                                "use application.dto, enums, exception and interface-only ports (ADR-0040: " + rule
                                        + ")") {
                            @Override
                            public void check(JavaClass type, ConditionEvents events) {
                                if (type.getSimpleName().equals("package-info")) return;
                                String pkg = type.getPackageName();
                                String role = pkg.substring(pkg.indexOf(".application") + ".application".length());
                                boolean nested = type.getEnclosingClass().isPresent();
                                String expected = null;
                                if (rule.equals("service")
                                        && !nested
                                        && role.equals(".service")
                                        && type.getModifiers().contains(JavaModifier.PUBLIC)
                                        && !applicationBean(type)
                                        // Explicit exception: playback-infra WorldStudioSigns constructs this helper.
                                        && !Set.of(
                                                        ROOT_PACKAGE
                                                                + ".playback.application.service.StudioSignDebouncer",
                                                        // ADR-0053: unregistered until J2 wires token adapters.
                                                        ROOT_PACKAGE + ".identity.application.service.TokenIssuance")
                                                .contains(type.getName())) {
                                    expected =
                                            "application.service Spring beans; data carriers belong in application.dto";
                                }
                                if (rule.equals("service")
                                        && !nested
                                        && !type.isInterface()
                                        && !role.equals(".service")
                                        && applicationBean(type))
                                    expected = "application.service (Spring beans live only in application.service)";
                                if (rule.equals("record")
                                        && type.isRecord()
                                        && !role.equals(".dto")
                                        && !role.equals(".event")
                                        && !nested)
                                    expected =
                                            "application.dto or application.event (nested types stay with their owner)";
                                if (rule.equals("enum") && type.isEnum() && !nested && !role.equals(".enums"))
                                    expected = "application.enums";
                                if (rule.equals("port")
                                        && !nested
                                        && Set.of(".port", ".repository", ".dao")
                                                .contains(role)
                                        && !type.isInterface())
                                    expected =
                                            "application.port/repository/dao interfaces; data in application.dto and exceptions in application.exception";
                                if (rule.equals("exception")
                                        && !nested
                                        && type.isAssignableTo(Exception.class)
                                        && !role.equals(".exception")) expected = "application.exception";
                                if (rule.equals("layout") && !nested) {
                                    if (role.equals(".actor")) {
                                        if (!pkg.equals(root + ".world.application.actor")
                                                || (type.getModifiers().contains(JavaModifier.PUBLIC)
                                                        && !type.getSimpleName().equals("WorldActor")))
                                            expected =
                                                    "world.application.actor with WorldActor as its only public type";
                                    } else if (role.isEmpty()) {
                                        expected =
                                                "application.dto/enums/exception/service or interface-only port/repository/dao";
                                    } else if (!Set.of(
                                                    ".service",
                                                    ".dto",
                                                    ".enums",
                                                    ".exception",
                                                    ".port",
                                                    ".repository",
                                                    ".dao",
                                                    ".event")
                                            .contains(role))
                                        expected = "application.dto/enums/exception/service/port/repository/dao/event";
                                }
                                if (expected != null)
                                    events.add(SimpleConditionEvent.violated(
                                            type, type.getName() + " should use " + expected));
                            }
                        })
                .allowEmptyShould(true);
    }

    private ArchitectureRules() {}

    /** Explicit runtime domain/DTO nullability; CLASS-retained Lombok annotations are read by ArchUnit. */
    public static final ArchRule RECORD_NULLABILITY_IS_EXPLICIT = recordNullabilityIsExplicit(ROOT_PACKAGE);

    public static final ArchRule NO_OPTIONAL_FIELDS = noOptionalFields(ROOT_PACKAGE);

    static ArchRule recordNullabilityIsExplicit(String root) {
        return classes()
                .that()
                .resideInAnyPackage(root + ".*.domain..", root + ".*.application.dto..")
                .should(
                        new ArchCondition<JavaClass>(
                                "declare @NonNull or @Nullable on every reference record component") {
                            @Override
                            public void check(JavaClass type, ConditionEvents events) {
                                if (!type.isRecord()) return;
                                for (var field : type.getFields()) {
                                    if (field.getModifiers().contains(JavaModifier.STATIC)
                                            || field.getRawType().isPrimitive()) continue;
                                    boolean nonNull = field.isAnnotatedWith("lombok.NonNull");
                                    boolean nullable = field.reflect()
                                            .getAnnotatedType()
                                            .isAnnotationPresent(org.jspecify.annotations.Nullable.class);
                                    events.add(new SimpleConditionEvent(
                                            field,
                                            nonNull != nullable,
                                            field.getFullName()
                                                    + " must declare exactly one of @NonNull or @Nullable"));
                                }
                            }
                        })
                .allowEmptyShould(true);
    }

    static ArchRule noOptionalFields(String root) {
        return fields().that()
                .areDeclaredInClassesThat()
                .resideInAnyPackage(root + ".*.domain..", root + ".*.application.dto..")
                .should(
                        new ArchCondition<com.tngtech.archunit.core.domain.JavaField>(
                                "use nullable values instead of Optional fields") {
                            @Override
                            public void check(
                                    com.tngtech.archunit.core.domain.JavaField field, ConditionEvents events) {
                                String name = field.getRawType().getName();
                                boolean optional = Set.of(
                                                "java.util.Optional",
                                                "java.util.OptionalInt",
                                                "java.util.OptionalLong",
                                                "java.util.OptionalDouble")
                                        .contains(name);
                                events.add(new SimpleConditionEvent(
                                        field,
                                        !optional,
                                        field.getFullName() + " must use @Nullable instead of Optional"));
                            }
                        })
                .allowEmptyShould(true);
    }

    public record RuleSet(
            ArchRule infrastructureLayout,
            ArchRule bcSlicesRespectContextMap,
            ArchRule sharedKernelIsIndependent,
            ArchRule storageIsInfrastructure,
            ArchRule domainIsFrameworkFree,
            ArchRule enumsPersistedAsString,
            ArchRule applicationDoesNotDependOnInfrastructure,
            ArchRule topLevelPackagesAreKnown,
            ArchRule jpaConfigPerBoundedContext,
            ArchRule compositionRootUsesBcInternalsOnlyInRealtime) {}

    public static RuleSet forRoot(String rootPackage) {
        return new RuleSet(
                infrastructureLayout(rootPackage),
                bcSlicesRespectContextMap(rootPackage),
                sharedKernelIsIndependent(rootPackage),
                storageIsInfrastructure(rootPackage),
                domainIsFrameworkFree(rootPackage),
                enumsPersistedAsString(rootPackage),
                applicationDoesNotDependOnInfrastructure(rootPackage),
                topLevelPackagesAreKnown(rootPackage),
                jpaConfigPerBoundedContext(rootPackage),
                compositionRootUsesBcInternalsOnlyInRealtime(rootPackage));
    }

    private static ArchRule infrastructureLayout(String root) {
        return classes()
                .that()
                .resideInAPackage(root + ".*.infrastructure..")
                .should(new ArchCondition<JavaClass>("use infrastructure packages by technical role (ADR-0037)") {
                    @Override
                    public void check(JavaClass type, ConditionEvents events) {
                        String pkg = type.getPackageName();
                        String role = pkg.substring(pkg.indexOf(".infrastructure") + ".infrastructure".length());
                        String name = type.getSimpleName();
                        if (name.equals("package-info")) {
                            return;
                        }
                        Set<String> allowed = Set.of(
                                "config",
                                "entity",
                                "mapper",
                                "repository",
                                "dao",
                                "external",
                                "listener",
                                "scheduler",
                                "runtime",
                                "lifecycle",
                                "metrics",
                                "exception");
                        String top = role.isEmpty() ? "" : role.substring(1).split("\\.")[0];
                        if (!allowed.contains(top) || role.equals(".external")) {
                            events.add(
                                    SimpleConditionEvent.violated(
                                            type,
                                            type.getName()
                                                    + " should reside in infrastructure.config, entity, mapper, repository, dao,"
                                                    + " external.<target>, listener, scheduler, runtime, lifecycle, metrics or exception"));
                        }
                        if (name.endsWith("JpaEntity") || name.endsWith("JpaKey")) {
                            requireRole(type, role, "entity", events);
                        }
                        if (name.endsWith("EntityMapper")) {
                            requireRole(type, role, "mapper", events);
                        }
                        if (name.startsWith("Jpa") && name.endsWith("Repository")) {
                            requireRole(type, role, "repository.jpa", events);
                        }
                        if (name.endsWith("RepositoryImpl")) {
                            requireRole(type, role, "repository", events);
                        }
                        if (name.endsWith("DaoImpl")) {
                            requireRole(type, role, "dao", events);
                        }
                        if (type.isAnnotatedWith(CONFIGURATION)
                                || type.isAnnotatedWith(
                                        "org.springframework.boot.context.properties.ConfigurationProperties")) {
                            requireRole(type, role, "config", events);
                        }
                        for (var method : type.getMethods()) {
                            if (method.isAnnotatedWith("org.springframework.context.event.EventListener")
                                    || method.isAnnotatedWith(
                                            "org.springframework.transaction.event.TransactionalEventListener")) {
                                requireRole(type, role, "listener", events);
                            }
                            if (method.isAnnotatedWith("org.springframework.scheduling.annotation.Scheduled")) {
                                requireRole(type, role, "scheduler", events);
                            }
                        }
                    }
                })
                .allowEmptyShould(true)
                .because("BC infrastructure uses technical roles; scheduler also holds scheduling adapters");
    }

    private static void requireRole(JavaClass type, String actual, String expected, ConditionEvents events) {
        if (!actual.equals("." + expected) && !actual.startsWith("." + expected + ".")) {
            events.add(SimpleConditionEvent.violated(
                    type, type.getName() + " should reside in ..infrastructure." + expected + ".."));
        }
    }

    static final Set<String> RUNNABLE_REALTIME_ADAPTERS = Set.of("VoiceAccountRemoval", "WorldAudienceBeans");

    private static ArchRule compositionRootUsesBcInternalsOnlyInRealtime(String root) {
        return noClasses()
                .that()
                .resideInAPackage(root + ".api..")
                .and(not(new DescribedPredicate<JavaClass>("remaining enumerated realtime adapters") {
                    @Override
                    public boolean test(JavaClass type) {
                        String prefix = root + ".api.realtime.";
                        return type.getName().startsWith(prefix)
                                && RUNNABLE_REALTIME_ADAPTERS.contains(type.getName()
                                        .substring(prefix.length())
                                        .split("\\$")[0]);
                    }
                }))
                .should()
                .dependOnClassesThat()
                .resideInAnyPackage(root + ".*.application..", root + ".*.domain..", root + ".*.infrastructure..")
                .allowEmptyShould(true)
                .because("only the realtime adapter uses BC application/domain types from runnable:server (ADR-0011)");
    }

    private static ArchRule bcSlicesRespectContextMap(String root) {
        return SlicesRuleDefinition.slices()
                .assignedFrom(new BoundedContextSlices(root))
                .should(respectContextMap(root))
                .allowEmptyShould(true)
                .because("BC dependencies must follow docs/CONTEXT_MAP.md");
    }

    private static ArchRule storageIsInfrastructure(String root) {
        String storage = root + ".shared.setting.storage..";
        ArchRule callers = noClasses()
                .that()
                .resideInAPackage(root + "..")
                .and()
                .resideOutsideOfPackages(
                        root + ".*.infrastructure..",
                        root + ".api..",
                        storage,
                        root + ".shared.setting.redis..",
                        root + ".shared.setting.database..",
                        root + ".shared.support.concurrency..",
                        root + ".shared.support.security..",
                        root + ".shared.support.event..",
                        root + ".shared.support.realtime..")
                .should()
                .dependOnClassesThat()
                .resideInAnyPackage(
                        storage,
                        root + ".shared.setting.redis..",
                        root + ".shared.setting.database..",
                        root + ".shared.support.concurrency..");
        ArchRule independent = noClasses()
                .that()
                .resideInAnyPackage(
                        storage,
                        root + ".shared.setting.redis..",
                        root + ".shared.setting.database..",
                        root + ".shared.support.concurrency..",
                        root + ".shared.support.security..",
                        root + ".shared.support.event..")
                .should()
                .dependOnClassesThat(resideInAPackage(root + "..").and(not(resideInAPackage(root + ".shared.."))));
        ArchRule realtimeIndependent = noClasses()
                .that()
                .resideInAPackage(root + ".shared.support.realtime..")
                .should()
                .dependOnClassesThat(resideInAPackage(root + "..")
                        .and(not(resideInAPackage(root + ".shared..")))
                        .and(not(resideInAPackage(root + ".protocol.."))));
        ArchRule redisCallers = noClasses()
                .that()
                .resideInAPackage(root + "..")
                .and()
                .resideOutsideOfPackages(
                        root + ".*.infrastructure..", root + ".api..", root + ".shared.setting.redis..")
                .should()
                .dependOnClassesThat()
                .resideInAPackage(root + ".shared.setting.redis..");
        var kernelOnly = resideInAPackage(root + ".shared..")
                .and(not(resideInAPackage(root + ".shared.setting..")))
                .and(not(resideInAPackage(root + ".shared.support..")));
        ArchRule redisIndependent = noClasses()
                .that()
                .resideInAPackage(root + ".shared.setting.redis..")
                .should()
                .dependOnClassesThat(resideInAPackage(root + "..")
                        .and(not(resideInAPackage(root + ".shared.setting.redis..")))
                        .and(not(kernelOnly)));
        ArchRule securityCallers = noClasses()
                .that()
                .resideInAPackage(root + "..")
                .and()
                .resideOutsideOfPackages(
                        root + ".*.api..",
                        root + ".api..",
                        root + ".shared.support.security..",
                        root + ".shared.support.realtime..")
                .should()
                .dependOnClassesThat()
                .resideInAPackage(root + ".shared.support.security..");
        ArchRule realtimeCallers = noClasses()
                .that()
                .resideInAPackage(root + "..")
                .and()
                .resideOutsideOfPackages(
                        root + ".*.api..",
                        root + ".*.infrastructure..",
                        root + ".api..",
                        root + ".shared.support.realtime..",
                        root + ".shared.support.security..")
                .should()
                .dependOnClassesThat()
                .resideInAPackage(root + ".shared.support.realtime..");
        ArchRule securityChainOwnership = noClasses()
                .that()
                .resideInAPackage(root + "..")
                .and()
                .resideOutsideOfPackages(root + ".shared.support.security..")
                .should()
                .dependOnClassesThat()
                .haveFullyQualifiedName("org.springframework.security.web.SecurityFilterChain");
        return CompositeArchRule.of(callers)
                .and(securityChainOwnership)
                .and(integrationEventBoundaries(root))
                .and(realtimeCallers)
                .and(realtimeIndependent)
                .and(securityCallers)
                .and(independent)
                .and(redisCallers)
                .and(redisIndependent)
                .allowEmptyShould(true)
                .because("shared storage is technical infrastructure, never a domain/application/API dependency");
    }

    static ArchRule integrationEventBoundaries(String root) {
        String event = root + ".shared.support.event..";
        var kernel = resideInAPackage(root + ".shared..")
                .and(not(resideInAPackage(root + ".shared.setting..")))
                .and(not(resideInAPackage(root + ".shared.support..")));
        return CompositeArchRule.of(noClasses()
                        .that()
                        .resideInAPackage(root + "..")
                        .and()
                        .resideOutsideOfPackages(
                                root + ".*.api..", root + ".*.infrastructure..", root + ".api..", event)
                        .should()
                        .dependOnClassesThat()
                        .resideInAPackage(event))
                .and(noClasses()
                        .that()
                        .resideInAPackage(event)
                        .should()
                        .dependOnClassesThat(resideInAPackage(root + "..")
                                .and(not(kernel))
                                .and(not(resideInAPackage(event)))
                                .and(not(resideInAPackage(root + ".shared.setting.database..")))))
                .allowEmptyShould(true);
    }

    private static ArchRule sharedKernelIsIndependent(String root) {
        String shared = root + "." + SHARED + "..";
        var kernel = resideInAPackage(shared)
                .and(not(resideInAPackage(root + ".shared.setting.storage..")))
                .and(not(resideInAPackage(root + ".shared.setting.redis..")))
                .and(not(resideInAPackage(root + ".shared.setting.database..")))
                .and(not(resideInAPackage(root + ".shared.support.concurrency..")))
                .and(not(resideInAPackage(root + ".shared.support.security..")))
                .and(not(resideInAPackage(root + ".shared.support.event..")))
                .and(not(resideInAPackage(root + ".shared.support.realtime..")));
        ArchRule noLoftOutsideShared = noClasses()
                .that()
                .resideInAPackage(shared)
                .and()
                .resideOutsideOfPackages(
                        root + ".shared.setting.storage..",
                        root + ".shared.setting.redis..",
                        root + ".shared.setting.database..",
                        root + ".shared.support.concurrency..",
                        root + ".shared.support.security..",
                        root + ".shared.support.event..",
                        root + ".shared.support.realtime..")
                .should()
                .dependOnClassesThat(resideInAPackage(root + "..").and(not(kernel)))
                .as("shared kernel classes should not depend on any BC, api, protocol or other package under " + root);
        ArchRule noFramework = noClasses()
                .that()
                .resideInAPackage(shared)
                .and()
                .resideOutsideOfPackages(
                        root + ".shared.setting.storage..",
                        root + ".shared.setting.redis..",
                        root + ".shared.setting.database..",
                        root + ".shared.support.concurrency..",
                        root + ".shared.support.security..",
                        root + ".shared.support.event..",
                        root + ".shared.support.realtime..")
                .should()
                .dependOnClassesThat()
                .resideInAnyPackage(SHARED_KERNEL_FORBIDDEN_FRAMEWORKS);
        return CompositeArchRule.of(noLoftOutsideShared)
                .and(noFramework)
                .allowEmptyShould(true)
                .because("the shared kernel holds cross-BC primitives only and depends on nothing but the JDK"
                        + " (ADR-0001)");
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
        // A @Service domain service may carry the stereotype, nothing else from Spring.
        ArchRule serviceOnlyStereotype = noClasses()
                .that()
                .resideInAPackage(domain)
                .and()
                .areAnnotatedWith("org.springframework.stereotype.Service")
                .should()
                .dependOnClassesThat(resideInAPackage("org.springframework..")
                        .and(not(resideInAPackage("org.springframework.stereotype.."))));
        ArchRule noJpaOrJackson = noClasses()
                .that()
                .resideInAPackage(domain)
                .should()
                .dependOnClassesThat()
                .resideInAnyPackage("jakarta.persistence..", "com.fasterxml.jackson..");
        return CompositeArchRule.of(noSpring)
                .and(serviceOnlyStereotype)
                .and(noJpaOrJackson)
                .allowEmptyShould(true)
                .because("the domain model is plain Java; JPA entities live in infrastructure (ADR-0001)");
    }

    private static ArchRule enumsPersistedAsString(String root) {
        ArchRule enumeratedSaysString = members()
                .that()
                .areDeclaredInClassesThat()
                .resideInAPackage(root + "..")
                .and()
                .areAnnotatedWith(ENUMERATED)
                .should(useEnumTypeString());
        // JPA persists an enum attribute without @Enumerated as ORDINAL, so persistent enum fields must say it.
        ArchRule persistentEnumFieldsAreAnnotated = fields().that()
                .areDeclaredInClassesThat(resideInAPackage(root + "..")
                        .and(annotatedWith(ENTITY).or(annotatedWith(EMBEDDABLE)).or(annotatedWith(MAPPED_SUPERCLASS))))
                .and()
                .haveRawType(ENUM_TYPE)
                .and()
                .doNotHaveModifier(JavaModifier.STATIC)
                .and()
                .doNotHaveModifier(JavaModifier.TRANSIENT)
                .and()
                .areNotAnnotatedWith(TRANSIENT)
                .should()
                .beAnnotatedWith(ENUMERATED);
        return CompositeArchRule.of(enumeratedSaysString)
                .and(persistentEnumFieldsAreAnnotated)
                .allowEmptyShould(true)
                .because("ORDINAL breaks silently when enum constants are reordered");
    }

    private static ArchRule topLevelPackagesAreKnown(String root) {
        return classes()
                .that()
                .resideInAPackage(root + "..")
                .should(new ArchCondition<JavaClass>("reside in a BC, shared, api or protocol (docs/CONTEXT_MAP.md)") {
                    @Override
                    public void check(JavaClass javaClass, ConditionEvents events) {
                        String topLevel = topLevelPackage(root, javaClass).orElse("(root)");
                        boolean known = isSlice(topLevel) || NON_BC_TOP_LEVEL_PACKAGES.contains(topLevel);
                        events.add(new SimpleConditionEvent(
                                javaClass,
                                known,
                                javaClass.getName() + " is in unknown top-level package '" + topLevel
                                        + "'; add it to docs/CONTEXT_MAP.md first"));
                    }
                })
                .allowEmptyShould(true)
                .because("a top-level package outside CONTEXT_MAP escapes BC slicing");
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

    /**
     * The per-BC persistence convention ({@code IdentityJpaConfig} in identity-infra is the reference). Boot's default scan
     * starts at {@code com.jeeklee.loft.api} and finds no persistence code, so every BC with JPA entities or Spring
     * Data repositories must
     *
     * <ul>
     *   <li>keep entities under {@code <root>.<bc>.infrastructure.entity} and repositories under
     *       {@code <root>.<bc>.infrastructure.repository.jpa};
     *   <li>declare in {@code infrastructure.config} a {@code <Bc>JpaConfig} with {@code @Configuration}, {@code @EntityScan}
     *       and {@code @EnableJpaRepositories}, scanning their respective packages and nothing else (no other BC's tables,
     *       no half-scanned BC).
     * </ul>
     *
     * Any class with {@code @EntityScan}/{@code @EnableJpaRepositories}, or named {@code *JpaConfig} (or the pre-ADR-0011 {@code *PersistenceConfig}), is held
     * to the second point.
     */
    private static ArchRule jpaConfigPerBoundedContext(String root) {
        return classes()
                .that()
                .resideInAPackage(root + "..")
                .should(new JpaConfigConvention(root))
                .allowEmptyShould(true)
                .because("a BC's JPA code is only found through its own JpaConfig (M1 review m14)");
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
                    // ADR-0043/0052: only the envelope transport may use the generated wire contract.
                    if (from.equals(SHARED)
                            && to.orElse("").equals("protocol")
                            && (dependency.getOriginClass().getPackageName() + ".")
                                    .startsWith(root + ".shared.support.realtime.")) continue;
                    if ((from.equals("playback")
                                    || from.equals("social")
                                    || from.equals("studio")
                                    || from.equals("notification"))
                            && to.orElse("").equals("protocol")
                            && (dependency.getOriginClass().getPackageName().equals(root + ".playback.api.realtime")
                                    || dependency
                                            .getOriginClass()
                                            .getPackageName()
                                            .equals(root + ".social.api.realtime")
                                    || dependency
                                            .getOriginClass()
                                            .getPackageName()
                                            .equals(root + ".studio.api.realtime")
                                    || dependency
                                            .getOriginClass()
                                            .getPackageName()
                                            .equals(root + ".notification.api.realtime"))) continue;
                    if (from.equals("world")
                            && to.orElse("").equals("protocol")
                            && (dependency.getOriginClass().getPackageName().equals(root + ".world.api.realtime")
                                    || dependency
                                            .getOriginClass()
                                            .getPackageName()
                                            .equals(root + ".world.infrastructure.external.realtime"))) continue;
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

    // --- JPA config ---

    private static final class JpaConfigConvention extends ArchCondition<JavaClass> {
        private final String root;
        private Set<String> configuredBcs = Set.of();

        JpaConfigConvention(String root) {
            super("follow the per-BC JpaConfig convention");
            this.root = root;
        }

        @Override
        public void init(Collection<JavaClass> allObjectsToTest) {
            configuredBcs = allObjectsToTest.stream()
                    .flatMap(c -> boundedContextOf(c)
                            .filter(bc -> c.getPackageName().equals(configPackage(bc))
                                    && c.getSimpleName().equals(configName(bc)))
                            .stream())
                    .collect(Collectors.toUnmodifiableSet());
        }

        @Override
        public void check(JavaClass javaClass, ConditionEvents events) {
            if (isJpaConfigCandidate(javaClass)) {
                checkConfig(javaClass, events);
            }
            if (isJpaManaged(javaClass)) {
                checkJpaClass(javaClass, events);
            }
        }

        private void checkConfig(JavaClass config, ConditionEvents events) {
            Optional<String> bc = boundedContextOf(config);
            if (bc.isEmpty()) {
                events.add(SimpleConditionEvent.violated(
                        config, config.getName() + " configures persistence outside a bounded context"));
                return;
            }
            String expectedPackage = configPackage(bc.get());
            String expectedName = configName(bc.get());
            if (!config.getPackageName().equals(expectedPackage)
                    || !config.getSimpleName().equals(expectedName)) {
                events.add(SimpleConditionEvent.violated(
                        config, config.getName() + " should be " + expectedPackage + "." + expectedName));
            }
            for (String annotation : List.of(CONFIGURATION, ENTITY_SCAN, ENABLE_JPA_REPOSITORIES)) {
                if (!config.isAnnotatedWith(annotation)) {
                    events.add(SimpleConditionEvent.violated(
                            config,
                            config.getName() + " lacks @" + annotation.substring(annotation.lastIndexOf('.') + 1)));
                }
            }
            for (String annotation : List.of(ENTITY_SCAN, ENABLE_JPA_REPOSITORIES)) {
                if (config.isAnnotatedWith(annotation)) {
                    for (String scanned : scannedPackages(config, annotation)) {
                        String expectedScan = jpaPackage(bc.get(), annotation.equals(ENTITY_SCAN));
                        if (!scanned.equals(expectedScan)) {
                            events.add(SimpleConditionEvent.violated(
                                    config,
                                    config.getName() + ": @" + annotation.substring(annotation.lastIndexOf('.') + 1)
                                            + " scans " + scanned + "; it should scan exactly " + expectedScan));
                        }
                    }
                }
            }
        }

        private void checkJpaClass(JavaClass jpaClass, ConditionEvents events) {
            Optional<String> bc = boundedContextOf(jpaClass);
            if (bc.isEmpty()) {
                events.add(SimpleConditionEvent.violated(
                        jpaClass, jpaClass.getName() + " is JPA code outside a bounded context"));
                return;
            }
            String expectedPackage = jpaPackage(bc.get(), !jpaClass.isInterface());
            String pkg = jpaClass.getPackageName();
            if (!pkg.equals(expectedPackage) && !pkg.startsWith(expectedPackage + ".")) {
                events.add(SimpleConditionEvent.violated(
                        jpaClass, jpaClass.getName() + " should reside in " + expectedPackage + ".."));
            }
            if (!configuredBcs.contains(bc.get())) {
                events.add(SimpleConditionEvent.violated(
                        jpaClass,
                        jpaClass.getName() + " has no " + configPackage(bc.get()) + "." + configName(bc.get())
                                + " registering it"));
            }
        }

        private Optional<String> boundedContextOf(JavaClass javaClass) {
            return topLevelPackage(root, javaClass).filter(ALLOWED_BC_DEPENDENCIES::containsKey);
        }

        private String configPackage(String bc) {
            return root + "." + bc + ".infrastructure.config";
        }

        private String jpaPackage(String bc, boolean entity) {
            return root + "." + bc + ".infrastructure." + (entity ? "entity" : "repository.jpa");
        }

        private static String configName(String bc) {
            return Character.toUpperCase(bc.charAt(0)) + bc.substring(1) + "JpaConfig";
        }

        private static boolean isJpaConfigCandidate(JavaClass javaClass) {
            return javaClass.isAnnotatedWith(ENTITY_SCAN)
                    || javaClass.isAnnotatedWith(ENABLE_JPA_REPOSITORIES)
                    || javaClass.getSimpleName().endsWith("JpaConfig")
                    || javaClass.getSimpleName().endsWith("PersistenceConfig");
        }

        private static boolean isJpaManaged(JavaClass javaClass) {
            return javaClass.isAnnotatedWith(ENTITY)
                    || javaClass.isAnnotatedWith(EMBEDDABLE)
                    || javaClass.isAnnotatedWith(MAPPED_SUPERCLASS)
                    || (javaClass.isInterface() && javaClass.isAssignableTo(SPRING_DATA_REPOSITORY));
        }

        /** {@code value}/{@code basePackages} plus the packages of {@code basePackageClasses}; none = own package. */
        private static List<String> scannedPackages(JavaClass config, String annotationType) {
            JavaAnnotation<JavaClass> annotation = config.getAnnotationOfType(annotationType);
            List<String> packages = new ArrayList<>();
            for (String attribute : List.of("value", "basePackages")) {
                annotation.get(attribute).ifPresent(v -> packages.addAll(Arrays.asList((String[]) v)));
            }
            annotation
                    .get("basePackageClasses")
                    .ifPresent(v -> Arrays.stream((JavaClass[]) v)
                            .map(JavaClass::getPackageName)
                            .forEach(packages::add));
            return packages.isEmpty() ? List.of(config.getPackageName()) : List.copyOf(new LinkedHashSet<>(packages));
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
