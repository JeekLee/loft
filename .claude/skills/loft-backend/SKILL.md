---
name: loft-backend
description: Use when writing or reviewing Java/Spring code under apps/server
---

# loft-backend

`apps/server` 의 Java/Spring 코드 규칙. 출처는 설계 문서 §14.3, §10.3(`docs/superpowers/specs/2026-11-04-loft-design.md`).
각 규칙 끝의 `[출처]` 는 그 규칙이 생긴 경험이다. 규칙은 가능한 한 도구(컴파일, Gradle 의존성, ArchUnit, Spotless, Error Prone)로 강제하고, 도구가 잡지 못하는 부분만 이 문서로 지킨다.

실시간 상태(WebSocket, 월드 액터, `seq`, 스냅샷, 시계)를 건드리면 `loft-realtime` 스킬도 함께 쓴다.

## 스택 (§10.3)

- 출시된 작업실·재생·가방 라이브러리·친구·작업실 재생목록·디자인·공지는 항상 제공한다(M20b). voice·perform·messages·studio-events·studio-neon도 항상 제공한다(ADR-0042). 모든 전체 Spring 컨텍스트는 LiveKit 설정이 필요하다(R17/R24 폐기).

- Java 21 + Spring Boot 3, Spring MVC + 가상 스레드(`spring.threads.virtual.enabled=true`).
- 실시간: Spring 일반 WebSocket(STOMP 없음), 메시지는 Protobuf. 세부는 `loft-realtime`.
- 서버 인스턴스는 하나. 실시간 상태는 메모리, 큐·계정처럼 남아야 하는 것만 DB. (`docs/adr/0002-single-instance-in-memory-authority.md`)
- PostgreSQL + JPA + Flyway.
- 인증: Spring Security OAuth2 Client(Google 만), 세션 쿠키.
- LiveKit: LiveKit 서버 SDK(JVM)로 입장 토큰 서명과 탈퇴한 계정의 `RemoveParticipant`. 구독 권한은 발화자 브라우저가 건다(ADR-0014).
- 업로드: OCI Object Storage(S3 호환)에 서명된 URL 로 브라우저가 직접 올린다.

## 구조

- BC 마다 레이어 모듈 4개 + 공통 모듈(ADR-0011, Connectors 패턴). 방향 역행과 BC 경계 위반은 Gradle 이 설정 단계에서 막는다(`loft.module-boundaries`), 클래스패스 금지는 `loft.layer-exclusions`. `[playground ADR-02]` `[Connectors]`

  | 모듈(Gradle 경로) | 무엇 | 허용 의존성 | 컨벤션 플러그인 |
  |---|---|---|---|
  | `:shared:kernel` | 모든 BC 가 쓰는 원시 타입(`com.jeeklee.loft.shared..`) | JDK, Lombok, JSpecify(널 어노테이션, `loft.java-conventions` 가 모든 모듈에 넣는다) 뿐. loft 모듈 금지 | `loft.shared-kernel` |
  | `:shared:setting:database` | JPA·Flyway 의존성 묶음 + 모든 Flyway 마이그레이션 | starter-data-jpa, flyway(`api`), PostgreSQL 드라이버(`runtimeOnly`), shared:kernel (ADR-0038) | `loft.setting` |
  | `:shared:support:security` | Caller/authority annotations, SPI, CSRF, security error handlers | `shared:kernel`, setting only; BC API / runnable callers (ADR-0047) | `loft.java-conventions` |
  | `:shared:support:concurrency` | Advisory lock aspect·PostgreSQL 잠금 구현 (`shared.support.concurrency..`) | `shared:kernel`, `shared:setting:database`, Spring AOP. infra·조립 루트만 참조 | `loft.java-conventions` |
  | `:shared:protocol` | `packages/protocol/proto` 생성 코드(`com.jeeklee.loft.protocol.v1`) | protobuf-java. `runnable:server` 만 의존 | (모듈 빌드 파일) |
  | `:shared:setting:storage` | 객체 저장소·서명 URL·쓰기 저널·삭제 대기열·스위퍼 (`shared.setting.storage..`) | `shared:kernel`, `shared:setting:database`, Spring, OCI SDK. `<bc>-infra`·`runnable:server`만 참조 | `loft.java-conventions` |
  | `:<bc>:<bc>-domain` | 순수 도메인 모델 | `shared-kernel`(`api`), JDK, Lombok, `spring-context` | `loft.domain` |
  | `:<bc>:<bc>-app` | 유스케이스, 포트(`repository`, `dao`, `port`) | 자기 `-domain`(모든 BC: `implementation`, ADR-0049)·`shared-kernel`(`api`), `spring-context`, `spring-tx`, Lombok | `loft.app` |
  | `:<bc>:<bc>-infra` | 포트 구현(JPA, 외부 연동) | 자기 `-app`·`-domain`, `shared-kernel`, `setting:*`, `support:*`, CONTEXT_MAP 이 허용한 BC 의 `-app` | `loft.infra` |
  | `:<bc>:<bc>-api` | BC 의 웹 진입점(컨트롤러, 보안, OpenAPI). 라이브러리 | 자기 `-app`(모든 BC: `-domain` 금지), `shared-kernel`, `shared:support:security`, 웹·보안. 자기 `-infra` 는 `runtimeOnly` | `loft.bc-api` |
  | `:runnable:server` | Boot 앱: `LoftApplication`, 전역 설정(`Clock`), `api.error`, 실시간 어댑터 `api.realtime`, IT 하네스, ArchUnit | 모든 `<bc>-api`, `<bc>-app`(실시간 어댑터), `protocol`, `shared-kernel`, `shared:setting:storage`, `shared:support:concurrency` | `loft.boot` |

  - 새 BC 는 모듈 4개를 만들고 `settings.gradle.kts` 에 넣고 `runnable:server` 에 `implementation(project(":<bc>:<bc>-api"))` 한 줄. BC 간 호출은 **호출하는 BC 의 `-infra` → 호출받는 BC 의 `-app`** 간선 하나뿐이다(포트는 호출하는 BC 의 app 에, 구현은 그 BC 의 infra 에).
  - `shared-kernel` 허용 의존성: JDK, Lombok, JSpecify. Spring(`spring-context` 포함), `jakarta.*`, Jackson, 다른 loft 모듈 금지.
  - `<bc>-domain` 허용 의존성: `shared-kernel`, JDK, Lombok, `spring-context`(도메인 서비스 `@Service` 전용). `spring-boot*`, `spring-web*`, `spring-data-*`, `jakarta.persistence`, `com.fasterxml.jackson.*` 금지.
  - `<bc>-app` 허용: 자기 domain, `shared-kernel`, `spring-context`, `spring-tx`, Lombok. 웹, JPA, 데이터 금지.
  - `runnable:server` 에서 BC 의 application·domain 타입을 쓰는 것은 실시간 어댑터 `api.realtime` 뿐이다(ArchUnit `COMPOSITION_ROOT_USES_BC_INTERNALS_ONLY_IN_REALTIME`). `<bc>-api` 는 자기 infra 를 `runtimeOnly` 로만 둔다(Gradle).
  - 패키지와 모듈은 1:1 이다(`<bc>.domain..` → `<bc>-domain` …, `api..` → `runnable:server`). `ArchitectureTest.everyClassLivesInTheModuleItsPackageNames` 가 강제한다.
  - Flyway 마이그레이션은 BC 모듈이 아니라 `shared/setting/database` 한 곳(전역 버전 순서).
  - 이유: 문서로만 둔 레이어 규칙은 지켜지지 않았다. 의존성을 Gradle 에서 막으면 위반이 빌드 오류가 된다. (`docs/adr/0011-per-bc-modules-connectors-pattern.md`, ADR-0001 대체)
