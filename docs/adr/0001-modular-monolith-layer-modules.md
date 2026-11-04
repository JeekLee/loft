# ADR-0001: 모듈러 모놀리스 — 레이어 모듈 4개 + 공유 커널 모듈 + BC 패키지

- Status: Superseded by ADR-0011 (2026-11-04). 이전: Accepted (2026-11-04), 개정 2026-11-04(공유 커널을 별도 모듈로 분리; 모듈 이름에서 `loft-` 접두사 제거)
- 참고: 본문의 패키지 이름은 ADR-0011 의 패키지 루트 변경(`com.jeeklee.loft`)에 맞춰 고쳤다. 모듈 구조는 ADR-0011 을 본다.
- 근거: 설계 문서 §10.1, §14.3

## Context

Loft 는 혼자 만드는 프로젝트다. 범위와 운영 부담이 작아야 한다(§2). 그렇다고 경계 없이 한 덩어리로 쓰면 도메인 모델에 프레임워크가 스며들고, 바운디드 컨텍스트(BC) 사이 의존이 엉킨다.

- 레이어 방향을 문서로만 정하면 지켜지지 않는다. 규칙은 가능한 한 도구로 강제해야 한다. `[pfplay-web: FSD 위반 누적, 토큰 우회]`
- BC 마다 ArchUnit 규칙을 손으로 나열하면 새 BC 를 추가할 때 누락된다. `[pfplay-platform: 수동 나열로 누락]`
- 도메인 = JPA 엔티티 구조는 이중 ID 같은 문제를 만들었다. `[pfplay-platform: *Data 이중 ID 문제]`

## Decision

- 백엔드(`apps/server`)는 **모듈러 모놀리스**다. Gradle 모듈은 레이어 모듈 4개 + 공유 커널 모듈 1개:
  - `shared-kernel`: 모든 BC 가 쓰는 공통 원시 타입(에러 모델, ID·값 객체 기반 타입)만. 패키지는 `com.jeeklee.loft.shared..`. 허용 의존성은 **JDK, Lombok, JSpecify(널 어노테이션, 컨벤션 `loft.java-conventions` 가 모든 모듈에 넣는다)뿐**이다(`spring-*`, `jakarta.*`, Jackson 금지). 어떤 loft 모듈에도 의존하지 않는다. 비즈니스 로직은 두지 않는다. `[playground: 공유 커널 별도 모듈]`
  - `domain`: 순수 Java 도메인 모델. 허용 의존성은 `shared-kernel`, JDK, Lombok, `spring-context`(상태 없는 도메인 서비스의 `@Service` 전용)뿐이다.
  - `app`: 유스케이스와 포트. `domain`, `shared-kernel`, `spring-context`, `spring-tx`, Lombok 만 허용.
  - `api`: 웹·WebSocket 진입점과 부팅. `app`, `domain`, `shared-kernel` 에 의존하고 `infra` 는 `runtimeOnly` 로만 둔다.
  - `infra`: `app` 포트를 구현하는 말단(JPA 엔티티, 매퍼, 외부 연동). `app`, `domain`, `shared-kernel` 에 의존. 레포 루트 `infra/`(배포)와는 다른 것이다.
- 모듈 디렉터리·Gradle 경로에는 `loft-` 접두사를 붙이지 않는다(`apps/server` 안에 서버 앱이 하나뿐이라 경로만 길어진다, `:runnable:server:bootRun`). 산출 jar 이름만 `base.archivesName = "loft-<module>"`(컨벤션 `loft.java-conventions`)로 구분한다. Java 패키지(`com.jeeklee.loft..`)와 컨벤션 플러그인 id(`loft.*`)는 그대로다.
- 방향: `api → app → domain`, `infra → app, domain`, 네 레이어 모듈 모두 `→ shared-kernel`(`domain`·`app` 은 공개 API 에 드러나므로 `api` 스코프). 역방향 import 는 **컴파일되지 않아야** 한다(모듈별 허용 의존성 고정). `[playground ADR-02]`
- 공유 커널의 독립성은 세 겹으로 막는다: Gradle 컨벤션 `loft.shared-kernel`(Spring·Jakarta·Jackson 제외, loft 모듈 의존 시 빌드 실패), 클래스패스 테스트(`SharedKernelClasspathTest`), ArchUnit `SHARED_KERNEL_IS_INDEPENDENT`(BC·`api`·`protocol`·프레임워크 패키지 의존 금지).
- 레이어 모듈 안에서 BC 를 패키지로 나눈다: `com.jeeklee.loft.<bc>.(domain|application|api|infrastructure)..`. BC 목록과 허용 의존 방향은 `docs/CONTEXT_MAP.md` 가 유일한 출처다.
- BC 간 의존은 ArchUnit **일반 규칙**(BC 슬라이스 + CONTEXT_MAP 허용 목록)으로 강제한다. 슬라이스는 CONTEXT_MAP 의 **8개 BC 패키지 + `shared`** 만 잡는다. 최상위 `com.jeeklee.loft.api`(조립 루트, 실시간 어댑터)와 `com.jeeklee.loft.protocol`(생성 코드)은 BC 가 아니라서 슬라이스에서 뺀다. 의존 규칙은 `docs/CONTEXT_MAP.md` 의 "BC 가 아닌 최상위 패키지" 절을 따른다. BC 마다 규칙을 손으로 나열하지 않는다.
- BC 간 호출은 호출하는 쪽 BC 가 자기 용어로 정의한 포트를 통한다. `[pfplay-platform ADR-005]`
- 애그리거트 간 참조는 BC 별 ID 값 객체로만 한다. BC 를 넘는 FK 는 없다. `[pfplay-platform ADR-003]`
- JPA 엔티티는 `infra` 에 따로 두고 손으로 쓴 매퍼로 변환한다.

## Consequences

- 레이어 위반과 공유 커널의 프레임워크 의존은 컴파일 에러, BC 위반은 ArchUnit 테스트 실패로 잡힌다. 둘 다 `./gradlew build` 에서 실패하므로 merge 를 막는다(CI 가 켜져 있으면 CI 에서, 모든 마일스톤(M6) 이후까지 CI 를 꺼 둔 동안(TD-002)은 merge 전 로컬 검증에서).
- 새 BC 를 추가하거나 의존 방향을 바꾸려면 `docs/CONTEXT_MAP.md` 를 먼저 고친다. ArchUnit 허용 목록이 그 표를 따른다.
- 도메인과 영속 모델이 분리되어 매퍼 코드가 늘어난다. 그 대가로 도메인 테스트는 Spring 없이 돈다.
- 배포 단위는 하나라서 운영 부담은 단일 서비스와 같다. 나중에 서비스를 쪼갤 일이 생기면 BC 경계가 절단선이 된다.
