---
name: loft-infra
description: Use when touching the repo-root infra/ directory, Docker, CI workflows, OCI, Cloudflare tunnel or LiveKit deployment
---

# loft-infra

출처: 설계 문서 §14.6, §10.4, §10.5 (`docs/superpowers/specs/2026-11-04-loft-design.md`), ADR-0008. `[출처]` 는 규칙의 근거가 된 경험이다.

범위: 레포 루트 `infra/`(compose, env, 배포 스크립트, cloudflared), Dockerfile, `.github/workflows/`. 백엔드 Gradle 모듈 `apps/server/<bc>/<bc>-infra`(JPA 어댑터)와 `apps/server/setting/database`(Flyway)는 이 스킬이 아니라 `loft-backend` 다. 서버 이미지는 `apps/server/Dockerfile` 이 `:runnable:server:bootJar` 로 만든다.

## 경로와 명령: 로컬 개발

- `infra/compose.dev.yml` — 로컬용 `postgres:17`(5432, 볼륨), `livekit/livekit-server` `--dev` 모드(7880/7881/7882udp, `infra/livekit.dev.yaml` 마운트). 포트는 모두 `127.0.0.1` 에만 바인드한다(이 호스트는 운영 이미지를 빌드·배포하는 머신이다, ADR-0012).
- `infra/.env.example` — 자리표시자만(`LOFT_DB_URL`, `LOFT_DB_USER`, `LOFT_DB_PASSWORD`, `LIVEKIT_API_KEY`, `LIVEKIT_API_SECRET`, 주석 처리한 `LOFT_GOOGLE_CLIENT_ID`/`SECRET`, `LOFT_ADMIN_BOOTSTRAP_EMAIL`). 실제 값은 `infra/.env`(gitignore). 로컬에서 Google 값이 없거나 비면 `dev` 프로필의 자리표시자를 쓰고(`pnpm dev:server` 가 빈 값을 unset), 로그인은 `POST /api/dev/login` 으로 한다. 서버는 `compose.dev.yml` 에 없다(`pnpm dev:server` 가 `infra/.env` 를 읽어 실행).
- 로컬 실행 (루트에서):
  - `cp infra/.env.example infra/.env`
  - `pnpm dev:infra` (= `docker compose -f infra/compose.dev.yml --env-file infra/.env up -d`), 확인 `docker compose -f infra/compose.dev.yml ps`
  - `corepack pnpm e2e:live` — 라이브 e2e(`infra/scripts/e2e-live.sh`): 임시 `postgres:17` 컨테이너(`127.0.0.1` 임의 포트, TCP `pg_isready` 대기, 끝나면 삭제) + 서버 jar(`e2e` 프로필, `127.0.0.1` 에만 바인드 — 개발용 로그인이 켜진 프로필이다; 서버 로그는 `LOFT_E2E_SERVER_LOGS=1`) + Vite 를 빈 포트에 띄워 `apps/web/e2e/live` 를 돌린다. `pnpm dev`·`infra/.env`·운영과 겹치지 않는다.
  - `pnpm dev` — 서버(`apps/server` 의 `SPRING_PROFILES_ACTIVE=dev ./gradlew :runnable:server:bootRun`, `dev` 프로필이 Vite WS 출처와 actuator `info,metrics` 를 연다) + 웹(`pnpm --filter @loft/web dev`), 헬스 `curl -s localhost:8080/actuator/health`
- CI: `.github/workflows/ci.yml` — 잡 `server`(Temurin 21, `./gradlew build integrationTest`), `web`(Node 24 + pnpm 10, `pnpm install --frozen-lockfile`, protocol generate, `pnpm -r lint/typecheck/test/build`, e2e), `protocol`(`bufbuild/buf-action` lint + PR breaking 검사), `commitlint`.
  - **지금은 꺼져 있다**(모든 마일스톤(M6) 이후까지, 사용자 결정, `docs/TECH_DEBT.md` TD-002): 트리거 브랜치 필터가 존재하지 않는 `mainn`. 다시 켜려면 `pull_request`·`push` 의 `branches` 를 `main` 으로 되돌린다. 잡 정의는 현재 모듈 구조에 맞춰 유지한다.

## 운영 (환경은 하나, ADR-0008)