- M23 studio 이벤트(ADR-0034): `studio.domain.model.event.StudioEvent`. 홀 이벤트는 제거했다. studio-infra → social-app(친구 조회·초대 전달·TAKEDOWN 트랜잭션의 본문 지우기), social-infra → studio-app의 양방향 파트너십이며 Gradle 모듈·Spring bean 그래프는 비순환이다. 쪽지는 social 소유이며 별도 message BC/모듈은 없다(ADR-0033).
- ADR-0039: BC 이름은 track이며 Library는 그 안의 컬렉션 애그리거트다. Library API/도메인 이름과 LIB-/UPL- 계약은 유지한다.
- ADR-0035: upload BC는 제거했다(10개 모듈 BC + admin). track의 `domain.model.track.UploadTrack`·`TrackQueries`·`TrackService`가 곡 파일을 소유한다. ADR-0036의 sealed `Track`은 `UploadTrack`·사용자별 `SoundCloudTrack`으로 나뉘며, id로 곡을 가리키는 `LibraryTrack`이 가방/폴더 소속을 담는다. track-infra → playback-app, playback-infra → track-app 파트너십은 모듈·빈 순환을 만들지 않는다. 업로드는 같은 tx에서 빈 LibraryTrack을 만든다(flush 뒤·claim 앞). 업로드 삭제는 Track FK cascade로 같은 tx에서 가방/소속을 지운다. `UploadTrackDeleted` AFTER_COMMIT은 playback 정리용이다. Track 계층은 JPA JOINED이며 가방/폴더/소속은 scalar JPA 엔티티 + QueryDSL diff-save다(ADR-0037 PR B). DB FK cascade와 deferred folder self-FK를 유지한다. 업로드 add/delete는 기존 UPL owner advisory lock 뒤 library_owner 행 잠금을 잡으며 collection 읽기와 직렬화한다.
- BC 패키지: `identity`, `world`(건물, 층, 위치), `studio`(작업실, 분양, 잠금, 이벤트), `playback`, `voice`(LiveKit), `moderation`(신고·관리자 신고 검토), `social`(친구·쪽지·사용자 간 차단), `notification`(알림함), `bulletin`(게시판 공지), `track`(가방·Track·업로드·커버), `admin`(관리자 화면용 유스케이스). BC 간 의존은 ArchUnit **일반 규칙**(`slices().should().notDependOnEachOther()` + 허용 목록)으로 강제한다. BC 마다 규칙을 손으로 나열하지 않는다. `[pfplay-platform: 수동 나열로 누락]`
  - 패키지 규약: `com.jeeklee.loft.<bc>.(domain|application|api|infrastructure)..`. 공통 커널은 `com.jeeklee.loft.shared..`(모든 BC가 사용), `shared.setting.storage..`는 `<bc>-infra`·`runnable:server`만 사용한다.
  - 도메인 모델 패키지: `<bc>.domain.model.<aggregate>`(애그리거트 루트, 자기 id, 그 애그리거트만 쓰는 값·enum), `<bc>.domain.model.common`(다른 BC 를 가리키는 id, 같은 BC 의 애그리거트 둘 이상이 쓰는 값), `<bc>.domain.support`(도메인 개념이 아닌 도우미). 애그리거트끼리는 id 로만 가리키고, 애그리거트가 하나뿐인 BC 도 같은 모양을 쓴다. UUID id 의 정식 표기 검사는 `com.jeeklee.loft.shared.id.Uuids`.
  - BC 가 아닌 최상위 패키지 `com.jeeklee.loft.api..`(조립 루트, 실시간 어댑터)와 `com.jeeklee.loft.protocol..`(생성 코드)은 BC 슬라이스 밖이다. 의존 규칙은 `docs/CONTEXT_MAP.md` 의 "BC 가 아닌 최상위 패키지" 절. 새 최상위 패키지는 BC 로 추가하거나 그 표에 넣는다(`TOP_LEVEL_PACKAGES_ARE_KNOWN`).
- **공유 커널은 BC 를 가로지르는 원시 타입만 담는다: 에러 모델, ID·값 객체 기반 타입. 비즈니스 로직은 넣지 않는다.** `shared.setting.storage..`는 `shared:setting:storage` 인프라 모듈(`<bc>-infra`·`runnable:server`만 사용)에 두며, `shared.setting.database..`는 database 설정, `shared.support.concurrency..`는 concurrency 인프라 모듈이며 나머지 `shared` 코드는 `shared-kernel` 모듈에만 두고(다른 모듈 안에 `shared` 패키지를 만들지 않는다), 어떤 BC·`api`·`protocol`·Spring·Jakarta·Jackson 에도 의존하지 않는다. Gradle 컨벤션 `loft.shared-kernel`, `SharedKernelClasspathTest`, ArchUnit `SHARED_KERNEL_IS_INDEPENDENT` 가 강제한다. 한 BC 만 쓰는 타입은 그 BC 에 둔다. `[playground: 공유 커널 별도 모듈]`
  - 허용 의존 방향의 출처는 `docs/CONTEXT_MAP.md` 의 표다. BC 간 의존을 새로 만들려면 그 표를 먼저 고치고 이유를 남긴다.
