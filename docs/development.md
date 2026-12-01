# 개발 환경과 검증

저장소 루트에서 Node 24+, Java 21, Docker와 pnpm 10을 사용합니다. pnpm 버전은 루트 `packageManager`가 정합니다. `pnpm dev`가 안에서 pnpm을 호출하므로 `corepack enable`을 먼저 실행합니다.

## 처음 실행

```sh
corepack pnpm install
cp infra/.env.example infra/.env
```

`infra/.env`의 DB·LiveKit 자리표시자를 로컬 값으로 바꾸고 JWT signing key를 설정합니다. `LOFT_JWT_ACTIVE_KID`와 `LOFT_JWT_ACTIVE_SECRET_B64`가 필수입니다. 예를 들어 `openssl rand -base64 32`로 로컬 전용 키를 만들고 출력값을 무시되는 환경 파일에 넣습니다. 키를 문서·로그·커밋에 복사하지 않습니다. 서버 스크립트는 환경 파일을 셸로 읽으므로 값에 공백·`$`·따옴표를 넣지 않습니다. 로컬 최소 변수는 [.env.example](../infra/.env.example), 전체 설정 이름과 기본값은 [application.yml](../apps/server/runnable/server/src/main/resources/application.yml) 및 [application-dev.yml](../apps/server/runnable/server/src/main/resources/application-dev.yml)을 기준으로 합니다.

```sh
corepack pnpm dev:infra
corepack pnpm dev
```

Compose는 PostgreSQL, Redis, LiveKit을 실행합니다. 서버는 `dev` 프로필과 환경 파일을 사용합니다. 웹 <http://localhost:5173>의 Vite proxy가 `/api`, OAuth, `/ws`를 서버 <http://localhost:8080>으로 연결합니다. `curl -fsS http://localhost:8080/actuator/health`와 `docker compose -f infra/compose.dev.yml ps`로 상태를 확인합니다.

종료는 dev 프로세스에 `Ctrl+C`, 인프라는 `docker compose -f infra/compose.dev.yml down`입니다. 이 명령은 개발 DB volume을 보존합니다.

## 개발 로그인과 온보딩

`dev`·`e2e` 프로필에서만 `POST /api/dev/login`을 제공합니다. 가상의 `email`, `name` 필드를 JSON으로 보내며 실제 개인 정보를 사용할 필요가 없습니다. 먼저 `GET /api/auth/csrf`를 호출하고 받은 `XSRF-TOKEN` 쿠키를 URL decode해 `X-XSRF-TOKEN` 헤더로 보냅니다. 같은 쿠키 저장소를 유지합니다.

`name`을 생략한 신규 계정은 TEMP cookie로 `/onboarding`에 진입합니다. 닉네임과 아바타를 완료하면 ACCESS·REFRESH cookie를 발급합니다. 개발 로그인에서 `name`을 보내면 닉네임과 기본 아바타를 설정해 온보딩을 완료하며, `avatar=false`로 아바타 단계를 남길 수 있습니다. 인증 토큰을 응답 JSON에서 읽거나 localStorage에 저장하지 않습니다.

실제 Google 로그인을 사용하려면 환경 파일의 `LOFT_GOOGLE_CLIENT_ID`·`LOFT_GOOGLE_CLIENT_SECRET`를 설정합니다. 승인된 redirect URI는 `http://localhost:5173/login/oauth2/code/google`입니다. 생략하면 dev placeholder가 적용되므로 개발 로그인만 사용합니다. 로컬 관리자 시험에는 가상 개발 계정에 대응하는 `LOFT_ADMIN_BOOTSTRAP_EMAIL`을 설정할 수 있습니다. Google 경로의 관리자 승격에는 검증된 이메일이 필요합니다([ADR-0009](adr/0009-identity-sessions-and-login.md)).

## 검증 범위

| 명령 | 범위 |
|---|---|
| `corepack pnpm lint` | workspace별 ESLint / Buf lint |
| `corepack pnpm typecheck` | TypeScript |
| `corepack pnpm test` | 웹·protocol Vitest |
| `corepack pnpm build` | 웹 bundle·protocol 생성과 타입 검사 |
| `cd apps/server && ./gradlew build integrationTest` | 서버 빌드·단위·아키텍처·Testcontainers 통합 검증 |
| `corepack pnpm --filter @loft/web e2e` | API stub 기반 Playwright 화면 검증 |
| `corepack pnpm e2e:hermetic` | 격리된 화면 검증 실행 스크립트 |
| `corepack pnpm e2e:live` | 임시 DB·Redis, 서버 jar·Vite, 실제 로그인·실시간 검증 |
| `corepack pnpm e2e:webkit` | opt-in WebKit desktop / phone 화면 검증 |

live e2e는 빈 포트와 임시 인프라를 사용하고 끝나면 정리합니다. 실행 인자는 Playwright로 전달합니다. 실제 미디어 경로는 별도 [LiveKit 안내](../infra/livekit/README.md)와 [live e2e 안내](../apps/web/e2e/live/README.md)를 참조합니다. 프로덕션 설정을 로컬에 가져오지 않습니다.

## 계약 갱신

```sh
# 서버 디렉터리에서: Testcontainers 기반 공개 OpenAPI 재생성
cd apps/server
./gradlew :runnable:server:openApiSpec
```

루트 셸에서 TypeScript 계약과 protobuf를 갱신합니다.

```sh
corepack pnpm --filter @loft/web gen:api
corepack pnpm --filter @loft/protocol generate
sha256sum apps/server/runnable/server/openapi/loft-api.json apps/web/src/shared/api/http/schema.d.ts
```

SHA-256은 변경 전후 계약 artifact를 비교할 때 쓰는 보조 확인입니다. 로컬 검증에서는 `OpenApiDevIT`의 OpenAPI 비교와 [api-schema.test.ts](../apps/web/test/api-schema.test.ts)의 생성 결과 전체 비교로 freshness를 확인합니다. 서버 비교는 로컬 `integrationTest`에서, 웹 비교는 로컬·pre-push의 `pnpm test`에서 실행합니다. 생성 파일을 손으로 고치지 않습니다.

서버 개발은 [Server README](../apps/server/README.md), 웹 구조는 [Web README](../apps/web/README.md), 설계 경계는 [Context Map](CONTEXT_MAP.md)을 참조합니다.