- `main` = 운영 = `https://loft.jeeklee.com`, 공개(Cloudflare Access 없음). dev/staging 환경은 없다. 만들지 않는다.
- 지금 위치: 운영은 OCI VM `prod-app-01` 이다(ADR-0012, ssh 별칭, aarch64, `/opt/loft`, compose 프로젝트 `loft`). 컷오버는 2026-11-05 01:24–01:25 KST(2026-11-04 UTC)에 끝났고 터널이 장착돼 있다(중단 83초, 런북 실행 기록). VM 은 일회용 빌드 `0f283ca`(= 제품 `c7f5340` + 인프라 `fb15a61`, R16)로 돌기 시작했다. 다음 일반 배포는 `main` 의 HEAD 를 내보낸다(TD-013). pfplay 운영과 같은 VM 이고 `/opt/pfplay`·`pfplay-prod` 는 건드리지 않는다.
  - 공개 경로(터널)는 `/opt/loft/state/tunnel-armed` 가 있을 때만 VM 에서 뜬다. 이 마커는 컷오버 런북 `docs/runbooks/cutover-oci.md` 만 만든다. `deploy.sh --status` 의 `marker tunnel-armed: SET` 이면 컷오버가 끝난 것이다.
  - 집 서버는 빌드·배포 머신이다. 옛 운영 스택(프로젝트 `loft`, 네 컨테이너 모두 exited)은 컷오버 뒤 7일 동안 롤백용으로 멈춘 채 남는다(TD-012, 2026-11-12 에 런북 6.2 의 관문을 통과하면 지운다). 켜지 않는다: 커넥터와 DB 가 둘이 된다(KI-023).