- BC 간 호출은 **호출하는 쪽 BC 가 자기 용어로 정의한 포트**를 통한다. `[pfplay-platform ADR-005]`
- 애그리거트 간 참조는 **ID 값 객체로만**. BC 를 넘는 FK 없음. ID 는 BC 별 값 객체(`StudioId`, `UserId`…)이고, JSON 에서는 **문자열**로 직렬화한다(JS 정밀도 손실 방지). `[pfplay-platform ADR-003, KNOWN_ISSUES C-4]`
- 이름 규칙은 `docs/NAMING.md` 를 따른다.
  - ADR-0046: Spring stereotype/configuration beans와 Lombok 생성자를 쓰는 `@Bean` 제품의 생성자로 주입되는 final instance field 이름은 `Introspector.decapitalize(simpleTypeName)`이다(`AccountService accountService`, `MeterRegistry meterRegistry`, `Executor executor`; `URLParser`처럼 앞 두 글자가 대문자이면 그대로). initializer가 없는 필드만 적용한다(Lombok/명시적 생성자). initializer가 있는 내부 상태는 기존 역할 이름을 유지하며 주입 타입 중복 계산에서도 제외한다. `List/Set/Collection<X>`는 `x` + `s`(이미 s로 끝나면 `List`), `ObjectProvider<X>`는 `xProvider`, 나머지 generic은 raw type 이름이다. 같은 raw type·canonical name이 여러 개이면 qualifier/bean 이름 또는 설명 prefix + type을 쓴다. `@Value`, primitive/boxed, String, Duration, Path 값만 의미 있는 이름을 유지한다; 단일 Clock은 `clock`이다. Optional 필드는 금지(ADR-0044). 로컬/일반 파라미터는 바꾸지 않는다. 주입 파라미터 이름이 바뀌면 후보 bean을 확인하고 name fallback에 의존한 선택은 `@Qualifier`로 고정한다(Lombok 복사 설정 유지). `INJECTED_FIELDS_NAME_THEIR_TYPES`가 구조적으로 강제하며 예외는 `docs/ARCHITECTURE_EXCEPTIONS.md`에 기록한다.

## 도메인과 영속성

- ADR-0044: domain / `application.dto` record의 모든 참조 컴포넌트는 `lombok.NonNull`(런타임 NPE 검사) 또는 JSpecify `@Nullable`을 명시한다. primitive에는 붙이지 않는다. compact constructor의 필드 `Objects.requireNonNull` 검사는 컴포넌트 `@NonNull`로 선언하고, 사용자 검증보다 먼저 실행한다. 수동 생성자는 파라미터, Lombok 생성자는 필드에 `@NonNull`을 붙인다. `Optional<T>`은 메서드 반환값에만 쓰고 필드·컴포넌트·파라미터는 `@Nullable T`로 표현한다. nullable 상태의 narrowing이나 반환값 검사는 `Objects.requireNonNull`을 유지한다. ArchUnit이 domain / application DTO의 명시적 nullability와 Optional 필드 금지를 강제한다.

- 도메인 모델은 순수 Java **불변 record**. 상태 변경은 새 인스턴스를 돌려주고(`User.changeNickname` 처럼 동사 이름, `set*` 금지), 호출한 쪽이 돌려받은 값을 저장한다. record 에 `@CheckReturnValue`(`com.jeeklee.loft.shared.annotation`)를 붙여 결과를 버리면 컴파일 오류(Error Prone)가 나게 한다. Spring, JPA, Jackson 어노테이션 금지. 상태가 없는 도메인 서비스에만 `@Service` 허용. `[playground ADR-02]` `[Connectors]`
- JPA 엔티티(`XxxJpaEntity`)는 `<bc>-infra` 에 따로 두고, 손으로 쓴 매퍼(`XxxEntityMapper`)로 변환한다. Spring Data 는 `JpaXxxRepository`, 포트 구현은 `XxxRepositoryImpl`. 도메인 = JPA 엔티티 구조는 쓰지 않는다. `[pfplay-platform: *Data 이중 ID 문제]`
  - BC infra는 기술 역할로 나눈다(ADR-0037): `config`, `entity`, `mapper`, `repository`, `repository.jpa`(custom fragment `.custom`/`.custom.impl`), `dao`, `external.<target>`, `listener`, `scheduler`, `exception`. 엔티티·키는 `entity`, 매퍼는 `mapper`, Spring Data는 `repository.jpa`, 앱 포트 구현은 `repository`/`dao`; 다른 BC와 외부 기술 연동은 `external.identity`·`external.storage` 등이다. Spring 이벤트 소비자는 `listener`, 주기 작업·스위퍼·스케줄링 어댑터는 `scheduler`에 둔다. 기존 listener 이름은 유지한다. `INFRASTRUCTURE_LAYOUT`가 강제한다.
  - JPA BC의 `config.<Bc>JpaConfig`는 `@Configuration` + `@EntityScan`(자기 `entity` 패키지만) + `@EnableJpaRepositories`(자기 `repository.jpa` 패키지만)를 선언한다. 기준은 `IdentityJpaConfig`. Boot 기본 스캔은 `com.jeeklee.loft.api`에서 시작하므로 명시적 등록이 필요하다. `JPA_CONFIG_PER_BC`가 강제한다. 픽스처는 앱 스캔 밖 `com.jeeklee.archfixture`에 둔다. 패키지를 나누면서 필요한 최소 public 접근만 허용하고 모든 새 패키지에 `@NullMarked` package-info를 둔다.
- QueryDSL(OpenFeign 7.7)은 infra 전용이다. `loft.infra` 컨벤션에서만 JPA 의존성과 APT(`jakarta` classifier)를 설정한다(JPA artifact는 Jakarta 기본이라 classifier 없음). 단일 `JPAQueryFactory` 빈은 track infra `config.QueryDslConfig`에 있다. Q 클래스는 생성물이며 커밋하지 않는다. 커스텀 fragment는 `repository.jpa.custom.JpaXxxRepositoryCustom` + `.impl.JpaXxxRepositoryCustomImpl`; PostgreSQL 전용 upsert는 여기에, 잠금 helper는 `*RepositoryImpl`에도 허용하며 각 native SQL에 필요한 PostgreSQL 기능을 한 줄 주석으로 쓴다. 기존 social ON CONFLICT와 library owner INSERT/row lock, liveness fence, upload flush/claim 순서를 유지한다. BC의 JdbcTemplate/JdbcClient/NamedParameterJdbcTemplate은 `NO_CONTEXT_JDBC`, QueryDSL 배치는 `QUERYDSL_ONLY_IN_INFRASTRUCTURE`가 금지·강제한다.
- **애그리거트당 포트 하나**. 유스케이스가 리포지토리 여러 개를 직접 주입받지 않는다(ArchUnit 강제). `[pfplay-platform ADR-002]`
- 앱 포트 분류: `application.repository`(애그리거트 영속), `application.dao`(읽기 전용 조회 포트 `XxxDao`, `application.dto`의 앱 DTO 반환, 구현 `XxxDaoImpl`. 목록·조회 화면은 앞으로 dao 로. 순수 조회가 아닌 기존 코드는 dao 로 다시 쓰지 않는다), `application.port`(외부 호출). `[Connectors]`
- 불변식의 진실은 **한 곳에만** 둔다. 예: 작업실 주인은 `Studio` 의 단일 필드(분양 애그리거트가 DB 에 저장)이고, 화면의 주인 표시와 잠금 권한은 거기서 파생한다. "1인 1작업실"은 DB 유니크 제약으로 최종 방어한다. `[pfplay-platform: host 이중 진실 버그]`
- enum 은 `STRING` 으로 저장한다(`@Enumerated(EnumType.STRING)`). ORDINAL 금지(ArchUnit). `[pfplay-platform]`
- Flyway 마이그레이션이 스키마의 유일한 출처. 운영과 테스트 모두 `ddl-auto: validate`.
  - 마이그레이션 위치: `apps/server/shared/setting/database/src/main/resources/db/migration/V<n>__<설명>.sql`. 이미 merge 된 마이그레이션 파일은 고치지 않고 새 버전을 추가한다.

