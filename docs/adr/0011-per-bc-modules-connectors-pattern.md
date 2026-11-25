# ADR-0011: BC 별 모듈 (Connectors 패턴)

- Status: Accepted (2026-11-04). ADR-0001 을 대체한다.
- 근거: 사용자 결정(2026-11-04, M2 unit R), 참고 레포 Connectors(github.com/JeekLee/Connectors)

## Context

ADR-0001 은 레이어 모듈 4개(`domain`, `app`, `api`, `infra`) 안에 BC 를 패키지로 나눴다. 레이어 방향은 Gradle 이 막았지만 BC 경계는 ArchUnit 만 막았고, BC 가 늘수록 한 모듈에 여러 BC 의 코드와 의존성이 섞인다(예: `api` 모듈 하나가 모든 BC 의 웹 의존성과 부팅, 실시간 어댑터를 함께 가진다). 사용자는 다른 프로젝트(Connectors)에서 쓰는 "BC 마다 레이어 모듈" 구조로 맞추기로 했다. M2 W2 가 `world` BC 를 만들기 전에 옮긴다.

## Decision

- 모듈 구조(`apps/server`, Gradle 경로):

  | 모듈 | 무엇 | 컨벤션 |
  |---|---|---|
  | `:shared-kernel` | BC 를 가로지르는 원시 타입(`com.jeeklee.loft.shared..`). 그대로 유지 | `loft.shared-kernel` |
  | `:setting:database` | JPA + Flyway 의존성 묶음, **모든** Flyway 마이그레이션(`src/main/resources/db/migration`, BC 를 가로지르는 한 버전 순서) | `loft.setting` |
  | `:protocol` | `packages/protocol/proto` 에서 생성한 `com.jeeklee.loft.protocol.v1` | (모듈 빌드 파일) |
  | `:<bc>:<bc>-domain` | 순수 도메인 | `loft.domain` |
  | `:<bc>:<bc>-app` | 유스케이스, 포트(`repository`, `dao`, `port`) | `loft.app` |
  | `:<bc>:<bc>-infra` | 포트 구현(JPA, 외부 연동) | `loft.infra` |
  | `:<bc>:<bc>-api` | BC 의 웹 진입점(컨트롤러, 보안, OpenAPI). 라이브러리 | `loft.bc-api` |
  | `:runnable:server` | Spring Boot 앱: `LoftApplication`, 전역 설정(`Clock`), 전역 예외 처리(`api.error`), 실시간 어댑터(`api.realtime`), Spring·IT 테스트 하네스, ArchUnit | `loft.boot` |

- 모듈 의존 규칙(Gradle, 설정 단계에서 실패. `buildSrc/.../loft.module-boundaries.gradle.kts`):
  - `<bc>-domain → shared-kernel`(+ `spring-context` 는 상태 없는 도메인 서비스 전용)
  - `<bc>-app → api(<bc>-domain)`, `shared-kernel`, `spring-tx`
  - `<bc>-infra → <bc>-app, <bc>-domain, setting:*, shared-kernel`, 그리고 `docs/CONTEXT_MAP.md` 가 허용한 **다른 BC 의 `-app`** 만
  - `<bc>-api → implementation(<bc>-app), runtimeOnly(<bc>-infra)`, 웹·보안. infra 는 `runtimeOnly`/`testRuntimeOnly` 로만 허용한다(컨트롤러가 JPA 어댑터를 컴파일 시점에 보지 못하게).
  - `runnable:server → 모든 <bc>-api, protocol, shared-kernel`. 실시간 어댑터가 BC 의 앱 포트·이벤트를 직접 쓰므로 `<bc>-app` 도 허용한다(조립 루트, CONTEXT_MAP "BC 가 아닌 최상위 패키지"). 단, BC 의 application·domain·infrastructure 타입을 쓸 수 있는 것은 `com.jeeklee.loft.api.realtime..` 뿐이고, 나머지 조립 루트 코드는 `<bc>.api` 타입만 쓴다(ArchUnit `COMPOSITION_ROOT_USES_BC_INTERNALS_ONLY_IN_REALTIME`).
  - cross-BC 간선 검사는 `docs/CONTEXT_MAP.md` 를 읽는다. 파일이 없으면 빌드가 실패하고, 일부러 `docs/` 가 없는 곳(Docker 빌드 컨텍스트)만 `-Ploft.skipContextMapCheck=true` 로 건너뛴다(`apps/server/Dockerfile`).
  - `shared-kernel`, `setting:*`, `protocol` 은 loft 모듈에 의존하지 않는다. `protocol` 에 의존하는 것은 `runnable:server` 뿐이다.
  - 기존 클래스패스 제외(`loft.layer-exclusions`: domain·app 에 웹·JPA·Jackson 금지, `loft.shared-kernel`)는 그대로다.