- 파일:
  - `infra/compose.prod.yml` — compose 프로젝트 `loft`: `postgres`(볼륨 `postgres-data`, 비공개), `server`(`apps/server/Dockerfile`, 비공개, 헬스 `/actuator/health`), `web`(`apps/web/Dockerfile` = nginx, `127.0.0.1:8088:80` 만), `cloudflared`(프로필 `tunnel`).
  - `apps/web/nginx.conf` — SPA 폴백, `/api/` `/oauth2/` `/login/oauth2/` `/ws`(업그레이드, 1h 타임아웃) → `server:8080`, Actuator 는 `/actuator/health` 만 공개. `/login` 자체는 SPA 화면이라 `location /login/` 를 두지 않는다(nginx 가 `/login?error` 를 `/login/` 로 301 해 서버로 보낸다). 캐시: `/assets/` 는 Vite 해시 이름이라 `immutable` 1년, **`/assets/art/`(아트·맵·아바타 매니페스트, 이름이 고정이고 내용은 바뀐다)는 `no-cache`**(ETag 재검증, 최종 리뷰 I2, R35). 고정 이름 파일을 `/assets/` 아래 새로 두면 `immutable` 을 받지 않게 같은 처리를 한다. `site.webmanifest` 는 MIME 이 없어 전용 location 에서 `application/manifest+json`. 조각 파일 `apps/web/nginx/{proxy,security-headers}.conf` 는 이미지의 `/etc/nginx/loft/` 로 들어간다.
    - **상속 함정**: location 에 `proxy_set_header`·`proxy_hide_header`·`add_header` 를 하나라도 쓰면 상위 레벨의 같은 지시어가 전부 빠진다. 그래서 프록시하는 location 은 모두 `include /etc/nginx/loft/proxy.conf;` 를 쓰고, 자기 `add_header` 가 있는 location(`/assets/art/`, `/assets/`, `= /index.html`)은 `security-headers.conf` 를 다시 include 한다. 새 location 도 같은 규칙.
    - **전달 헤더(`proxy.conf`)**: 서버는 `SERVER_FORWARD_HEADERS_STRATEGY=framework` 로 전달 헤더를 믿으므로 nginx 가 읽는 것은 직접 정하고 나머지는 비운다. `X-Forwarded-For`/`X-Real-IP` = `CF-Connecting-IP`(터널), 없으면 `$remote_addr`. `X-Forwarded-Proto` 는 터널 요청(`CF-Connecting-IP` 있음)일 때만 Cloudflare 값(`https`), 아니면 nginx 의 `$scheme`. `X-Forwarded-Host` = `$http_host`. `Forwarded`, `X-Forwarded-Prefix`, `X-Forwarded-Port`, `X-Forwarded-Ssl` 은 빈 값(안 보냄). `Upgrade`/`Connection` 은 `location = /ws` 에서만 보낸다(h2c 스머글링 차단). 이유: 클라이언트가 Spring 이 보는 host/scheme/prefix/IP 를 고르면 M1 의 OAuth `redirect_uri`, `Secure` 쿠키, 로그인 후 리다이렉트를 조작할 수 있다. `[M0 final review I3]`
    - **보안 헤더(`security-headers.conf`, 모두 `always`)**: HSTS `max-age=31536000`(서브도메인·preload 없음), `X-Content-Type-Options: nosniff`, `X-Frame-Options: DENY` + CSP `frame-ancestors 'none'`, `Referrer-Policy: strict-origin-when-cross-origin`(YouTube 임베드는 리퍼러가 필요하다), `Permissions-Policy`(camera·geolocation·payment·usb 끔, 마이크는 M3 음성 때문에 열어 둠), CSP. 서버가 보낸 같은 헤더는 `proxy_hide_header` 로 지운다(헤더는 nginx 가 소유, M1 Spring Security 의 기본 헤더와 중복 방지). `[M0 final review I4]`
    - **CSP**: `default-src 'self'`, 스크립트 `'self'` + YouTube iframe API(`www.youtube.com`, `s.ytimg.com`), 스타일 `'self' 'unsafe-inline'`, 이미지 `'self' data: blob: i.ytimg.com`, `connect-src 'self' wss://loft.jeeklee.com`, `frame-src` YouTube(`www.youtube.com`, `www.youtube-nocookie.com`), `object-src 'none'`, `base-uri 'self'`, `form-action 'self'`. Vite 빌드는 인라인 스크립트를 만들지 않는다(`index.html` 은 `/assets/*.js` 만). 외부 출처를 새로 쓰면 CSP 를 같이 고친다: M3 LiveKit(`wss://lk.loft.jeeklee.com`), M4 업로드 버킷(OCI Object Storage), Google 로그인은 리다이렉트라 `form-action`/`connect-src` 와 무관.
  - `infra/cloudflared/loft.yml` — 터널 `loft`(id 는 비밀 아님) 인그레스 `loft.jeeklee.com → http://web:80`.
  - `infra/.env.prod.example` → `infra/.env.prod`(gitignore): `LOFT_DB_USER`, `LOFT_DB_PASSWORD`, `LOFT_WS_ALLOWED_ORIGINS`(정확히 `https://loft.jeeklee.com`), `LOFT_CLOUDFLARED_CREDENTIALS`, `LOFT_CLOUDFLARED_UID/GID`, `LOFT_GOOGLE_CLIENT_ID`, `LOFT_GOOGLE_CLIENT_SECRET`, `LOFT_ADMIN_BOOTSTRAP_EMAIL`.
    - Google 값은 **필수**다(ADR-0009): `compose.prod.yml` 이 `${…:?…}` 로 메시지와 함께 멈추고, `deploy.sh` 도 pull 전에 있는지, 그리고 `.env.prod` 의 어떤 값에도 예시 자리표시자 `change-me` 가 남아 있지 않은지 확인한다(키 이름만 출력, 값은 출력하지 않는다). 스모크도 Google 리다이렉트의 `client_id` 가 자리표시자(`change-me`/`placeholder`)면 실패한다(값은 출력하지 않음). 서버 자체도 기본값이 없어 뜨지 않는다. Google 콘솔의 승인된 리디렉션 URI 는 `https://loft.jeeklee.com/login/oauth2/code/google`(로컬은 `http://localhost:5173/login/oauth2/code/google`). 동의 화면은 Testing(KI-002), 앱 이름 "JeekLee's Loft"(KI-003).
    - `LOFT_ADMIN_BOOTSTRAP_EMAIL` 은 비어도 된다(아무도 관리자 아님, `deploy.sh` 가 알린다). 값은 레포·리포트에 쓰지 않는다.
    - 운영 서버에는 Spring 프로필을 주지 않는다(`dev`/`e2e` 는 개발용 로그인과 비보안 쿠키를 켠다).
