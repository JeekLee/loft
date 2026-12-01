# Loft Server

Java 21·Spring Boot의 모듈러 모놀리스입니다. 각 bounded context(BC, 독립된 업무 경계)를 API, application, domain, infrastructure 네 Gradle project로 나누고, 실행 가능한 jar는 `runnable:server`에서 조립합니다. [루트 설계 소개](../../README.md)와 [Context Map](../../docs/CONTEXT_MAP.md)이 전체 경계를 설명합니다.

## 디렉터리와 project path

| 디렉터리 | Gradle path / 책임 |
|---|---|
| `contexts/<bc>/<bc>-api` | `:<bc>:<bc>-api` — 입력 adapter·공개 내부 계약 |
| `contexts/<bc>/<bc>-app` | `:<bc>:<bc>-app` — 유스케이스와 포트 |
| `contexts/<bc>/<bc>-domain` | `:<bc>:<bc>-domain` — 모델과 규칙 |
| `contexts/<bc>/<bc>-infra` | `:<bc>:<bc>-infra` — 저장·외부 시스템 adapter |
| [shared](shared/README.md) | `:shared:*` — 커널·설정·지원 구현 |
| [runnable/server](runnable/server/README.md) | `:runnable:server` — Boot composition root |
| [buildSrc](buildSrc/src/main/kotlin) | convention plugins와 경계 검증 |
| [gradle/libs.versions.toml](gradle/libs.versions.toml) | 서버 의존 버전 catalog |

`contexts/`는 물리 경로입니다. [settings.gradle.kts](settings.gradle.kts)가 project descriptor를 재배치하므로 Gradle 명령에 `:contexts:`를 넣지 않습니다.

## 등록된 모듈의 조립 구조

[settings.gradle.kts](settings.gradle.kts)의 project 등록을 context별로 묶어 그렸습니다. 각 context 상자는 `api / app / domain / infra` 네 project를 뜻하며 화살표는 runnable의 조립 대상을 나타냅니다. 세부 compile 의존 전체를 한 그림에 겹치지 않았습니다.

```mermaid
flowchart TD
    runnable["runnable:server"]
    shared["shared · kernel / protocol / setting / support"]
    runnable --> shared
    runnable --> bulletin["bulletin · api / app / domain / infra"]
    runnable --> identity["identity · api / app / domain / infra"]
    runnable --> moderation["moderation · api / app / domain / infra"]
    runnable --> notification["notification · api / app / domain / infra"]
    runnable --> playback["playback · api / app / domain / infra"]
    runnable --> social["social · api / app / domain / infra"]
    runnable --> studio["studio · api / app / domain / infra"]
    runnable --> track["track · api / app / domain / infra"]
    runnable --> voice["voice · api / app / domain / infra"]
    runnable --> world["world · api / app / domain / infra"]
```

## Context 안내

[identity](contexts/identity/README.md) · [world](contexts/world/README.md) · [social](contexts/social/README.md) · [studio](contexts/studio/README.md) · [playback](contexts/playback/README.md) · [track](contexts/track/README.md) · [voice](contexts/voice/README.md) · [notification](contexts/notification/README.md) · [moderation](contexts/moderation/README.md) · [bulletin](contexts/bulletin/README.md)

## 빌드와 검증

서버 디렉터리에서 실행합니다. integration tests에는 Docker가 필요합니다.

```sh
./gradlew build
./gradlew integrationTest
./gradlew :world:world-domain:test
./gradlew :runnable:server:test --tests '*ArchitectureTest'
./gradlew verifyProjectDependencyCycles
```

`test`는 JUnit `integration` tag를 제외하고 `integrationTest`가 해당 tag를 실행합니다. runnable의 Testcontainers harness는 PostgreSQL·Redis와 필요한 실제 adapter를 사용합니다. LiveKit 통합 검증도 별도 container로 실행합니다. 이벤트 dispatch를 쓰는 테스트는 poller와 DB cleanup의 간섭을 피하도록 dispatcher 설정을 명시합니다([ADR-0051](../../docs/adr/0051-name-based-integration-events.md)).

로컬 전체 실행은 저장소 루트에서 `corepack pnpm dev:infra`, `corepack pnpm dev`를 사용합니다. 환경 변수와 JWT 키는 [개발 안내](../../docs/development.md)에 있습니다.

## buildSrc 관례

| Plugin | 역할 |
|---|---|
| `loft.java-conventions` | Java 21 toolchain, Boot BOM, Lombok, JSpecify, Error Prone·NullAway, Spotless, JUnit |
| `loft.shared-kernel` / `loft.setting` | 공유 모듈 의존 규칙 |
| `loft.domain` / `loft.app` / `loft.infra` / `loft.bc-api` | 계층별 classpath와 허용 의존 |
| `loft.boot` | 실행 jar와 Boot plugin |
| `loft.module-boundaries` / `loft.layer-exclusions` | Context Map 기반 모듈 경계·금지 기술 의존 |

ArchUnit은 패키지 경계·API shape·composition root 접근·null marking을 검사합니다. Gradle의 SCC 검사는 test/runtime을 포함한 모든 configuration의 project cycle을 거부합니다. 같은 BC의 infra를 API의 `runtimeOnly`로 숨겨 넣지 않고 runnable에서 조립합니다. production 소스의 허용 경계와 오래 남은 Gradle 선언의 차이는 [Context Map](../../docs/CONTEXT_MAP.md)에 명시되어 있습니다.

새 모듈을 추가할 때는 settings·convention plugin·Context Map을 함께 확인합니다. 설계 이유는 [ADR-0011](../../docs/adr/0011-per-bc-modules-connectors-pattern.md), [ADR-0045](../../docs/adr/0045-api-layout.md), [ADR-0050](../../docs/adr/0050-null-marked-packages.md)을 참조합니다.

## 경계를 실패시키는 규칙

[ArchitectureRules](runnable/server/src/test/java/com/jeeklee/loft/architecture/ArchitectureRules.java)의 규칙은 diagram을 설명에만 남기지 않습니다.

| 규칙 | 검사하는 경계 |
|---|---|
| `BC_SLICES_RESPECT_CONTEXT_MAP` | Context Map에 없는 BC 간 패키지 참조 |
| `DOMAIN_IS_FRAMEWORK_FREE` | domain으로 들어오는 framework 의존 |
| `APPLICATION_DOES_NOT_DEPEND_ON_INFRASTRUCTURE` | app → infra 참조 |
| `COMPOSITION_ROOT_USES_NO_BC_INTERNALS` | runnable production의 BC app/domain/infra 접근 |
| `SHARED_KERNEL_IS_INDEPENDENT` | kernel의 BC·기술 구현 의존 |
| `QUERYDSL_ONLY_IN_INFRASTRUCTURE` | QueryDSL이 infra 밖으로 새는 접근 |
| `API_LAYOUT` | 공개 입력 adapter의 package·역할 배치 |
| `PACKAGES_ARE_NULL_MARKED` | package별 nullness 기본값 누락 |

각 rule의 positive·negative fixture는 [ArchitectureRulesSelfTest](runnable/server/src/test/java/com/jeeklee/loft/architecture/ArchitectureRulesSelfTest.java)로 확인합니다. Gradle 모듈 규칙과 source package 검사는 서로 다른 층의 누락을 잡습니다.
