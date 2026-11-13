# Loft

픽셀아트 2D 공간에서 음성으로 떠들고, 음악 작업실에서 함께 곡을 틀고, 녹음 부스에서 노래하는 웹 서비스.

- 설계: [docs/superpowers/specs/2026-11-04-loft-design.md](docs/superpowers/specs/2026-11-04-loft-design.md)

지원 브라우저: Chrome, Edge, Whale, Opera 등 Chromium 계열. 필수 API가 없으면 로그인 전에 안내를 표시한다(Safari·Firefox 미지원, [ADR-0016](docs/adr/0016-chromium-only.md)).

## 로컬 실행

필요: Node 24, Java 21, Docker. pnpm 10 은 `corepack pnpm` 으로 쓴다. `pnpm dev` 는 안에서 `pnpm` 을 다시 부르므로 `corepack enable` 을 권장한다. 처음 한 번 `corepack pnpm install`.

1. 환경 파일: `cp infra/.env.example infra/.env` 후 자리표시자를 바꾼다(`infra/.env` 는 커밋하지 않는다). 서버는 이 파일을 셸로 읽으므로 값에 따옴표·`$`·공백을 쓰지 않는다.
2. 인프라(Postgres, LiveKit): `pnpm dev:infra` — 확인 `docker compose -f infra/compose.dev.yml ps`.
3. 서버 + 웹: `pnpm dev` — 서버는 `infra/.env` 의 `LOFT_DB_*` 로 `http://localhost:8080`(헬스 `curl -s localhost:8080/actuator/health`), 웹은 `http://localhost:5173`.

정리: `docker compose -f infra/compose.dev.yml down`.

### 로그인 (로컬)

- Google 로그인 없이 쓰기: `dev` 프로필은 Google 자리표시자 값으로 뜨고, `POST /api/dev/login {"email": "...", "name": "..."}`(CSRF 쿠키 `XSRF-TOKEN` → 헤더 `X-XSRF-TOKEN`)로 그 이메일의 계정으로 로그인한다. 운영에는 없다(ADR-0009).
- 실제 Google 로그인을 로컬에서: `infra/.env` 의 `LOFT_GOOGLE_CLIENT_ID`/`LOFT_GOOGLE_CLIENT_SECRET` 주석을 풀고 값을 넣는다(비어 있으면 `pnpm dev:server` 가 지워 자리표시자를 쓴다). Google 콘솔의 승인된 리디렉션 URI 에 `http://localhost:5173/login/oauth2/code/google` 이 있어야 한다.
- 첫 관리자: `LOFT_ADMIN_BOOTSTRAP_EMAIL`(Google 이 `email_verified=true` 로 준 이메일, 대소문자 무시). 비우면 아무도 관리자가 되지 않는다.

## 테스트

- 루트: `corepack pnpm lint`, `typecheck`, `test`, `build`. 서버: `cd apps/server && ./gradlew build integrationTest`(Docker 필요).
- e2e(서버 없이, 화면만): `corepack pnpm --filter @loft/web e2e`.
- 라이브 e2e(진짜 서버 + PostgreSQL, 명령 하나): `corepack pnpm e2e:live`. 임시 PostgreSQL 컨테이너를 띄우고(끝나면 지움) 서버 jar 를 만들어 `e2e` 프로필로, Vite 와 함께 빈 포트에 띄운 뒤 `apps/web/e2e/live` 를 돌린다. 시나리오: 개발용 로그인 → 온보딩 → 홈 "연결됨" + 오른쪽 위 `이름#1234` → 설정에서 이름 변경(태그 유지) → 로그아웃 → `/login`, 탈퇴 → 같은 이메일로 다시 로그인하면 새 계정. 인자는 Playwright 로 넘어간다(`corepack pnpm e2e:live --headed`). `pnpm dev` 와 운영을 건드리지 않는다.

운영 이미지의 perform은 웹·서버 모두 켜져 있다. 웹은 Dockerfile 빌드 플래그, 서버는 compose 기본값으로 켜며, 맨 jar의 기본값은 false다. 첫 배포 뒤 실기기 확인은 [perform 첫 켜기 확인 목록](infra/livekit/README.md#perform-첫-켜기-확인-목록)을 따른다.


### 가방 보관함

가방 보관함은 웹과 서버에서 항상 제공한다. 별도의 기능 플래그 설정은 필요하지 않다.