- 시크릿 위치(경로만, 값은 어디에도 적지 않는다): 배포하는 호스트에 터널 자격 증명 `/home/jeek_lee/work/personal/secrets/loft/cloudflared-loft.json`, Google 값 `…/secrets/loft/google-oauth.env`, DB 비밀번호는 메인 체크아웃의 `infra/.env.prod`. VM 에는 `deploy.sh` 가 ssh 로 `/opt/loft/secrets/cloudflared-loft.json`(0400, ubuntu 1001 → cloudflared 를 그 uid 로 실행)과 `/opt/loft/.env.prod`(0600)를 쓴다. VM 에 GitHub 자격 증명, 레지스트리, 소스는 없다. 백업은 인스턴스 주체(키 없음, R7).
- 배포: 메인 체크아웃(Orca worktree `~/orca/workspaces/loft/<name>` 아님)의 깨끗한 `main`(코디네이터가 merge 후 fast-forward 한 상태) 에서 `corepack pnpm run deploy`(= `infra/scripts/deploy.sh`). `pnpm deploy` 는 pnpm 내장 명령이라 **`run` 을 꼭 붙인다**. 이 호스트에서는 아무것도 `up` 하지 않는다. 스크립트(R6):
  - 확인: 메인 체크아웃·`main`·깨끗한 트리, `.env.prod` 의 DB·Origin·자격 증명 경로·Google 값, `change-me` 없음, 관리자 알림, 양쪽 aarch64 → `git pull --ff-only`.
  - 이 호스트에서 `docker compose … build server web` 로 `loft-server:<sha>`·`loft-web:<sha>`(짧은 SHA) → `docker save | zstd` → `ssh prod-app-01 'zstd -d | docker load'`(VM 에 같은 태그가 있으면 건너뜀). 서버 155M·웹 29M 정도, 각 10초 안팎.
  - VM `/opt/loft`(ubuntu 소유): `compose.prod.yml`(레포 파일 그대로, 상대 경로라 양쪽에서 동작), `cloudflared/loft.yml`, `scripts/{backup,restore}-db.sh`, `systemd/`, `.env.prod`(0600; 로컬 값 + VM 쪽 `LOFT_CLOUDFLARED_CREDENTIALS`/`UID`/`GID`·`LOFT_IMAGE_TAG`), `secrets/`(0700), `state/`, `backups/`(0700). zstd 가 없으면 설치하고 알린다. 백업 타이머 유닛은 바뀌었을 때만 설치(sudo).
  - 마커가 없는 프로필의 서비스를 먼저 멈춘 뒤(아래) `docker compose -p loft -f /opt/loft/compose.prod.yml --env-file /opt/loft/.env.prod up -d --no-build --remove-orphans`. **`tunnel` 프로필은 `/opt/loft/state/tunnel-armed` 가 있을 때만**(R2: 커넥터 둘이 DB 둘 앞에 서면 쓰기가 갈린다). 없으면 큰 경고를 찍는다. 프로필은 마커로만 정한다(R10): 마커가 없는 프로필의 서비스(cloudflared, livekit 등)는 떠 있으면 내린다. `.env.prod` 의 `COMPOSE_*` 키는 거절하고 원격 compose 는 모두 `env -u COMPOSE_PROFILES` 로 돈다. 마커 확인이 ssh 실패로 끝나면(0/1 이외) 아무것도 바꾸지 않고 멈춘다. 멈추는 단계는 `up` **전에** 돌고 원격 응답을 모두 확인한다(서비스 목록, `ps -q`, `rm -sf` 중 하나라도 ssh·compose 가 실패하면 `up` 없이 멈춘다, 최종 리뷰 N2/N3). `up` 이 실패하면 `compose up failed on …` 로 멈춘다(배포·롤백 같은 경로). 이 마커는 `deploy.sh` 가 만들지 않는다(컷오버 런북만). `/opt/loft/state/livekit-enabled` 가 있으면 `--profile livekit` 도 준다.
  - 서버 healthy 대기 → 빈 로컬 포트로 `ssh -L` 포워드해 VM 의 `127.0.0.1:8088` 에 `smoke.sh` → 같은 웹 이미지로 로컬 `check-forwarded-headers.sh` → 터널이 켜져 있을 때만 `smoke.sh https://loft.jeeklee.com` → 커밋·`images`·`ps` 출력 → 배포 이력(`state/deployed-tags`, 파일도 최근 3줄로 줄인다)의 최근 3 SHA 만 남기고 `loft-server`/`loft-web` 태그 정리.
  - 테스트용 탈출구: `LOFT_DEPLOY_ALLOW_WORKTREE=1` 은 메인 체크아웃·브랜치 확인과 `git pull` 만 건너뛴다(env·시크릿 확인은 그대로). `LOFT_DEPLOY_ENV_FILE=<임시 env>` 로 다른 env 파일, `LOFT_DEPLOY_HOST` 로 다른 ssh 별칭(기본 `prod-app-01`). 운영 스택을 덮어쓰므로 컷오버 전에만 쓴다: VM 에 `tunnel-armed` 가 있으면 거절한다.
  - **롤백**(R9): `bash infra/scripts/deploy.sh --rollback <sha>`. `<sha>` 는 VM 의 `/opt/loft/state/deployed-tags`(최근 3개)에 있어야 한다. 빌드·전송 없이 VM env 의 `LOFT_IMAGE_TAG` 만 바꾸고 마커 프로필로 `up -d --no-build` → 헬스 대기 → 스모크(그 웹 이미지가 이 호스트에 있으면 `check-forwarded-headers` 도). **Flyway 는 앞으로만 간다**: 새 버전이 스키마를 바꿨으면 옛 서버가 뜨지 않을 수 있다. 그때는 런북(`docs/runbooks/db-backup-restore.md`)대로 배포 전 덤프를 `--target loft` 로 되살린 뒤 롤백한다. 다음 일반 배포는 다시 `main` 의 SHA 로 간다(롤백은 `deployed-tags` 를 바꾸지 않는다).
  - **상태**(읽기 전용): `bash infra/scripts/deploy.sh --status` — `configured tag:`(VM env 의 태그; 실패한 롤백이면 그 목표가 남는다)와 `running:`(server·web 컨테이너의 실제 이미지), 롤백 태그(최근 3개 중 이미지가 있는 것), 마커(`marker tunnel-armed: SET` 줄은 런북 6.2 가 grep 하므로 바꾸지 않는다), `loft` 컨테이너, 백업 타이머·마지막 결과·로그, 버킷의 최신 덤프, 이 호스트에서 본 LiveKit 인증서 두 개의 `notAfter`.
  - **동시 실행**: 배포·롤백·`cutover-db.sh run` 은 VM 에서 잠그지 않는다(flock 없음). 플래너의 배포 잠금이 직렬화한다(parallel-rules 규칙 7): 잠금 없이 `pnpm run deploy`·`--rollback` 을 돌리지 않는다.