## 트랜잭션과 이벤트 (DB 상태)

- `@Transactional` 은 유스케이스 경계에만 둔다. 같은 클래스 안 자기 호출로 트랜잭션을 기대하지 않는다. `[pfplay-platform ADR-008]`
- 도메인 이벤트는 애그리거트의 상태 전이 메서드 안에서 등록하고 유스케이스가 꺼내 발행한다. 이벤트는 소비자가 다시 조회할 필요가 없도록 **필요한 상태를 담는다**(이전 값과 새 값). `[pfplay-platform ADR-004, 릴레이 재조회 문제]`
- 커밋 후 리스너에서 DB 를 쓰면 `REQUIRES_NEW`. `[pfplay-platform KNOWN_ISSUES D-1]`
- 아웃박스는 쓰지 않는다(이유와 재검토 조건: `docs/adr/0003-no-outbox-in-v1.md`, `loft-realtime`).
- **재생·업로드(M5)**:
  - 채널을 쓰는 모든 경로(`lock`/`save`/`delete`, 재조정 포함)는 엔진 슬롯 잠금 → `playback_channel` 행 `FOR UPDATE` → `playback_item` 순서다(KI-055). 항목을 먼저 지우면 교착한다. `lock()` 은 지워진 채널을 다시 만들지 않는다(`PLY-010`).
  - `StudioChannelReconciler`(TD-024)는 studio BC 가 "활성 아님"이라고 답한 작업실의 채널만 지운다. 조회 오류, studio BC 가 거부하는 id, 채널 id 가 아닌 저장값은 경고 후 건너뛰고 지우지 않는다.
  - 탈퇴한 주인의 작업실 반납(`returnStudioOfDeletedAccount`)은 작업실을 찾기 **전에** 분양 잠금(`lockForAllocation`)을 잡는다(TD-015). 순서: 사용자 행 → 분양 잠금 → 작업실 행. 그 사이 회수된 작업실은 아무것도 하지 않는다. 끝나는 작업실의 문 사진·공지·단골·차단은 끝내는 유스케이스가 같은 트랜잭션에서 지운다(`BEFORE_COMMIT` 리스너 안에서 낸 이벤트의 `BEFORE_COMMIT` 리스너는 돌지 않는다).
  - `playback` 의 타임라인은 `PlaybackEngine` 의 채널 잠금 아래에서만 바뀐다(ADR-0015). 잠금 아래에서는 저장(자기 트랜잭션)과 메모리 전이만 하고, 외부 I/O(SoundCloud oEmbed 정보, 추가할 업로드 조회)는 채널 잠금 밖·앞에서 한다. 업로드 추가와 삭제 정리는 업로드별 잠금을 조회부터 채널 커밋까지 공유하고 업로드 → 채널 순서를 지킨다(R40). `PlaybackPublisher` 구현은 큐에 넣고 바로 돌아가며 던지지 않는다(R24). 곡 끝은 `PlaybackScheduler` 포트, 시간은 주입한 `Clock` 만 — 테스트는 가상 시계·가상 스케줄러로 돈다. 큐는 끝난 곡을 끝날 때 지운다(재시작하면 지금 곡이 처음부터, KI-033).
  - track의 `TrackService`는 검사(형식·길이·용량, 사용자 잠금)를 마친 뒤 객체를 먼저 저장하고 행을 커밋한다. 객체 쓰기(mp3, 커버, 문 사진, 새 종류도)는 모두 PUT **전에** `TrackWriteJournal` 의도를 독립 커밋하고, 업로드 행 트랜잭션이 UPLOAD_OWNER annotation → quota 재검사 → add/update 내부 생존 검사 → add/flush → `claim` 순서로 가져간다(커버 교체는 update·삭제 예약 뒤 claim). 공유 구현은 `shared:setting:storage`, track-app은 자기 포트를 track-infra 어댑터로 연결한다. 정리가 이미 가져갔으면 `UPL-008`(TD-024). 의도 없이 PUT 하지 않는다. 객체 삭제는 커밋 뒤 대기열(`storage_object_removals`)로, 실패하면 다음 정리에서 다시. OCI 호출은 짧은 제한(연결·읽기 타임아웃, ~10초 안 최대 3번, 넘으면 `UPL-008`, R34)을 둔다 — SDK 기본 재시도(~600초)는 Cloudflare 제한을 넘긴다. 읽기 URL(PAR)은 응답의 `GET …/media` 에서만 주고 로그·이벤트·방송에 넣지 않는다(KI-035).

## 예외와 API

