# Loft Server

Java 21·Spring Boot 기반 modular monolith입니다. bounded context(BC)마다 api, app, domain, infra 네 Gradle project로 나누고, 실행 jar는 `runnable:server`에서 조립합니다. 전체 구조는 [루트 README의 아키텍처](../../README.md#아키텍처)와 [Context Map](../../docs/CONTEXT_MAP.md)에 있습니다.

## 프로젝트 구조

| 디렉터리 | Gradle path / 역할 |
|---|---|
| `contexts/<bc>/<bc>-api` | `:<bc>:<bc>-api` — inbound adapter, 다른 BC에 공개하는 internal API |
| `contexts/<bc>/<bc>-app` | `:<bc>:<bc>-app` — use case와 port |
| `contexts/<bc>/<bc>-domain` | `:<bc>:<bc>-domain` — domain model과 규칙 |
| `contexts/<bc>/<bc>-infra` | `:<bc>:<bc>-infra` — persistence·외부 시스템 adapter |
| [shared](shared/README.md) | `:shared:*` — kernel, setting, support |
| [runnable/server](runnable/server/README.md) | `:runnable:server` — Boot composition root |
| [buildSrc](buildSrc/src/main/kotlin) | convention plugin과 모듈 경계 검사 |
| [gradle/libs.versions.toml](gradle/libs.versions.toml) | 서버 dependency version catalog |

`contexts/`는 디렉터리 경로일 뿐입니다. [settings.gradle.kts](settings.gradle.kts)에서 project descriptor 경로를 바꾸기 때문에 Gradle 명령에는 `:contexts:`를 붙이지 않습니다.

## 모듈 구성

[settings.gradle.kts](settings.gradle.kts)에 등록된 project를 context별로 묶은 그림입니다. context 상자 하나가 `api / app / domain / infra` 네 project이고, 화살표는 runnable이 조립하는 대상입니다. 세부 compile 의존은 생략했습니다.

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

## Bounded Context

[identity](contexts/identity/README.md) · [world](contexts/world/README.md) · [social](contexts/social/README.md) · [studio](contexts/studio/README.md) · [playback](contexts/playback/README.md) · [track](contexts/track/README.md) · [voice](contexts/voice/README.md) · [notification](contexts/notification/README.md) · [moderation](contexts/moderation/README.md) · [bulletin](contexts/bulletin/README.md)

## 빌드와 테스트

`apps/server`에서 실행합니다. integration test에는 Docker가 필요합니다.

```sh
./gradlew build
./gradlew integrationTest
./gradlew :world:world-domain:test
./gradlew :runnable:server:test --tests '*ArchitectureTest'
./gradlew verifyProjectDependencyCycles
```

`test`는 JUnit `integration` tag가 붙은 테스트를 제외하고, `integrationTest`가 그 tag만 실행합니다. runnable의 Testcontainers harness는 PostgreSQL·Redis와 필요한 실제 adapter를 사용합니다. LiveKit integration test도 별도 container로 실행합니다. 이벤트 dispatch를 쓰는 테스트는 poller와 DB cleanup이 서로 간섭하지 않도록 dispatcher 설정을 명시합니다([ADR-0051](../../docs/adr/0051-name-based-integration-events.md)).

전체를 로컬에서 띄우려면 저장소 루트에서 `corepack pnpm dev:infra`, `corepack pnpm dev`를 실행합니다. 환경 변수와 JWT key 설정은 [개발 가이드](../../docs/development.md)에 있습니다.

## Convention plugin

| Plugin | 역할 |
|---|---|
| `loft.java-conventions` | Java 21 toolchain, Boot BOM, Lombok, JSpecify, Error Prone·NullAway, Spotless, JUnit |
| `loft.shared-kernel` / `loft.setting` | shared module 의존 규칙 |
| `loft.domain` / `loft.app` / `loft.infra` / `loft.bc-api` | layer별 classpath와 허용 의존 |
| `loft.boot` | 실행 jar, Boot plugin |
| `loft.module-boundaries` / `loft.layer-exclusions` | Context Map 기반 모듈 경계, layer별 금지 의존 |

ArchUnit은 package 경계, API shape, composition root 접근, null marking을 검사합니다. Gradle SCC 검사는 test/runtime을 포함한 모든 configuration에서 project cycle을 막습니다. 같은 BC의 infra를 api의 `runtimeOnly`로 끼워 넣지 않고 runnable에서 조립합니다. production 코드에 허용된 경계와 예전부터 남아 있는 Gradle 선언의 차이는 [Context Map](../../docs/CONTEXT_MAP.md)에 정리했습니다.

새 module을 추가할 때는 settings, convention plugin, Context Map을 함께 수정합니다. 관련 ADR은 [ADR-0011](../../docs/adr/0011-per-bc-modules-connectors-pattern.md), [ADR-0045](../../docs/adr/0045-api-layout.md), [ADR-0050](../../docs/adr/0050-null-marked-packages.md)입니다.

## ArchUnit 규칙

[ArchitectureRules](runnable/server/src/test/java/com/jeeklee/loft/architecture/ArchitectureRules.java)에 정의된 규칙입니다. 위반하면 테스트가 실패합니다.

| 규칙 | 막는 것 |
|---|---|
| `BC_SLICES_RESPECT_CONTEXT_MAP` | Context Map에 없는 BC 간 패키지 참조 |
| `DOMAIN_IS_FRAMEWORK_FREE` | domain으로 들어오는 framework 의존 |
| `APPLICATION_DOES_NOT_DEPEND_ON_INFRASTRUCTURE` | app → infra 참조 |
| `COMPOSITION_ROOT_USES_NO_BC_INTERNALS` | runnable production의 BC app/domain/infra 접근 |
| `SHARED_KERNEL_IS_INDEPENDENT` | kernel의 BC·기술 구현 의존 |
| `QUERYDSL_ONLY_IN_INFRASTRUCTURE` | infra 밖에서 QueryDSL 사용 |
| `API_LAYOUT` | inbound adapter의 package·역할 배치 위반 |
| `PACKAGES_ARE_NULL_MARKED` | package별 nullness 기본값 누락 |

각 규칙의 positive·negative fixture는 [ArchitectureRulesSelfTest](runnable/server/src/test/java/com/jeeklee/loft/architecture/ArchitectureRulesSelfTest.java)에서 검증합니다. Gradle module 규칙과 source package 검사는 서로 다른 수준의 누락을 잡습니다.
