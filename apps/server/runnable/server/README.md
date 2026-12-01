# runnable:server

Loft의 실행 가능한 Spring Boot composition root입니다. 각 BC의 API와 공유 기술 모듈을 구성하고 모든 BC infra를 `runtimeOnly`로 조립합니다. production 소스는 BC app/domain/infra 내부를 호출하지 않으며 공통 오류 응답과 설정을 맡습니다. 이 경계는 `COMPOSITION_ROOT_USES_NO_BC_INTERNALS` ArchUnit 규칙으로 검사합니다.

## 시작할 때 조립하는 것

BC API는 진입점을, infra는 app 포트의 구현을 제공합니다. 다음은 실행 jar가 이 부품을 어떻게 모으는지 보여 줍니다.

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

BC 사이의 업무 호출은 API 경계를 사용하며 runnable이 직접 업무를 중개하지 않습니다. 선언된 Gradle 의존 가운데 테스트·기존 구성을 위한 app/domain 간선은 source 접근 권한을 뜻하지 않습니다.

## 실행과 프로필

| 프로필 | 용도 |
|---|---|
| 기본 | 운영용 기본 설정, Google·DB·LiveKit·JWT 설정 필요, dev login과 Swagger 비활성 |
| `dev` | 로컬 개발, 개발 로그인, Swagger / OpenAPI, metrics·info 노출 |
| `e2e` | 임시 인프라를 쓰는 live e2e와 개발 로그인 |

설정 원본은 [application.yml](src/main/resources/application.yml), [application-dev.yml](src/main/resources/application-dev.yml), [application-e2e.yml](src/main/resources/application-e2e.yml)입니다. 로컬에서는 저장소 루트의 `corepack pnpm dev:server`가 `infra/.env`를 읽고 `dev`를 활성화합니다([개발 안내](../../../../docs/development.md)).

## 설정 경계

- `spring.datasource`, Flyway와 `loft` schema: 영속 데이터와 전역 migration history. JPA는 schema를 생성하지 않고 검증합니다.
- `LOFT_JWT_ACTIVE_*`·`LOFT_JWT_PREVIOUS_*`: active signing key와 optional previous verification key. identity가 발급하고 support/security가 검증합니다.
- `loft.redis`: OAuth·refresh 상태 연결. Redis repository 자동 생성은 사용하지 않습니다.
- `loft.voice.livekit`: 브라우저 연결 URL·서버 API·키, 모든 프로필에서 필수 값 검사.
- `loft.storage`: local / OCI adapter 선택, local 파일과 signed read URL 또는 OCI object 접근.
- `loft.realtime`, `loft.world`: origin·송수신 예산, actor 용량·grace·resync 기준.
- `loft.events`: outbox dispatcher·lease·재시도·보관 정책.

값은 환경 변수로 주입합니다. 전체 변수 이름·기본값은 위 `application*.yml`과 검증 코드가 기준입니다. [.env.example](../../../../infra/.env.example)은 로컬 실행에 필요한 최소 설정을 제공합니다. signing key·인증 cookie·실제 사용자 데이터를 로그에 남기지 않습니다.

## 상태 확인

`/actuator/health`와 liveness/readiness probe를 제공합니다. readiness에는 integration event 상태가 포함됩니다. Redis와 storage는 별도 health group을 갖습니다. Redis 장애를 프로세스 생존 여부와 섞지 않으며 상세 상태는 기본적으로 숨깁니다. poison event backlog는 DEGRADED, dispatcher/DB 장애는 DOWN에 영향을 줍니다([event 안내](../../shared/support/event/README.md)).

## 공개 API 계약

`dev`에서 `/v3/api-docs`, `/swagger-ui.html`을 제공합니다. `/api/dev/**`는 공개 계약에서 제외합니다. [openapi/loft-api.json](openapi/loft-api.json)을 커밋하고 웹 타입은 이 파일에서 생성합니다.

서버 디렉터리에서:

```sh
./gradlew :runnable:server:openApiSpec
./gradlew :runnable:server:integrationTest --tests '*OpenApiDevIT'
```

첫 명령은 Testcontainers 기반 테스트로 계약 파일을 갱신합니다. 이어 저장소 루트에서 `corepack pnpm --filter @loft/web gen:api`를 실행합니다. `OpenApiDevIT`와 웹 schema 비교가 누락된 갱신을 검출합니다. [build.gradle.kts](build.gradle.kts)에 계약 파일을 테스트 input으로 선언해 캐시가 변경을 가리지 않게 합니다.

## 검증

[src/test](src/test)는 API·보안·실시간 composition·이벤트 계약·DB migration의 실제 조립을 검사합니다. 단위·ArchUnit과 Testcontainers 통합 테스트 명령은 [Server README](../../README.md), 인증 결정은 [ADR-0053](../../../../docs/adr/0053-jwt-verification-and-identity-issuance.md)을 참조합니다.

## 환경 변수의 출발점

값은 무시되는 환경 파일이나 실행 환경에서 주입합니다. 아래는 이름만 정리한 표이며 전체 timeout·budget 설정은 `application*.yml`을 확인합니다.

| 영역 | 주요 환경 변수 |
|---|---|
| DB | `LOFT_DB_URL`, `LOFT_DB_USER`, `LOFT_DB_PASSWORD` |
| Google | `LOFT_GOOGLE_CLIENT_ID`, `LOFT_GOOGLE_CLIENT_SECRET` |
| JWT | `LOFT_JWT_ACTIVE_KID`, `LOFT_JWT_ACTIVE_SECRET_B64`, `LOFT_JWT_PREVIOUS_KID`, `LOFT_JWT_PREVIOUS_SECRET_B64` |
| Redis | `LOFT_REDIS_HOST`, `LOFT_REDIS_PORT`, `LOFT_REDIS_PASSWORD` |
| LiveKit | `LOFT_VOICE_LIVEKIT_URL`, `LOFT_VOICE_LIVEKIT_API_URL`, `LOFT_VOICE_LIVEKIT_API_KEY`, `LOFT_VOICE_LIVEKIT_API_SECRET` |
| Storage | `LOFT_STORAGE_KIND`, `LOFT_STORAGE_LOCAL_DIR`, `LOFT_STORAGE_LOCAL_SECRET`, `LOFT_STORAGE_OCI_NAMESPACE`, `LOFT_STORAGE_OCI_BUCKET`, `LOFT_STORAGE_OCI_REGION` |
| 입장 origin / 관리자 초기화 | `LOFT_WS_ALLOWED_ORIGINS`, `LOFT_ADMIN_BOOTSTRAP_EMAIL` |

## 실행 이미지

[서버 Dockerfile](../../Dockerfile)은 저장소 루트를 build context로 사용합니다. protobuf 원본, 아바타 manifest·palette와 지도도 함께 복사해 `:runnable:server:bootJar`를 만들고, JRE 21 image에서 전용 비특권 사용자로 실행합니다. container port는 8080입니다.

로컬에서 image 조립을 살펴보려면 저장소 루트에서 `docker build -f apps/server/Dockerfile .`를 사용합니다. image build는 테스트 통과를 대체하지 않습니다. Docker build context에서 docs를 제외하므로 Context Map 검증을 생략하는 property는 Dockerfile 안의 빌드에만 적용하며 로컬·검증 명령에는 붙이지 않습니다.