- 공통 예외 계층: `AbstractException` + HTTP 타입별 9종(429 `TooManyRequestsException`, 413 `PayloadTooLargeException`(M5 P2), 503 `ServiceUnavailableException`(M5) 포함), BC 별 에러 코드 enum(`STU-001` 등) + `ExceptionCreator`. 응답 본문 형식 통일. 4xx 는 `warn`, 5xx 만 `error` 로그. `[playground ADR-11, pfplay-platform]`
  - 위치: `shared-kernel` 의 `com.jeeklee.loft.shared.exception`(`ErrorCode`, `ErrorType`, `AbstractException`, `BadRequestException`, `UnauthorizedException`, `ForbiddenException`, `NotFoundException`, `ConflictException`, `InternalServerException`, `TooManyRequestsException`(429, M4), `PayloadTooLargeException`(413, M5 P2), `ServiceUnavailableException`(503, M5), `ExceptionCreator`, `CommonErrorCode`). 핸들러는 `api` 의 `com.jeeklee.loft.api.error.GlobalExceptionHandler`.
  - 새 BC 는 `enum XxxErrorCode implements ErrorCode` 를 만들고 `throw ExceptionCreator.create(XxxErrorCode.Y)` 로 던진다.
  - 에러 코드 형식 `<BC 3글자>-<3자리>`(예: `STU-001`). 공통은 `COM-`. ADR-0033의 고정 wire 예외로 social의 `MessageErrorCode`는 MSG-, `BlockErrorCode`는 MOD-001/002/003을 유지한다(웹이 리터럴로 분기). ADR-0034의 studio `StudioEventErrorCode`도 고정 wire 예외로 GTH-001…016을 유지한다(HTTP gathering 경로·OpenAPI 이름·JSON·protobuf·message kind/필드 유지). ADR-0035의 track `TrackErrorCode`는 고정 wire 예외로 UPL-001…008(005 폐기)을 유지한다. MOD-002는 moderation의 신고 코드에도 남고, 그 enum은 MOD-001/003을 재사용하지 않는다.
  - 응답 본문: `{"code": string, "message": string, "timestamp": ISO-8601 string}`. 5xx 응답 메시지는 일반 문구(`COM-500`, "Unexpected server error"), 스택트레이스·내부 메시지 노출 금지.
  - MVC 밖(서블릿 필터, 보안 필터 체인)에서 난 에러는 `@RestControllerAdvice` 에 오지 않는다. 같은 본문은 `ErrorResponseWriter` 로 쓴다. 보안은 `ErrorResponseAuthenticationEntryPoint`(401 `COM-401`, 로그인 리다이렉트 없음)와 `ErrorResponseAccessDeniedHandler`(403 `COM-403`, CSRF 실패 포함. 원인이 `AbstractException` 이면 그 코드, 예: 온보딩 가드의 `IDN-004`)를 `identity.api.security.SecurityConfig` 의 필터 체인이 `exceptionHandling` 에 연결한다(BC 코드는 `com.jeeklee.loft.api..` 를 import 할 수 없으므로 `AuthenticationEntryPoint`/`AccessDeniedHandler` 인터페이스로 주입). MVC 안의 `AuthenticationException` 은 401, `AccessDeniedException` 은 로그인한 사용자면 403·익명이면 401 이다. `[M0 final review I1]`
  - 인프라 실패를 감쌀 때는 `ExceptionCreator.create(code, cause)` 로 원인을 남긴다.
- 세션 끝내기(로그아웃)는 `identity.api.security.SessionLogout` 하나가 정의한다. `POST /api/logout` 과 `DELETE /api/me` 가 함께 쓴다. 로그아웃 때 할 일을 더하려면 빈을 선언한다(체인에 직접 넣지 않는다): 세션·인증을 아직 봐야 하면 `LogoutHandler`(무효화 **전**), 세션이 사라진 뒤 해야 하면 — 소켓 닫기처럼 — `SessionLogoutListener`(무효화 **뒤**, 세션 id 를 받음, 멱등). 소켓을 닫는 훅은 반드시 `SessionLogoutListener` 다(`RealtimeLoginRevocation`): 무효화 전에 닫으면 같은 쿠키의 핸드셰이크가 재확인을 통과해 살아남는다.
- REST 는 OpenAPI 인터페이스를 컨트롤러가 구현한다. 이 문서에서 TS 클라이언트를 생성한다. `[playground]`
  - 예: `identity.api.MeApi`(어노테이션) ← `MeController`. 에러 응답은 `@Schema(ref = "#/components/schemas/ErrorResponse")`(스키마는 `api.config.OpenApiConfig` 가 등록, BC 는 `com.jeeklee.loft.api..` 를 import 못 함). 필터가 답하는 경로(`POST /api/logout` 등)는 `OpenApiCustomizer` 로 문서화.
  - springdoc 은 `dev` 프로필에서만 켜고, 그 경로의 permitAll 도 `dev` 에서만 둔다. 운영(프로필 없음)은 springdoc 빈이 없고 익명은 401(`OpenApiProductionIT`). 문서 범위 `/api/**`, `/api/dev/**` 제외.
  - 쿠키+CSRF 헤더가 함께 필요한 요구는 보안 요구 객체 하나에 둘 다 넣는다(어노테이션 여러 개는 "둘 중 하나"가 된다). `IdentityApiGroupConfig` 가 GET 외 작업에 적용한다.
  - 문서의 커밋된 사본 `apps/server/runnable/server/openapi/loft-api.json` 이 웹 타입 생성의 입력이다. API 를 바꾸면 `./gradlew :runnable:server:openApiSpec`(Docker 필요, 서버 수동 실행 불필요)으로 다시 쓰고 `corepack pnpm --filter @loft/web gen:api`. 사본이 낡으면 `OpenApiDevIT`, 생성 타입이 낡으면 web `test/api-schema.test.ts` 가 실패한다.