- DB 백업(R7, 런북 `docs/runbooks/db-backup-restore.md`): VM 의 `loft-db-backup.timer`(매일 18:30 UTC + 최대 30분 무작위, `Persistent=true`) → `loft-db-backup.service`(ubuntu, docker 그룹) → `/opt/loft/scripts/backup-db.sh`: `loft` postgres 에서 `pg_dump -Fc` → zstd → `zstd -t`·`pg_restore --list` 확인 → 고정한 `ghcr.io/oracle/oci-cli`(태그+digest) 로 `--auth instance_principal` 단일 PUT(`--no-multipart`, multipart 는 정책상 404, KI-015) `postgres/loft-<UTC>.dump.zst`(버킷 `loft-backups-prod`, 네임스페이스 `ax4yxkqaarae`, `ap-chuncheon-1`, 14일 수명 규칙) → 크기 재확인. 로컬에는 최신 덤프 하나만(`/opt/loft/backups`, 0600). 실패하면 0 이 아닌 종료 → `journalctl -u loft-db-backup`. 복원은 `/opt/loft/scripts/restore-db.sh [--object …|--file …] [--target throwaway|loft] [--keep] [--compare]`(기본: 최신 객체 → 네트워크 없는 임시 `postgres:17`, `--compare` 는 테이블별 행 수를 운영 DB 와 비교).
- 검사 스크립트:
  - `bash infra/scripts/smoke.sh [base-url] [public-origin]`(기본 `http://127.0.0.1:8088`, `https://loft.jeeklee.com`) — 로그인하지 않는다(운영에 개발용 로그인이 없다). `/`·딥 링크·`/login`·`/login?error=…` 가 SPA 200, 헬스 UP, `/actuator/env`·`/metrics` 404, 익명 `/api/me` 401 JSON `COM-401`(세션 없음, `XSRF-TOKEN` 발급), 익명 `POST /api/dev/login`(CSRF 포함) 401, API 문서 없음(`/v3/api-docs` 는 nginx 가 프록시하지 않아 SPA, 서버도 운영에는 springdoc 이 없다 — OpenAPI 본문이 보이면 실패), 보안 헤더가 정확히 한 벌, 세션 없는 `/ws` 업그레이드 401(101 아님), 낯선 Origin 의 `/ws` 업그레이드 403(서버 `RealtimeOriginFilter` 가 보안 체인보다 먼저 검사하므로 세션 없이 배포된 `LOFT_WS_ALLOWED_ORIGINS` 를 확인한다), 해시된 `/assets/*.js` 는 `immutable`, `/assets/art/maps/hall-1f.json`·`/assets/art/avatar/avatar-manifest.json` 200 + `no-cache`(immutable 아님) + ETag, `/oauth2/authorization/google` 302/303 → `accounts.google.com`·`redirect_uri=<public-origin>/login/oauth2/code/google`·`LOFT_SESSION` HttpOnly·Secure·Lax, 위조한 `X-Forwarded-Host`/`Forwarded` 로도 `redirect_uri` 그대로·로그인 실패 리다이렉트는 상대 경로. http 기본 URL 에서는 터널이 붙이는 헤더(`Host`, `CF-Connecting-IP`, `X-Forwarded-Proto: https`)를 흉내 낸다. `deploy.sh` 가 배포 뒤에 돌린다. 세션이 있는 Origin 허용·거절은 통합 테스트(`RealtimeWebSocketIT`)가 맡고, nginx 의 `/ws` 업그레이드 프록시는 `check-forwarded-headers.sh` 가 맡는다(`deploy.sh` 가 배포한 웹 이미지로 둘 다 돌린다).
  - `bash infra/scripts/check-forwarded-headers.sh [web-image]` — 웹 이미지를 Node 에코·WebSocket 업스트림(`node:24-alpine`, 별칭 `server`)과 임시 네트워크에 띄워, 위조한 `Forwarded`/`X-Forwarded-*`/`Upgrade` 가 업스트림에 닿지 않는지, 그리고 `/ws` 핸드셰이크가 nginx 를 지나 **101 + 올바른 `Sec-WebSocket-Accept`** 로 끝나는지 확인한다(서버·로그인 불필요). 실행 중인 스택을 건드리지 않는다. `deploy.sh` 가 스모크 뒤에 배포한 이미지로 돌린다.
