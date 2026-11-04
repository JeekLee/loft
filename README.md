# Loft

픽셀아트 2D 공간에서 음성으로 떠들고, 음악 작업실에서 함께 곡을 틀고, 녹음 부스에서 노래하는 웹 서비스.

- 설계: [docs/superpowers/specs/2026-11-04-loft-design.md](docs/superpowers/specs/2026-11-04-loft-design.md)

## 로컬 실행

필요: Node 24, Java 21, Docker. pnpm 10 은 `corepack pnpm` 으로 쓴다. `pnpm dev` 는 안에서 `pnpm` 을 다시 부르므로 `corepack enable` 을 권장한다. 처음 한 번 `corepack pnpm install`.

1. 환경 파일: `cp infra/.env.example infra/.env` 후 자리표시자를 바꾼다(`infra/.env` 는 커밋하지 않는다). 서버는 이 파일을 셸로 읽으므로 값에 따옴표·`$`·공백을 쓰지 않는다.
2. 인프라(Postgres, LiveKit): `pnpm dev:infra` — 확인 `docker compose -f infra/compose.dev.yml ps`.
3. 서버 + 웹: `pnpm dev` — 서버는 `infra/.env` 의 `LOFT_DB_*` 로 `http://localhost:8080`(헬스 `curl -s localhost:8080/actuator/health`), 웹은 `http://localhost:5173`.

라이브 e2e(서버가 떠 있을 때): `LOFT_E2E_LIVE=1 pnpm --filter @loft/web e2e`. 정리: `docker compose -f infra/compose.dev.yml down`.