- **인증·세션(identity, ADR-0009)**: 필터 체인은 `identity.api.security.SecurityConfig` 하나. 세션은 Spring Session JDBC(`loft.spring_session`, 쿠키 `LOFT_SESSION` HttpOnly·Lax·기본 Secure, 비활동 30일), 주체 이름 = `UserId` 문자열. CSRF 는 `XSRF-TOKEN` 쿠키 + `X-XSRF-TOKEN` 헤더(모든 응답이 쿠키를 심는다). 리다이렉트는 상대 경로(`server.tomcat.use-relative-redirects`) — 로그인 후 이동에 요청 매개변수나 저장된 요청을 쓰지 않는다.
  - 새 `/api/**` 는 기본으로 로그인 + 온보딩(닉네임 + 아바타, `User.onboarded()`)이 필요하다. 온보딩 전 허용 목록은 `OnboardingGuardFilter` 에만 있다(`GET /api/me`, `PUT /api/me/nickname`, `PUT /api/me/avatar`, `DELETE /api/me`, `POST /api/logout`). 넓히려면 ADR-0009 를 고친다.
  - 현재 사용자는 주체 이름을 `UserId` 로 읽고, 역할·존재·닉네임은 **`UserRepository` 에서 다시 읽는다**. 세션의 권한(`ROLE_ADMIN`)은 로그인 시점 스냅샷이다(KI-005).
  - 개발용 로그인 `POST /api/dev/login` 은 `@Profile({"dev","e2e"})` 빈과 그 프로필에서만 붙는 `permitAll` 로만 존재한다. 개발 전용 엔드포인트를 새로 만들면 같은 두 겹 + 운영 프로필 IT(`DevLoginProfileIT` 처럼)를 둔다. 운영에는 Spring 프로필이 없다: 안전한 값을 `application.yml` 기본으로, 완화는 `application-dev.yml`/`application-e2e.yml` 에.
  - 세션 주체 클래스(`LoftOidcUser`, 패키지 포함)나 Spring Security/Session 버전을 바꾸면 같은 PR 에 `DELETE FROM spring_session;` Flyway 마이그레이션을 넣는다(KI-004, 예: `V4__clear_sessions_after_package_rename.sql`). 배포 때 손으로 비우지 않는다.
  - 닉네임이 바뀌면(첫 설정 포함, 같은 값 재설정·실패 제외) `NicknameService.set` 이 저장 커밋 뒤 `NicknameChangedEvent(userId, displayName, tag)` 를 한 번 낸다(M1 review m6). 서비스에 바깥 트랜잭션이 없으므로 받는 쪽은 `@TransactionalEventListener(phase = AFTER_COMMIT, fallbackExecution = true)` 로 받는다(월드 연결은 M2 W5).
  - 아바타 외형 id 의 유일한 출처는 M2a 의 `apps/web/public/assets/art/avatar/avatar-manifest.json` 이다. `identity-infra` 빌드가 그 파일을 클래스패스 `loft/avatar/avatar-manifest.json` 으로 복사하고(`processResources`, Docker 빌드도 같은 파일을 복사), `ManifestAvatarCatalog`(포트 `AvatarCatalog`)가 읽는다. id 를 손으로 나열하지 않는다. 부트 jar 에 들어갔는지는 `:runnable:server:verifyBootJarAvatarManifest`(`check`)가 본다. 저장할 때만 검증하고(없는 id → 400 `IDN-006`), 읽을 때는 `AvatarService.resolve` 로 매니페스트에서 사라진 id 를 축별 기본값으로 바꾼다(500 금지, 판정 R11). 외형을 읽는 쪽(Viewer, 월드 입장)은 `AvatarService.appearanceOf`/`resolve` 를 거친다. 바뀌면 `AvatarService.set` 이 저장 커밋 뒤 `AvatarChangedEvent(userId, appearance)` 를 한 번 낸다(같은 외형 재설정·실패 제외, 받는 법은 닉네임 이벤트와 같다).
  - track 탈퇴 정리는 AFTER_COMMIT에서 TrackService.deleteAllOf(기존 업로드 객체·대기열·이벤트)를 완료한 뒤 TrackAccountDeletion.delete(SoundCloud·가방·소속·폴더·owner)를 별도 REQUIRES_NEW로 실행한다. 쓰기 add/update는 UPL 잠금 뒤, collection은 owner 잠금 뒤 TrackAccounts로 생존을 검사한다(없으면 404 IDN-005, 업로드 실패 객체 정리 유지). 두 번째 단계는 생존 검사 없이 INSERT ON CONFLICT/owner 행을 잠그며 upload advisory lock을 뒤에서 잡지 않는다. 실패는 로그하고 이벤트 재실행으로 수렴한다(자동 재시도 없음, ADR-0036).
  - 계정 삭제 같은 "사용자 전체" 정리는 `UserDeletedEvent` 를 `@TransactionalEventListener(AFTER_COMMIT)` 로 받는다(세션 행 삭제 `AccountSessionsRevoker`, 소켓 4401 닫기 `api.realtime.RealtimeLoginRevocation`).
  - 통합 테스트 PostgreSQL 은 `max_connections=300`(`support/TestContainersConfig`). 캐시된 Spring 테스트 컨텍스트마다 Hikari 풀(10)을 잡기 때문이다. `@MockitoBean`·프로필·속성이 다른 IT 를 늘리면 컨텍스트가 늘어난다. 가능하면 기존 구성을 재사용한다(KI-008).
- HTTP 속도 제한은 컨트롤러(또는 `XxxApi`) 메서드에 `@RateLimited(key, permits, windowSeconds)`(`shared.ratelimit`) 하나로 건다. 집행은 조립 루트 `api.config.RateLimitInterceptor`(사용자 단위 슬라이딩 윈도, 주입한 `Clock`, 키 수 상한) → `429 COM-429` + `Retry-After`, OpenAPI 의 429 응답은 `OpenApiConfig` 가 자동으로 붙인다. 같은 `key` 는 한 예산을 나눈다(판정 R11). 직접 세는 코드를 새로 만들지 않는다.
- 시간은 모두 주입한 `java.time.Clock` 으로 다룬다(`com.jeeklee.loft.api.config.ClockConfig` 의 빈). `Instant.now()`, `LocalDateTime.now()`, `System.currentTimeMillis()` 를 직접 부르지 않는다. 테스트는 `Clock.fixed(...)` 를 주입한다. `[pfplay-platform]`
- Actuator(헬스, 메트릭)를 처음부터 켠다. 노출은 기본(운영) `health` 만, `dev` 프로필(`application-dev.yml`, `pnpm dev:server` 가 `SPRING_PROFILES_ACTIVE=dev`)에서 `health,info,metrics`. `[pfplay-platform: 없음]` `[M0 final review minor 1]`
- 설정 기본값은 운영에 안전한 쪽으로 둔다. 개발용 값(Vite 출처 `http://localhost:5173` 등)은 `dev` 프로필에만 둔다. 예: `loft.realtime.allowed-origins` 기본값은 비어 있다(같은 출처만). `[M0 final review I2]`

## 도구와 테스트

- 버전은 `apps/server/gradle/libs.versions.toml` 에서만 관리한다. 모듈 `build.gradle.kts` 에 버전 하드코딩 금지. Spotless(포맷), Error Prone + NullAway(null 검사)를 빌드에 포함한다. `[pfplay-platform: 포맷·린트 도구 없음]`
  - 공통 빌드 규칙은 `apps/server/buildSrc/src/main/kotlin/loft.{java-conventions,module-boundaries,layer-exclusions,shared-kernel,setting,domain,app,infra,bc-api,boot}.gradle.kts` 컨벤션 플러그인에 둔다(`layer-exclusions` 는 `shared-kernel`·`domain`·`app` 의 금지 의존성 제외, `module-boundaries` 는 모듈 간 의존 규칙). 모듈 `build.gradle.kts` 는 플러그인 한 줄 + 모듈 의존성만.
- 단위 테스트는 도메인과 유스케이스 중심(큐, 잠금, perform 상태 전이, 재생 타임라인 계산). 통합 테스트는 `@Tag("integration")` 으로 분리하고, 싱글턴 Testcontainers(PostgreSQL) + 운영과 같은 Flyway + 테스트 간 `DatabaseCleaner`. `[pfplay-platform ADR-007]`
  - `DatabaseCleaner` 는 테스트마다 `loft` 표를 비운 뒤 **Flyway 가 시드한 행(작업실 2층, 공개 작업실 등)을 되살린다**: 마이그레이션 직후 한 번 비어 있지 않은 표를 `loft_seed` 스키마로 복사해 두고 거기서 다시 넣는다(판정 R21). IT 에서 시드 SQL 을 손으로 넣지 않는다. 커밋 후 이벤트는 모든 IT 컨텍스트에 있는 `support.CommittedEventRecorder` 로 본다(새 `@Import` 로 컨텍스트를 늘리지 않는다, KI-008).
  - 통합 테스트는 `com.jeeklee.loft.support.IntegrationTest` 메타 어노테이션을 붙인다(`@SpringBootTest(RANDOM_PORT)` + `@Tag("integration")` + Testcontainers 설정). 이름은 `*IT.java`.
  - 테스트 위치: Spring 컨텍스트가 필요한 테스트(`@IntegrationTest`, `@WebMvcTest`)와 IT 하네스(`support/*`)·ArchUnit 은 `runnable/server` 에(부팅 클래스가 거기 있다). Spring 없이 도는 테스트는 그 코드의 모듈에. BC 의 테스트용 대역(예: identity 의 `InMemoryUserRepository`, `IdentityFixtures`, `IdentityTestConfig`)은 `<bc>-api` 의 `java-test-fixtures`(`src/testFixtures`)에 두고 `runnable:server` 가 `testImplementation(testFixtures(...))` 로 쓴다. ArchUnit 은 test fixture 를 운영 코드로 가져오지 않는다.