- BC 간 호출은 그대로: 호출하는 BC 가 자기 app 에 포트를 정의하고, 자기 infra 에서 상대 BC 의 app 을 불러 구현한다. 허용 방향의 출처는 `docs/CONTEXT_MAP.md` 하나이고, Gradle(infra → 상대 app)과 ArchUnit(`BC_SLICES_RESPECT_CONTEXT_MAP`)이 함께 읽는다.
- 패키지 루트는 `com.jeeklee.loft`(소유 도메인 jeeklee.com 의 역순), Gradle group 도 `com.jeeklee.loft`. 패키지 규약 `com.jeeklee.loft.<bc>.(domain|application|api|infrastructure)..` 는 모듈과 1:1 이다(`ArchitectureTest.everyClassLivesInTheModuleItsPackageNames`). 조립 루트는 `com.jeeklee.loft.api..`.
- 앱 포트 분류: `repository`(애그리거트 영속, 애그리거트당 하나), **`dao`**(읽기 전용 조회 포트, 앱 DTO 반환. 목록·조회 화면용. 순수 조회가 아니면 기존 코드를 dao 로 다시 쓰지 않는다), `port`(외부 호출).
- 이름: `JpaXxxRepository`(Spring Data), `XxxRepositoryImpl`(포트 구현), `XxxEntityMapper`(도메인↔JPA), `XxxJpaEntity`, `XxxDao`/`XxxDaoImpl`, Swagger 인터페이스 `XxxApi` 를 `XxxController` 가 구현, BC 별 OpenAPI 설정 `XxxApiGroupConfig`, BC 별 infra 설정 `XxxJpaConfig`(`@EntityScan`·`@EnableJpaRepositories` 를 그 BC 의 `infrastructure.persistence` 로 한정, ArchUnit `JPA_CONFIG_PER_BC`).
- 도메인 모델은 **불변 record**: 상태 변경은 새 인스턴스를 돌려준다. record 에 `com.jeeklee.loft.shared.annotation.CheckReturnValue` 를 붙여 결과를 버리면 컴파일 오류가 나게 한다(Error Prone `CheckReturnValue`).
- Loft 가 이미 가진 것은 유지: `ErrorCode`/`ErrorType`/`ExceptionCreator`(리플렉션 없음), BC 에러 코드 enum, `Clock` 주입, ArchUnit, 공유 커널 엄격성.
- 가져오지 않는 것: Redisson `@GlobalLock`/`@GlobalCacheable`, `common` "미성숙 도메인", gitignore 된 yml, `support:*` 모듈(보안은 `identity-api` 에 둔다. 두 번째 BC 가 필요로 할 때 다시 본다).

## Consequences

- BC 경계가 Gradle 모듈 경계가 된다. 다른 BC 의 domain·infra 를 import 하면 컴파일 단계 이전(설정 단계)에 빌드가 실패한다. 새 BC 는 `:<bc>:<bc>-{domain,app,infra,api}` 4개 모듈과 `settings.gradle.kts` 한 줄, `runnable:server` 의 `implementation(project(":<bc>:<bc>-api"))` 로 붙는다.
- 모듈 수가 늘어 Gradle 설정·빌드 시간이 조금 늘어난다.
- 마이그레이션이 BC 모듈이 아니라 `setting/database` 한 곳에 있어 전역 버전 순서가 유지된다(BC 마다 두면 버전 충돌을 막기 어렵다).
- 패키지 루트 변경으로 세션에 JDK 직렬화된 `LoftOidcUser` 의 클래스 이름이 바뀌었다. 옛 세션은 역직렬화가 실패해 500(로그아웃 포함)이 나므로, Flyway `V4__clear_sessions_after_package_rename.sql` 이 서버가 요청을 받기 전에 모든 세션을 지운다(KI-004). 배포 때 손으로 할 일은 없고, 사용자는 한 번 다시 로그인한다(`SessionWipeMigrationIT`).
- 산출 jar: `apps/server/runnable/server/build/libs/loft-server-<version>.jar`(`:runnable:server:bootJar`). Docker 이미지와 `e2e:live` 가 이 경로를 쓴다.
- 웹 진입점이 아직 없는 BC 도 `<bc>-api` 를 둔다(M2 W5 `world-api`: `package-info` 뿐). `runnable:server` 는 infra 에 직접 의존하지 못하므로, `<bc>-api` 의 `runtimeOnly(<bc>-infra)` 가 infra 의 포트 구현(`world` 의 맵 로더, identity 기반 프로필)을 실행 클래스패스에 올리는 유일한 길이다. REST 가 생기면 그 모듈에 들어간다.

## ADR-0035 후속 (2026-11-23)

[ADR-0035](0035-upload-dissolved-tracks-and-storage.md)는 upload BC를 제거한다. 현재 10개 모듈 BC + admin이며 곡은 library Track, 객체 저장소는 shared:setting:storage 소유다. library ↔ playback도 infra → 상대 app의 파트너십을 사용하며 Gradle 모듈·Spring bean 그래프는 비순환이다.


## Shared layout update (2026-11-25)

[ADR-0043](0043-shared-layout-setting-vs-support.md) places storage in `:shared:setting:storage`
and advisory-lock implementation in `:shared:support:concurrency`. Kernel declarations and all behavior stay unchanged.
