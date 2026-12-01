# ADR-0008: 환경은 하나, main 이 곧 운영

- Status: Accepted (2026-11-04). 일부 갱신: ADR-0012(2026-11-05) — 운영 위치가 집 서버에서 OCI `example-host` 로 바뀌었고, 배포는 이미지를 집 서버에서 빌드해 ssh 로 보낸다. "환경은 하나"는 그대로다.
- 근거: 설계 문서 §10.5, §14.6, 로드맵 M7

## Context

처음 설계는 OCI 의 `example-host` / `dev-app-01` 두 VM 에 운영과 개발 환경을 나눠 두는 것이었다. 하지만 Loft 는 개인 프로젝트이고 동시 접속 50명 규모다(ADR-0002). 환경을 둘 두면 compose, 시크릿, 터널, DB, 버킷이 모두 두 벌이 되고, 실제로 확인하는 곳은 결국 하나뿐이다. 품질은 환경을 늘리는 대신 PR + CI(빌드, 테스트, 린트, ArchUnit, e2e)로 지킨다.

OCI 이전과 LiveKit 공인 IP 노출(§10.4)은 손이 많이 가는 작업이라, M0 시점부터 실제 주소로 띄워 보고 싶었던 것과 맞지 않는다.

## Decision

- **환경은 하나다.** `main` 이 운영이고 `https://loft.jeeklee.com` 에 공개로 서비스한다(Cloudflare Access 없음). dev/staging 환경을 만들지 않는다.
- 지금은 **이 집 서버**(aarch64, Docker)에서 `infra/compose.prod.yml`(compose 프로젝트 `loft`)로 돌린다. 공개 경로는 전용 Cloudflare 터널 `loft` → `web`(nginx) → `server`. 터널 id 는 `infra/cloudflared/loft.yml` 에 있고(비밀 아님), 자격 증명 파일은 레포 밖에 두고 경로만 `infra/.env.prod`(gitignore)에 적는다.
- 배포는 메인 체크아웃에서 `corepack pnpm run deploy`(`infra/scripts/deploy.sh`): `main` 이고 깨끗한지 확인 → `git pull --ff-only` → `up -d --build`(이미지 태그 = 커밋 SHA) → 서버 헬스 대기.
- 로컬 개발은 그대로 `infra/compose.dev.yml` + `pnpm dev` 다. 이것은 환경이 아니라 개발자 머신이다.
- OCI 이전(GitHub Actions arm64 이미지, LiveKit UDP/TURN, 고정 IP)은 M7 로 미룬다. 그때도 환경은 하나다.

## Consequences

- 시크릿, 터널, DB, 업로드 버킷이 한 벌이다(`example-uploads` 만).
- `main` 에 들어간 것은 곧 사용자에게 보인다. 머지 전에 CI 와 로컬 `compose.prod.yml` 검증(터널 없이 `127.0.0.1:8088`)으로 확인한다. 위험한 변경은 기능 플래그로 숨긴다.
- 운영 DB 를 실험에 쓰지 않는다. 마이그레이션은 Flyway 로만, 되돌릴 수 없는 변경은 PR 에 명시한다.
- 집 서버는 가용성이 낮다(정전, 회선). 규모가 작은 동안 감수하고, 필요해지면 M7 로 옮긴다.
- LiveKit 은 터널로 노출할 수 없으므로(§10.4) 음성(M3)의 외부 접속은 M7 이전까지 제약이 있다.