- ArchUnit 은 레이어, BC 경계, enum 저장 방식, 엔티티 캡슐화 같은 규약까지 검사한다. 규칙은 `runnable/server/src/test/java/com/jeeklee/loft/architecture/ArchitectureRules.java`.

## 경로와 명령 (`apps/server` 에서 실행, 2026-11-04 `main` 에서 실행 확인)

| 무엇 | 경로·명령 |
|---|---|
| 패키지 루트 / Gradle group | `com.jeeklee.loft` |
| 마이그레이션 | `apps/server/shared/setting/database/src/main/resources/db/migration` |
| 서버 jar | `apps/server/runnable/server/build/libs/loft-server-<version>.jar` (`./gradlew :runnable:server:bootJar`) |
| Gradle 루트 | `apps/server` (`rootProject.name = "loft-server"`) |
| 진입점 | `apps/server/runnable/server/src/main/java/com/jeeklee/loft/api/LoftApplication.java` |
| 설정 | `apps/server/runnable/server/src/main/resources/application.yml` (DB 는 `LOFT_DB_URL/USER/PASSWORD`) |
| 빌드 + 단위 테스트 + 포맷·정적 검사 | `cd apps/server && ./gradlew build` |
| 포맷 검사 / 자동 수정 | `./gradlew spotlessCheck` / `./gradlew spotlessApply` |
| 모듈 단위 테스트 | `./gradlew :shared:kernel:test`, `./gradlew :identity:identity-domain:test`, `./gradlew :identity:identity-api:test`, `./gradlew :runnable:server:test` |
| 통합 테스트 (Docker 필요) | `./gradlew :runnable:server:integrationTest` |
| 아키텍처 테스트 | `./gradlew :runnable:server:test --tests '*Architecture*'` |
| merge 전 전체 검사(CI `server` 잡과 같음. CI 는 모든 마일스톤(M6) 이후까지 꺼 둠, `docs/TECH_DEBT.md` TD-002) | `./gradlew build integrationTest` |
| 로컬 실행 | 루트에서 `pnpm dev:infra` 후 `./gradlew :runnable:server:bootRun` (또는 루트 `pnpm dev`) |
| 라이브 e2e(서버 jar + 임시 PostgreSQL + Playwright, `e2e` 프로필) | 루트에서 `corepack pnpm e2e:live` |
| 월드 부하 스모크(서버 jar `dev` 프로필 + 임시 PostgreSQL + 가짜 클라이언트 50개, 손으로 실행) | 루트에서 `corepack pnpm load:smoke` (`docs/load-smoke.md`) |
| 월드 액터 명령 시간 | `dev` 프로필 `/actuator/metrics/loft.world.command?tag=command:Tick` (`.percentile` + `phi`) |

## 참고 문서

- `docs/CONTEXT_MAP.md` — BC 목록과 허용 의존 방향(ArchUnit 허용 목록의 출처), 공유 커널 절, "BC 가 아닌 최상위 패키지" 절
- `docs/NAMING.md` — 이름 규칙
- `docs/KNOWN_ISSUES.md` — 코드만 봐서는 안 보이는 함정과 근거 파일
- `docs/TECH_DEBT.md` — TD-002: CI 를 모든 마일스톤(M6) 이후까지 꺼 둠
- `docs/adr/0011-per-bc-modules-connectors-pattern.md`(모듈 구조, ADR-0001 대체), `0002-single-instance-in-memory-authority.md`, `0003-no-outbox-in-v1.md`, `0009-identity-sessions-and-login.md`, `0010-world-actor-and-ticks.md`(월드 액터)

## M23 StudioEvent 시계 (R30)

일정·정리·초대 제한은 주입한 `Clock`을 쓴다. live e2e의 가변 시계는 **studio 이벤트 전용**이며 전역 Clock을 바꾸지 않는다. `e2e` 프로필에서만 `POST /api/admin/e2e/gathering-clock` 루프백 제어 경로를 등록하고 앞으로만 이동·테스트별 초기화를 지원한다. prod에서는 시계 제어 bean과 MVC 경로가 모두 없어야 한다(`StudioEventClockProfileTest`). 사용법은 `apps/web/e2e/live/README.md`를 따른다.


## PostgreSQL advisory locks (ADR-0038)

`shared.lock.AdvisoryLock` + `LockNamespace`는 JDK-only `shared:kernel`의 선언이다. `shared:support:concurrency` → `shared:setting:database`·`shared:kernel` 의존을 허용하며 `shared.support.concurrency`의 `AdvisoryLockAspect`·`PgAdvisoryLocks`·설정은 기술 인프라다(`shared.setting.storage`처럼 infra/조립 루트만 참조). 커널 패키지/클래스패스 검사에서 이 인프라 패키지는 제외한다. Spring/SpEL은 concurrency 모듈에만 둔다.

기존 트랜잭션 안에서 public bean 메서드에 `@AdvisoryLock(namespace = ..., key = "#owner.value()")`를 쓴다. 트랜잭션 advice → lock advice 순서를 명시하고 활성 트랜잭션이 없으면 즉시 실패한다. 키는 PostgreSQL `hashtextextended(namespace + ':' + key, 0)` bigint 하나이며 namespace는 `upload-owner`·`social`·`block`·`message-user`·`studio-event`다. 여러 쪽지 사용자는 계산된 bigint 오름차순(ADR-0030), 이벤트는 client → owner(조건부) → venue 순서다. SQL은 `PgAdvisoryLocks`에만 두고 앱은 annotation 또는 기존 포트를 쓴다. 업로드는 `UploadTrackTransactions`의 다섯 owner 쓰기 단계에 같은 위치의 annotation을 쓴다.

## Facade + `*Transactions` (ADR-0038)

