---
name: loft-infra
description: Use when touching infra/, Docker, CI workflows, OCI, Cloudflare tunnel or LiveKit deployment
---

# loft-infra

출처: 설계 문서 §14.6, §10.4, §10.5 (`docs/superpowers/specs/2026-11-04-loft-design.md`), ADR-0008. `[출처]` 는 규칙의 근거가 된 경험이다.

## 경로와 명령: 로컬 개발

- `infra/compose.dev.yml` — 로컬용 `postgres:17`(5432, 볼륨), `livekit/livekit-server` `--dev` 모드(7880/7881, `infra/livekit.dev.yaml` 마운트).
- `infra/.env.example` — 자리표시자만(`LOFT_DB_URL`, `LOFT_DB_USER`, `LOFT_DB_PASSWORD`, `LIVEKIT_API_KEY`, `LIVEKIT_API_SECRET`). 실제 값은 `infra/.env`(gitignore).
- 로컬 실행 (루트에서):
  - `cp infra/.env.example infra/.env`
  - `pnpm dev:infra` (= `docker compose -f infra/compose.dev.yml --env-file infra/.env up -d`), 확인 `docker compose -f infra/compose.dev.yml ps`
  - `pnpm dev` — 서버(`apps/server` 의 `./gradlew :loft-api:bootRun`) + 웹(`pnpm --filter @loft/web dev`), 헬스 `curl -s localhost:8080/actuator/health`
- CI: `.github/workflows/ci.yml` — 잡 `server`(Temurin 21, `./gradlew build integrationTest`), `web`(Node 24 + pnpm 10, `pnpm install --frozen-lockfile`, protocol generate, `pnpm -r lint/typecheck/test/build`, e2e), `protocol`(`bufbuild/buf-action` lint + PR breaking 검사), `commitlint`.

## 운영 (환경은 하나, ADR-0008)

- `main` = 운영 = `https://loft.jeeklee.com`, 공개(Cloudflare Access 없음). dev/staging 환경은 없다. 만들지 않는다.
- 지금 위치: 집 서버(aarch64, Docker). OCI 이전은 M7.
- 파일:
  - `infra/compose.prod.yml` — compose 프로젝트 `loft`: `postgres`(볼륨 `postgres-data`, 비공개), `server`(`apps/server/Dockerfile`, 비공개, 헬스 `/actuator/health`), `web`(`apps/web/Dockerfile` = nginx, `127.0.0.1:8088:80` 만), `cloudflared`(프로필 `tunnel`).
  - `apps/web/nginx.conf` — SPA 폴백, `/api/` `/oauth2/` `/login/` `/ws`(업그레이드, 1h 타임아웃) → `server:8080`, Actuator 는 `/actuator/health` 만 공개. `proxy_set_header` 는 **server 블록에만** 둔다(location 에 하나라도 쓰면 상속된 Host/X-Forwarded-* 가 전부 빠진다).
  - `infra/cloudflared/loft.yml` — 터널 `loft`(id 는 비밀 아님) 인그레스 `loft.jeeklee.com → http://web:80`.
  - `infra/.env.prod.example` → `infra/.env.prod`(gitignore): `LOFT_DB_USER`, `LOFT_DB_PASSWORD`, `LOFT_WS_ALLOWED_ORIGINS`(정확히 `https://loft.jeeklee.com`), `LOFT_CLOUDFLARED_CREDENTIALS`, `LOFT_CLOUDFLARED_UID/GID`.
