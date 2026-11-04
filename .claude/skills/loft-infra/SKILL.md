---
name: loft-infra
description: Use when touching infra/, Docker, CI workflows, OCI, Cloudflare tunnel or LiveKit deployment
---

# loft-infra

출처: 설계 문서 §14.6, §10.4, §10.5 (`docs/superpowers/specs/2026-11-04-loft-design.md`). `[출처]` 는 규칙의 근거가 된 경험이다.

## 경로와 명령 (M0)

- `infra/compose.dev.yml` — 로컬용 `postgres:17`(5432, 볼륨), `livekit/livekit-server` `--dev` 모드(7880/7881, `infra/livekit.dev.yaml` 마운트).
- `infra/.env.example` — 자리표시자만(`LOFT_DB_URL`, `LOFT_DB_USER`, `LOFT_DB_PASSWORD`, `LIVEKIT_API_KEY`, `LIVEKIT_API_SECRET`). 실제 값은 `infra/.env`(gitignore).
- 로컬 실행 (루트에서):
  - `cp infra/.env.example infra/.env`
  - `pnpm dev:infra` (= `docker compose -f infra/compose.dev.yml --env-file infra/.env up -d`), 확인 `docker compose -f infra/compose.dev.yml ps`
  - `pnpm dev` — 서버(`apps/server` 의 `./gradlew :loft-api:bootRun`) + 웹(`pnpm --filter @loft/web dev`), 헬스 `curl -s localhost:8080/actuator/health`
- CI: `.github/workflows/ci.yml` — 잡 `server`(Temurin 21, `./gradlew build integrationTest`), `web`(Node 24 + pnpm 10, `pnpm install --frozen-lockfile`, protocol generate, `pnpm -r lint/typecheck/test/build`, e2e), `protocol`(`bufbuild/buf-action` lint + PR breaking 검사), `commitlint`.

## 규칙

- 시크릿은 커밋하지 않는다. `.env`(gitignore) + `.env.example` 자리표시자. `[playground]`
- CI 에서 빌드, 테스트, 린트, ArchUnit 을 모두 통과해야 merge 한다(§14.2).
- 이미지는 GitHub Actions 에서 **arm64** 로 빌드하고 **커밋 SHA 태그**로 배포한다. 이유: 대상 VM 이 Ubuntu 24.04 ARM64 이고, SHA 태그라야 무엇이 떠 있는지 추적·롤백할 수 있다.
- 웹과 WebSocket 은 **Cloudflare 터널**로 노출한다. **LiveKit 만** VM 공인 IP 로 직접 노출한다(UDP + TURN/TLS).

## 배포 환경 (§10.5)

- 기존 OCI 환경: `prod-app-01`(2 OCPU / 16GB), `dev-app-01`(2 OCPU / 8GB), Ubuntu 24.04 ARM64, Docker Compose. 무료 한도(Always Free) 안에서 운영한다.
- `prod-app-01` 에는 pfplay 운영 서버가 같이 돈다. 처음에는 같이 두고 모니터링한다.
- 업로드 버킷: 기존 명명 규칙 `loft-uploads-prod`, `loft-uploads-dev`. 브라우저가 서명된 URL 로 OCI Object Storage(S3 호환)에 직접 올린다.
- 도메인: 웹 `loft.jeeklee.com`. Google OAuth 리디렉션과 세션 쿠키 도메인은 이 도메인 기준.
- 서버 인스턴스는 하나(실시간 상태 메모리 권위). 복제본을 늘리지 않는다 — `loft-realtime` 참고.

## LiveKit (§10.4)

- 오픈소스 SFU LiveKit 을 Docker 로 **직접 호스팅**한다. LiveKit Cloud 로 옮길 수 있게 접속 정보(URL, 키, 시크릿)는 설정으로 둔다.
- 음성만 쓰므로 수십 명 규모면 CPU 1코어 이하.
- **UDP 개방 필요**: Cloudflare 터널은 UDP 를 넘기지 못한다. OCI NSG 에서 LiveKit UDP 포트 범위를 열고, 공인 IP 를 **고정 IP** 로 바꾼다.
- UDP 가 막힌 사용자를 위해 TCP/TURN(443) 우회를 켜둔다.
- LiveKit 호스트는 Cloudflare 프록시를 끈 DNS only 호스트(예: `lk.loft.jeeklee.com`)로 VM 공인 IP 에 직접 연결하고, TURN/TLS 인증서는 그 호스트로 발급한다.
