# runnable:server

Spring Boot 실행 jar를 만드는 composition root입니다. 각 BC의 api와 shared module을 구성하고, 모든 BC infra를 `runtimeOnly`로 조립합니다. 공통 오류 응답과 설정도 여기 있습니다. production 코드는 BC의 app/domain/infra를 호출하지 않으며, `COMPOSITION_ROOT_USES_NO_BC_INTERNALS` ArchUnit 규칙으로 검사합니다.

## 조립 구조

BC api는 진입점을, infra는 app port 구현을 제공합니다.

```mermaid
flowchart LR
    Boot["Boot / configuration"] --> API["BC API beans"]
    Boot --> Infra["BC infra · runtimeOnly"]
    Infra --> App["BC app ports"]
    API --> App
    Boot --> Security["JWT / HTTP security / WS hooks"]
    Boot --> Events["event registry / dispatcher"]
    Boot --> Data["DataSource / Flyway / Redis"]
    Boot --> Storage["local / OCI storage"]
```

BC 간 호출은 api 경계를 거치고, runnable이 중간에서 업무 로직을 처리하지 않습니다. Gradle에 선언된 app/domain 의존 중 테스트나 기존 구성 때문에 남은 것은 source에서 접근해도 된다는 뜻이 아닙니다.

## Profile

| Profile | 용도 |
|---|---|
| 기본 | 운영. Google·DB·LiveKit·JWT 설정 필수, dev login과 Swagger 비활성 |
| `dev` | 로컬 개발. dev login, Swagger / OpenAPI, metrics·info 노출 |
| `e2e` | 임시 인프라를 쓰는 live e2e. dev login 사용 |

설정 파일은 [application.yml](src/main/resources/application.yml), [application-dev.yml](src/main/resources/application-dev.yml), [application-e2e.yml](src/main/resources/application-e2e.yml)입니다. 로컬에서는 저장소 루트에서 `corepack pnpm dev:server`를 실행하면 `infra/.env`를 읽고 `dev` profile로 뜹니다([개발 가이드](../../../../docs/development.md)).

## 설정

- `spring.datasource`, Flyway, `loft` schema: 영속 데이터와 전역 migration history. JPA는 schema를 생성하지 않고 검증만 함
- `LOFT_JWT_ACTIVE_*`·`LOFT_JWT_PREVIOUS_*`: active signing key와 optional previous verification key. 발급은 identity, 검증은 support/security
- `loft.redis`: OAuth·refresh 상태 저장용 연결. Redis repository 자동 생성은 사용하지 않음
- `loft.voice.livekit`: 브라우저 연결 URL, 서버 API, key. 모든 profile에서 필수 값 검사
- `loft.storage`: local / OCI adapter 선택. local 파일과 signed read URL, 또는 OCI object 접근
- `loft.realtime`, `loft.world`: origin, 송수신 budget, actor 용량·grace·resync 기준
- `loft.events`: outbox dispatcher, lease, 재시도, 보관 정책

값은 환경 변수로 주입합니다. 전체 변수 이름과 기본값은 `application*.yml`과 검증 코드가 기준입니다. 로컬 실행에 필요한 최소 설정은 [.env.example](../../../../infra/.env.example)에 있습니다. signing key, 인증 cookie, 실제 사용자 데이터는 로그에 남기지 않습니다.

## Health check

`/actuator/health`와 liveness/readiness probe를 제공합니다.

- readiness에 integration event 상태가 포함됨
- Redis와 storage는 별도 health group. Redis 장애는 프로세스 liveness와 분리
- 상세 상태는 기본적으로 숨김
- poison event backlog는 DEGRADED, dispatcher/DB 장애는 DOWN에 반영([support/event](../../shared/support/event/README.md))

## OpenAPI

`dev` profile에서 `/v3/api-docs`, `/swagger-ui.html`을 제공합니다. `/api/dev/**`는 공개 계약에서 빠집니다. [openapi/loft-api.json](openapi/loft-api.json)을 커밋해 두고, 웹 타입은 이 파일에서 생성합니다.

`apps/server`에서 실행합니다.

```sh
./gradlew :runnable:server:openApiSpec
./gradlew :runnable:server:integrationTest --tests '*OpenApiDevIT'
```

첫 번째 명령은 Testcontainers 기반 테스트로 계약 파일을 다시 만듭니다. 그다음 저장소 루트에서 `corepack pnpm --filter @loft/web gen:api`를 실행합니다. 갱신을 빠뜨리면 `OpenApiDevIT`와 웹 schema 비교 테스트가 실패합니다. [build.gradle.kts](build.gradle.kts)에서 계약 파일을 테스트 input으로 선언해 Gradle cache 때문에 변경이 무시되지 않게 했습니다.

## 테스트

[src/test](src/test)는 API, security, 실시간 composition, 이벤트 계약, DB migration이 실제로 조립된 상태를 검사합니다. 단위·ArchUnit·Testcontainers integration test 명령은 [Server README](../../README.md)에, 인증 설계는 [ADR-0053](../../../../docs/adr/0053-jwt-verification-and-identity-issuance.md)에 있습니다.

## 환경 변수

값은 git이 무시하는 env 파일이나 실행 환경에서 주입합니다. 아래 표는 주요 변수 이름만 정리한 것이고, timeout·budget 설정 전체는 `application*.yml`에 있습니다.

| 영역 | 변수 |
|---|---|
| DB | `LOFT_DB_URL`, `LOFT_DB_USER`, `LOFT_DB_PASSWORD` |
| Google | `LOFT_GOOGLE_CLIENT_ID`, `LOFT_GOOGLE_CLIENT_SECRET` |
| JWT | `LOFT_JWT_ACTIVE_KID`, `LOFT_JWT_ACTIVE_SECRET_B64`, `LOFT_JWT_PREVIOUS_KID`, `LOFT_JWT_PREVIOUS_SECRET_B64` |
| Redis | `LOFT_REDIS_HOST`, `LOFT_REDIS_PORT`, `LOFT_REDIS_PASSWORD` |
| LiveKit | `LOFT_VOICE_LIVEKIT_URL`, `LOFT_VOICE_LIVEKIT_API_URL`, `LOFT_VOICE_LIVEKIT_API_KEY`, `LOFT_VOICE_LIVEKIT_API_SECRET` |
| Storage | `LOFT_STORAGE_KIND`, `LOFT_STORAGE_LOCAL_DIR`, `LOFT_STORAGE_LOCAL_SECRET`, `LOFT_STORAGE_OCI_NAMESPACE`, `LOFT_STORAGE_OCI_BUCKET`, `LOFT_STORAGE_OCI_REGION` |
| WebSocket origin / 초기 관리자 | `LOFT_WS_ALLOWED_ORIGINS`, `LOFT_ADMIN_BOOTSTRAP_EMAIL` |

## Docker image

[서버 Dockerfile](../../Dockerfile)은 저장소 루트를 build context로 씁니다. protobuf 정의, 아바타 manifest·palette, 지도를 함께 복사해 `:runnable:server:bootJar`를 빌드하고, JRE 21 image에서 전용 non-root 사용자로 실행합니다. container port는 8080입니다.

로컬에서 image를 빌드하려면 저장소 루트에서 `docker build -f apps/server/Dockerfile .`를 실행합니다. image build가 성공해도 테스트를 대신하지는 않습니다. build context에서 docs를 제외하기 때문에 Dockerfile 안의 빌드에만 Context Map 검사를 건너뛰는 property를 붙입니다. 로컬 빌드나 테스트 명령에는 붙이지 않습니다.