- 머지 전 검증(터널 없이): `docker compose -f infra/compose.prod.yml --env-file <임시 env> up -d --build` → `curl -s localhost:8088/`, `/actuator/health`(UP), `/actuator/env`(404), 딥 링크(index.html), 세션 없는 `/ws` 401(=`smoke.sh`) → `down -v`. worktree 에서 `tunnel` 프로필을 켜지 않는다(운영 터널과 커넥터가 겹친다). 운영과 같은 프로젝트 이름 `loft` 와 포트 `127.0.0.1:8088` 을 쓰므로 이 집 서버에는 멈춘 옛 운영 스택(프로젝트 `loft`, TD-012)이 있으므로 다른 프로젝트 이름과 포트로 띄운다. `web` 포트는 `compose.prod.yml` 에 고정이라 `-p` 만으로는 충돌한다. 레포 밖 임시 디렉터리에 덮어쓰기 파일(`services: web: ports: !override ["127.0.0.1:18088:80"]`)을 두고 `docker compose -p loft-verify -f infra/compose.prod.yml -f <덮어쓰기 파일> --env-file <임시 env> up -d --build --wait` → `LOFT_SMOKE_ALLOW_PLACEHOLDER_CLIENT=1 bash infra/scripts/smoke.sh http://127.0.0.1:18088`(자리표시자 Google 값을 일부러 쓰므로) 와 `bash infra/scripts/check-forwarded-headers.sh loft-web:verify` 로 확인 → 같은 인자로 `down -v`. 임시 env 에 Google 자리표시자 값(`LOFT_GOOGLE_CLIENT_ID=verify-placeholder…`, 없으면 compose 가 멈춘다)과 `LOFT_IMAGE_TAG=verify` 를 넣어 운영 이미지 태그와 겹치지 않게 하고, 끝나면 `docker rmi loft-server:verify loft-web:verify`.
- 상태/로그(VM): `bash infra/scripts/deploy.sh --status`, `ssh prod-app-01 'env -u COMPOSE_PROFILES docker compose -p loft -f /opt/loft/compose.prod.yml --env-file /opt/loft/.env.prod ps'` / `… logs -f server`, 백업 `systemctl list-timers loft-db-backup.timer`·`journalctl -u loft-db-backup`.
- 런북:
  - 컷오버·호스트 롤백(집 ↔ OCI): `docs/runbooks/cutover-oci.md`. 도구는 `bash infra/scripts/cutover-db.sh plan|drill|compare|wipe-vm|run` 이다. 기본은 읽기 전용이고, 터널이 장착되면 `wipe-vm`·`run` 을 거절한다.
  - 커넥터 확인: `bash infra/scripts/tunnel-connectors.sh [--expect home|oci|both|none|no-oci] [--wait 초]`(`no-oci` = OCI 커넥터도 모르는 커넥터도 없음, 롤백에서 집을 켜기 전의 관문). 맨 `cloudflared tunnel info loft` 는 이 호스트에서 다른 터널을 보여 준다(KI-022).
  - DB 백업·복원: `docs/runbooks/db-backup-restore.md`.

## 규칙