- 시크릿 위치(경로만, 값은 어디에도 적지 않는다): 터널 자격 증명 `/home/jeek_lee/work/personal/secrets/loft/cloudflared-loft.json`(0400, uid 1000 → cloudflared 를 그 uid 로 실행), DB 비밀번호는 메인 체크아웃의 `infra/.env.prod`.
- 배포: 메인 체크아웃(worktree 아님)의 깨끗한 `main` 에서 `corepack pnpm run deploy`(= `infra/scripts/deploy.sh`). `pnpm deploy` 는 pnpm 내장 명령이라 **`run` 을 꼭 붙인다**. 스크립트: 브랜치/더러움/자격 증명 확인 → `git pull --ff-only` → `docker compose -f infra/compose.prod.yml --env-file infra/.env.prod --profile tunnel up -d --build`(이미지 태그 = 짧은 커밋 SHA) → 서버 healthy 대기 → 커밋과 이미지 출력.
- 머지 전 검증(터널 없이): `docker compose -f infra/compose.prod.yml --env-file <임시 env> up -d --build` → `curl -s localhost:8088/`, `/actuator/health`(UP), `/actuator/env`(404), 딥 링크(index.html), `/ws` 핑 → `down -v`. worktree 에서 `tunnel` 프로필을 켜지 않는다(운영 터널과 커넥터가 겹친다). 운영과 같은 프로젝트 이름 `loft` 를 쓰므로 운영이 떠 있는 호스트에서는 `-p loft-verify` 처럼 다른 프로젝트 이름과 포트로 띄운다.
- 상태/로그: `docker compose -f infra/compose.prod.yml --env-file infra/.env.prod --profile tunnel ps` / `logs -f server`.

## 규칙

- 시크릿은 커밋하지 않는다. `.env`(gitignore) + `.env.example` 자리표시자. `[playground]`
- CI 에서 빌드, 테스트, 린트, ArchUnit 을 모두 통과해야 merge 한다(§14.2). `main` 은 곧 운영이다.
- 이미지는 **arm64** 로 빌드하고 **커밋 SHA 태그**로 배포한다. 이유: 대상 호스트(집 서버, 이후 OCI VM)가 ARM64 이고, SHA 태그라야 무엇이 떠 있는지 추적·롤백할 수 있다. 지금은 호스트에서 빌드, M7 에서 GitHub Actions 로 옮긴다.
- 웹과 WebSocket 은 **Cloudflare 터널**로 노출한다. 호스트 포트는 `127.0.0.1` 에만 바인드한다. **LiveKit 만** 공인 IP 로 직접 노출한다(UDP + TURN/TLS, M7).
- 서버는 nginx 뒤에서 `SERVER_FORWARD_HEADERS_STRATEGY=framework` 로 X-Forwarded-* 를 믿는다. 서버 포트를 nginx 말고 다른 곳에 열지 않는다.

## 이후: OCI (M7, §10.5)

- 기존 OCI 환경: `prod-app-01`(2 OCPU / 16GB), Ubuntu 24.04 ARM64, Docker Compose. 무료 한도(Always Free) 안에서 운영한다. `dev-app-01` 은 쓰지 않는다(환경은 하나).
- `prod-app-01` 에는 pfplay 운영 서버가 같이 돈다. 처음에는 같이 두고 모니터링한다.
- 업로드 버킷: `loft-uploads-prod` 하나. 브라우저가 서명된 URL 로 OCI Object Storage(S3 호환)에 직접 올린다.
- 도메인: 웹 `loft.jeeklee.com`. Google OAuth 리디렉션과 세션 쿠키 도메인은 이 도메인 기준.
- 서버 인스턴스는 하나(실시간 상태 메모리 권위). 복제본을 늘리지 않는다 — `loft-realtime` 참고.

## LiveKit (§10.4)

- 오픈소스 SFU LiveKit 을 Docker 로 **직접 호스팅**한다. LiveKit Cloud 로 옮길 수 있게 접속 정보(URL, 키, 시크릿)는 설정으로 둔다.
- 음성만 쓰므로 수십 명 규모면 CPU 1코어 이하.
- **UDP 개방 필요**: Cloudflare 터널은 UDP 를 넘기지 못한다. OCI NSG 에서 LiveKit UDP 포트 범위를 열고, 공인 IP 를 **고정 IP** 로 바꾼다.
- UDP 가 막힌 사용자를 위해 TCP/TURN(443) 우회를 켜둔다.
- LiveKit 호스트는 Cloudflare 프록시를 끈 DNS only 호스트(예: `lk.loft.jeeklee.com`)로 VM 공인 IP 에 직접 연결하고, TURN/TLS 인증서는 그 호스트로 발급한다.
