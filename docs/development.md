# 개발 가이드

Node 24+, Java 21, Docker, pnpm 10이 필요합니다. pnpm 버전은 루트 `package.json`의 `packageManager`를 따릅니다. `pnpm dev`가 내부에서 pnpm을 다시 호출하므로 `corepack enable`을 먼저 실행합니다. 모든 명령은 저장소 루트 기준입니다.

## 로컬 실행

```sh
corepack pnpm install
cp infra/.env.example infra/.env
```

`infra/.env`의 DB·LiveKit placeholder를 로컬 값으로 바꾸고 JWT signing key를 설정합니다.

- `LOFT_JWT_ACTIVE_KID`, `LOFT_JWT_ACTIVE_SECRET_B64`는 필수입니다. `openssl rand -base64 32`로 로컬 전용 key를 만들어 git이 무시하는 env 파일에 넣습니다.
- key는 문서·로그·커밋에 복사하지 않습니다.
- 서버 스크립트가 env 파일을 셸로 읽기 때문에 값에 공백, `$`, 따옴표를 넣지 않습니다.

로컬에 필요한 최소 변수는 [.env.example](../infra/.env.example)에 있습니다. 전체 설정 이름과 기본값은 [application.yml](../apps/server/runnable/server/src/main/resources/application.yml)과 [application-dev.yml](../apps/server/runnable/server/src/main/resources/application-dev.yml)을 기준으로 합니다.

```sh
corepack pnpm dev:infra
corepack pnpm dev
```

Compose가 PostgreSQL, Redis, LiveKit을 띄웁니다. 서버는 `dev` profile과 env 파일로 실행됩니다. 웹(<http://localhost:5173>)의 Vite proxy가 `/api`, OAuth, `/ws` 요청을 서버(<http://localhost:8080>)로 넘깁니다. 상태는 `curl -fsS http://localhost:8080/actuator/health`와 `docker compose -f infra/compose.dev.yml ps`로 확인합니다.

종료할 때는 dev 프로세스에 `Ctrl+C`를 누르고, 인프라는 `docker compose -f infra/compose.dev.yml down`으로 내립니다. 개발 DB volume은 유지됩니다.

## Dev login과 온보딩

`POST /api/dev/login`은 `dev`·`e2e` profile에서만 열립니다. 가상의 `email`, `name`을 JSON으로 보내면 되고 실제 개인 정보는 필요 없습니다. 먼저 `GET /api/auth/csrf`를 호출해 `XSRF-TOKEN` cookie를 받고, URL decode한 값을 `X-XSRF-TOKEN` header로 보냅니다. 요청 사이에 같은 cookie jar를 유지해야 합니다.

`name` 없이 만든 신규 계정은 TEMP cookie를 받고 `/onboarding`으로 들어갑니다. 닉네임과 아바타를 설정하면 ACCESS·REFRESH cookie가 발급됩니다. dev login에 `name`을 보내면 닉네임과 기본 아바타가 설정되어 온보딩이 바로 끝나고, `avatar=false`를 주면 아바타 단계만 남습니다. 인증 token을 응답 JSON에서 읽거나 localStorage에 저장하지 않습니다.

실제 Google 로그인을 쓰려면 env 파일에 `LOFT_GOOGLE_CLIENT_ID`·`LOFT_GOOGLE_CLIENT_SECRET`를 설정합니다. 승인된 redirect URI는 `http://localhost:5173/login/oauth2/code/google`입니다. 설정하지 않으면 dev placeholder가 들어가므로 dev login만 쓸 수 있습니다. 로컬에서 관리자 기능을 시험하려면 가상 dev 계정의 이메일을 `LOFT_ADMIN_BOOTSTRAP_EMAIL`로 지정합니다. Google 로그인으로 관리자가 되려면 검증된 이메일이어야 합니다([ADR-0009](adr/0009-identity-sessions-and-login.md)).

## 테스트

| 명령 | 범위 |
|---|---|
| `corepack pnpm lint` | workspace별 ESLint, Buf lint |
| `corepack pnpm typecheck` | TypeScript |
| `corepack pnpm test` | 웹·protocol Vitest |
| `corepack pnpm build` | 웹 bundle, protocol 코드 생성, 타입 검사 |
| `cd apps/server && ./gradlew build integrationTest` | 서버 빌드, 단위·architecture test, Testcontainers integration test |
| `corepack pnpm --filter @loft/web e2e` | API를 stub한 Playwright 테스트 |
| `corepack pnpm e2e:hermetic` | hermetic e2e 실행 스크립트 |
| `corepack pnpm e2e:live` | 임시 DB·Redis, 서버 jar·Vite를 띄워 실제 로그인·실시간 동작 테스트 |
| `corepack pnpm e2e:webkit` | WebKit desktop·phone 테스트(opt-in) |

live e2e는 빈 port와 임시 인프라를 쓰고, 끝나면 정리합니다. 추가 인자는 Playwright로 그대로 넘어갑니다. 실제 미디어 경로는 [LiveKit 문서](../infra/livekit/README.md)와 [live e2e 문서](../apps/web/e2e/live/README.md)를 참고합니다. 운영 설정은 로컬로 가져오지 않습니다.

## API 계약 재생성

```sh
# 서버 디렉터리에서: Testcontainers로 공개 OpenAPI 재생성
cd apps/server
./gradlew :runnable:server:openApiSpec
```

TypeScript 타입과 protobuf 코드는 루트 셸에서 다시 생성합니다.

```sh
corepack pnpm --filter @loft/web gen:api
corepack pnpm --filter @loft/protocol generate
sha256sum apps/server/runnable/server/openapi/loft-api.json apps/web/src/shared/api/http/schema.d.ts
```

SHA-256은 변경 전후의 계약 파일을 비교할 때 쓰는 보조 수단입니다. 실제 freshness 검사는 `OpenApiDevIT`의 OpenAPI 비교와 [api-schema.test.ts](../apps/web/test/api-schema.test.ts)의 생성 결과 전체 비교가 합니다. 서버 쪽은 로컬 `integrationTest`에서, 웹 쪽은 로컬과 pre-push의 `pnpm test`에서 실행됩니다. 생성 파일은 직접 수정하지 않습니다.

서버 개발은 [Server README](../apps/server/README.md), 웹 구조는 [Web README](../apps/web/README.md), context 경계는 [Context Map](CONTEXT_MAP.md)을 참고합니다.