- 시크릿은 커밋하지 않는다. `.env`(gitignore) + `.env.example` 자리표시자. `[playground]`
- 빌드, 테스트, 린트, ArchUnit 을 모두 통과해야 merge 한다(§14.2). `main` 은 곧 운영이다. CI 가 꺼져 있는 동안(TD-002)은 로컬 검증(`cd apps/server && ./gradlew build integrationTest`, 루트 `corepack pnpm lint`·`typecheck`·`test`·`build`)과 리뷰로 막는다. CI 를 다시 켜면 CI 통과가 merge 조건이다.
- 이미지는 **arm64** 로 빌드하고 **커밋 SHA 태그**로 배포한다. 이유: 대상 호스트(OCI VM)와 빌드하는 집 서버가 ARM64 이고, SHA 태그라야 무엇이 떠 있는지 추적·롤백할 수 있다. 지금은 집 서버에서 빌드해 ssh 로 보낸다(R6). 레지스트리·CI 빌드는 TD-002·TD-010.
- 웹과 WebSocket 은 **Cloudflare 터널**로 노출한다. 호스트 포트는 `127.0.0.1` 에만 바인드한다. **LiveKit 만** 공인 IP 로 직접 노출한다(UDP + TURN/TLS, M7).
- 서버는 nginx 뒤에서 `SERVER_FORWARD_HEADERS_STRATEGY=framework` 로 X-Forwarded-* 를 믿는다. 서버 포트를 nginx 말고 다른 곳에 열지 않는다.

## OCI (M7, §10.5)

- 기존 OCI 환경: `prod-app-01`(2 OCPU / 16GB), Ubuntu 24.04 ARM64, Docker Compose. 무료 한도(Always Free) 안에서 운영한다. `dev-app-01` 은 쓰지 않는다(환경은 하나).
- `prod-app-01` 에는 pfplay 운영 서버가 같이 돈다. 처음에는 같이 두고 모니터링한다. DNS(`lk.`, `turn.` A 레코드)는 사람이 Cloudflare 대시보드에서 고친다(TD-011).
- 업로드 버킷: `loft-uploads-prod` 하나. 브라우저가 서명된 URL 로 OCI Object Storage(S3 호환)에 직접 올린다. 버킷은 있고(비공개, Standard) 접근 권한은 아직 없다(M5 진입 항목, R7).
- OCI 기반 자원은 `infra/oci/`(README 에 목록·포트 이유·되돌리기·Always Free 근거). 이 호스트에서 `bash infra/oci/status.sh`(읽기 전용), `bash infra/oci/apply.sh`(멱등, 이름으로 OCID 를 찾는다). 테넌시 `j3kkun`, 리전 `ap-chuncheon-1`, 구획 `prod`(VM·버킷·IP)·`shared`(VCN·NSG), 네임스페이스 `ax4yxkqaarae`.
  - 고정 공인 IP `prod-app-ip-01` = `140.245.68.250`(`~/.ssh/config` 의 `prod-app-01`). LiveKit DNS(`lk.`, `turn.loft.jeeklee.com`, DNS only)는 이 IP 로.
  - `nsg-prod-app` + 호스트 `INPUT`: TCP 80·443·7881, UDP 3478·50000–50100(0.0.0.0/0), SSH 22 는 집 서버 IP 만. 호스트 방화벽은 `/etc/iptables/rules.v4` 의 REJECT 앞에 줄을 끼워 넣어 영구화한다. **`netfilter-persistent save` 금지**(KI-014).
  - 백업 버킷 `loft-backups-prod`: 14일 수명 주기. VM 은 인스턴스 주체(동적 그룹 `'Default'/'loft-prod-app'`, 정책 `loft-prod-app-backups`)로 이 버킷에 put·list·get·head 만 된다. 덮어쓰기·삭제는 안 되므로 객체 이름은 매번 새로(KI-015). 같은 VM 의 pfplay 도 같은 자격을 얻는다. pfplay 러너가 docker 그룹이라 VM 전체가 한 신뢰 경계다(TD-008, R8). 확인: `bash infra/oci/verify-instance-principal.sh`.
- 도메인: 웹 `loft.jeeklee.com`. Google OAuth 리디렉션과 세션 쿠키 도메인은 이 도메인 기준.
- 서버 인스턴스는 하나(실시간 상태 메모리 권위). 복제본을 늘리지 않는다 — `loft-realtime` 참고.

## LiveKit (§10.4)