느린 I/O·반복·메모리 잠금과 DB 단계를 섞는 `*Service`는 orchestration facade로 두고,
같은 BC `application.service`의 주입받은 `*Transactions` public `@Transactional` 메서드를 호출한다.
한 메서드가 한 트랜잭션이며 기존 propagation/readOnly/순서/경계를 그대로 유지한다. 이 bean은
단계의 비즈니스 규칙과 포트를 담는 앱 서비스다. API/infra/다른 BC에서 참조하지 않는다(ArchUnit).
자기 호출로 advice를 기대하지 않는다. 단일 tx로 충분한 기존 `*Service`는 그대로 유지한다.
업로드 일곱 단계는 REQUIRES_NEW(저널 record·실패 discard 포함), studio door/design/분양 lock은 REQUIRED다.
PUT·정리·hash와 메모리 잠금의 기존 경계를 보존한다: 업로드 PUT은 밖, door photo PUT은 안,
design facade monitor는 proxy 호출과 commit callback 바깥이다. quota는 repository 생존 검사보다 먼저다.
Retention facade는 500행 × 최대 200 batch 반복과 logging을 유지하고 `*RetentionTransactions`의
REQUIRES_NEW batch 메서드를 부른다. changes는 afterCommit의 기존 delivery 잠금 안에서
`MessageChangesTransactions` / `NotificationChangesTransactions`의 REQUIRES_NEW readOnly 메서드를
부르며 push도 그 안에 남긴다. 초대는 `StudioEventInvitationTransactions.deliver`가 수신자별
REQUIRES_NEW이며 lockUsers·정책·저장·이벤트 순서를 유지한다. 중간 실패는 앞선 commit을 되돌리지 않는다.
`PlaybackChannelTransactions.apply` / `read`는 REQUIRES_NEW(read는 readOnly) generic callback이다.
엔진 slot 잠금 → proxy/DB tx → commit → 메모리·timer·push → slot 해제 순서를 유지한다.
reconciler page 조회만 REQUIRED readOnly이며 studio 조회·clear는 page tx 밖이다.
모든 BC app에서 TransactionTemplate·TransactionOperations·PlatformTransactionManager 참조를 금지한다(ArchUnit).
테스트 fixture는 새 bean을 만들며 tx 검증이 필요하면 실제 annotation advice proxy를 쓴다.

## Application layout (ADR-0040)

Use `application.service` for Spring beans and package-private helpers, `dto` for service/port/DAO data carriers (including sealed results and caller contexts), `enums` for app enums and `exception` for app exceptions. `port`, `repository` and `dao` are interface-only; `event` retains event records. All nested types remain with their owner; placement rules apply to top-level types only. World alone keeps its non-Spring actor engine in `application.actor`, with `WorldActor` the only public top-level type. Root `*Feature` constants classes are no longer allowed (ADR-0042). ArchUnit enforces this layout.

The service bean rule recognizes stereotypes and production `@Bean` return types. Its sole public non-bean exception is `playback.application.service.StudioSignDebouncer`, constructed by playback-infra `WorldStudioSigns`.


## API layout (ADR-0045)

Within `<bc>.api`, use `api` for OpenAPI `*Api` interfaces, `controller` for `*Controller` and controller-only helpers, `request` for requests/forms and request holders, `response` for responses/views and response holders, and `config` for configuration/properties. Keep helpers next to their users with existing package-private access; nested types stay with their owner. The only production feature exceptions are identity `security` (including SecurityConfig), `session`, `dev`, and studio `e2e`; world has no API classes. Add `@NullMarked` package-info to new packages. `ArchitectureRules.API_LAYOUT` enforces placement. Keep HTTP annotations/simple names and generated OpenAPI/schema bytes unchanged when moving types; update slice test imports and any explicit springdoc package scans.

## Bean style (ADR-0041)

Application service beans use `@Service`; constructor dependencies are `private final` fields with `@RequiredArgsConstructor`. Main code must not use `@Autowired`, setter/field injection or test-seam constructors. Factories supply derived dependencies; lifecycle hooks register callbacks after injection. `Qualifier` and `Value` are copied to Lombok constructor parameters. Keep profile restrictions and proxy boundaries. Named exceptions and rule boundaries are maintained in the [architecture exceptions register](../../../docs/ARCHITECTURE_EXCEPTIONS.md).


공유 기술 모듈 배치는 [ADR-0043](../../../docs/adr/0043-shared-layout-setting-vs-support.md)를 따른다: `shared/setting/storage`는 저장소 설정·수명주기, `shared/support/concurrency`는 advisory-lock 구현이다. `setting:*`는 kernel·다른 setting에, `support:*`는 kernel·setting에만 의존한다. BC infra와 조립 루트만 이 기술 모듈을 사용한다.


### Caller and authority surface (ADR-0047)

BC API handlers use `@CurrentUserId String callerId` from `shared.support.security.annotation`; subject ids keep their own names. `UserPrincipal.getUserId()` is the identity id, never the provider subject. ADR-0049: identity/studio/social/notification/moderation/bulletin/playback/track/voice/world APIs pass raw ids and enum Strings or app DTOs; application services parse domain ids with their own factories and preserve malformed-id errors and own validation/error-code policies. API `*Ids` and caller-to-domain helpers belong in application services. Domain enums use `of(String)`; response enum names are Strings with explicit `@Schema(allowableValues)` verified by `EnumSchemaContractTest`. Springdoc ignores CurrentUserId. Admin-only controllers use class-level `@RequireAuthority(Authority.ADMIN)`; mixed controllers guard only admin methods. The aspect requires both session ROLE_ADMIN and the identity AuthorityVerifier current stored role (KI-005). `/api/admin/**` remains authenticated in the chain.

`:shared:support:security` may depend only on kernel/setting, and BC API modules plus runnable may consume it. Other technical shared-module restrictions remain unchanged. Generic security handlers and CSRF configuration live in support/security; identity retains OIDC/session/onboarding composition. See [ADR-0047](../../../docs/adr/0047-support-security-caller-and-authority-annotations.md).

ADR-0049 rollout: `identity`, `studio`, `social`, `notification`, `moderation`, `bulletin`, `playback`, `track`, `voice`, `world` app modules use `implementation` for their own domain. Their production APIs may depend only on app DTOs/primitives; the Gradle/ArchUnit `API_DOMAIN_FREE_CONTEXTS` lists define the current enforced scope. The runnable realtime adapter declares its domain dependencies explicitly.

## Null-marked packages (ADR-0050)

Every production package under `com.jeeklee.loft` needs its own `package-info.java` with `@NullMarked` and an `org.jspecify.annotations.NullMarked` import; parent defaults do not cover subpackages. `PACKAGES_ARE_NULL_MARKED` enforces class-bearing packages; `ArchitectureTest.productionSourcePackagesAreNullMarked` also checks package-info-only source directories across contexts, shared and runnable modules. Generated protocol code is excluded; keep generated QueryDSL sources under build output.