- 오픈소스 SFU LiveKit 을 Docker 로 **직접 호스팅**한다. LiveKit Cloud 로 옮길 수 있게 접속 정보(URL, 키, 시크릿)는 설정으로 둔다.
- 음성만 쓰므로 수십 명 규모면 CPU 1코어 이하.
- **UDP 개방 필요**: Cloudflare 터널은 UDP 를 넘기지 못한다. OCI NSG 에서 LiveKit UDP 포트 범위를 열고, 공인 IP 를 **고정 IP** 로 바꾼다.
- UDP 가 막힌 사용자를 위해 TCP/TURN(443) 우회를 켜둔다.
- LiveKit 호스트는 Cloudflare 프록시를 끈 DNS only 호스트(예: `lk.loft.jeeklee.com`)로 VM 공인 IP 에 직접 연결하고, TURN/TLS 인증서는 그 호스트로 발급한다.
- **운영 구성(M7 O3, 자세히는 `infra/livekit/README.md`)**: `compose.prod.yml` 프로필 `livekit` 의 `livekit`(`livekit/livekit-server:v1.13.11`, 설정 `infra/livekit/livekit.yaml`) + `caddy`(`livekit/caddyl4:v2.11.3`, 설정 `infra/livekit/caddy.yaml`, 볼륨 `caddy-data`), 둘 다 `network_mode: host`, 상한 1g/1코어·256m/0.5코어(pfplay 보호). VM 에 `/opt/loft/state/livekit-enabled` 가 있을 때만 배포가 `--profile livekit` 을 붙인다. 집 호스트에서는 이 프로필을 켜지 않는다.
  - 이름: `lk.loft.jeeklee.com`(시그널링, 클라이언트 URL `wss://lk.loft.jeeklee.com`), `turn.loft.jeeklee.com`(TURN/TLS). 둘 다 DNS only A → `140.245.68.250`. Caddy 가 `:443` 을 SNI 로 나누고 **두 이름 모두 TLS 를 끝낸다**(Ruling R15; lk → `127.0.0.1:7880`, turn → `127.0.0.1:5349` 평문 + PROXY protocol v2, `turn.external_tls`·`turn.proxy_protocol`). LiveKit 은 인증서 파일을 다시 읽지 않으므로 패스스루로 바꾸지 않는다. 릴레이 상대는 `turn.deny_peer_cidrs` 로 고정 IP 하나만 남긴다. ACME 는 HTTP-01(:80), 이메일 없음.
  - 열린 포트(NSG + 호스트 iptables, O1): TCP 80/443/7881, UDP 3478/50000–50100. 7880·2019 는 루프백에만, 5349 는 모든 주소에서 듣지만 NSG·iptables 로 닫힘(열지 않는다). TURN 릴레이 범위(기본 30000–40000)는 열지 않는다(릴레이 상대가 같은 호스트의 SFU).
  - **TCP 80 은 ACME HTTP-01 풀이 전용이고 닫지 않는다.** 평소에는 아무것도 듣지 않고(바깥에서 `refused`) 리다이렉트도 없다(NSG·iptables 설명의 "+ redirect" 는 옛 표현). Caddy 가 발급·갱신할 때만 연다. 닫으면 약 60일 뒤 갱신이 조용히 실패하고 인증서가 만료되는 날 음성이 끊긴다. 만료일은 `deploy.sh --status` 의 `notAfter`.
  - **IPv6**: 지금은 VNIC·서브넷에 IPv6 가 없어서 닫혀 있을 뿐이다(`ip6tables INPUT` 은 ACCEPT, sshd·LiveKit 은 `[::]`/`*`). IPv6 를 켜기 전에 `ip6tables INPUT` 을 v4 와 같게 만들고 `deny_peer_cidrs` 에 `::/0` 을 더한다(`infra/oci/README.md`).
  - IMDS: `infra/oci/imds.sh` 가 `prod-app-01` 을 IMDSv2 만 쓰게 한다(`areLegacyImdsEndpointsDisabled=true`, `apply.sh`·`status.sh` 에 있음). 적용 여부는 TD-008.
  - 설정 반영: 배포가 `livekit.yaml`·`caddy.yaml` 의 sha256 을 `LOFT_{LIVEKIT,CADDY}_CONFIG_SHA` 로 VM env 에 쓰고 compose 라벨 `loft.config-sha` 로 붙인다(파일이 바뀌면 그 컨테이너만 다시 만든다, `livekit` 은 통화가 끊긴다). 마커가 있으면 배포가 `livekit`·`caddy` 헬스도 기다린다.
- 키 `LIVEKIT_API_KEY`/`LIVEKIT_API_SECRET` 는 `.env.prod`(값 출력 금지). compose 는 꺼진 프로필도 보간하므로 `${…:?}` 대신 컨테이너가 빈 값이면 멈춘다.
  - 외부 스모크(OCI 밖 호스트): `bash infra/scripts/livekit-smoke.sh` — HTTPS `OK`, `/rtc/validate`, 두 SNI 인증서, `lk load-test` 로 UDP 비릴레이 쌍(포트 50000–50100)과 UDP·7881 을 막은 컨테이너에서 TURN/TLS 릴레이. 근거는 서버 info 로그 `participant active` 의 `connectionType`·`[selected:1]` 후보.
