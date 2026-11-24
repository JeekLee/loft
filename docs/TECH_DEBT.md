# Tech Debt

알고도 미뤄 둔 것. 코드만 봐서는 안 보이는 함정은 `docs/KNOWN_ISSUES.md` 에 적는다.

## 형식

항목마다 ID 를 붙이고, 갚아도 지우지 않고 상태만 바꾼다(ID 재사용 금지).

```markdown
### TD-NNN: <한 줄 제목>

- 상태: Open | Paid (YYYY-MM-DD, PR #N)
- 영역: backend | realtime | frontend | infra | art
- 위치: `path/to/file`, …
- 내용: 무엇을 미뤘는가
- 이유: 왜 지금 하지 않는가
- 갚는 시점: 어떤 조건이 오면 갚는가
```

## 항목

### TD-001: eslint-plugin-boundaries 를 v5 에 고정

- 상태: Open
- 영역: frontend
- 위치: `apps/web/package.json`, `apps/web/eslint.config.js`, `apps/web/test/lint-boundaries.test.ts`
- 내용: 최신 메이저는 v7 이다. v6 에서 `boundaries/element-types` 가 `boundaries/dependencies` 로 바뀌었고, v7 은 `boundaries/entry-point` 등도 `dependencies` 정책으로 합치며 deprecated 경고를 낸다. 지금은 v5(5.4.0)로 고정해 옛 규칙 이름을 쓴다.
- 이유: 설계 문서와 M0 계획(Task 9)이 규칙 ID `element-types`·`entry-point` 를 그대로 요구하고, v5 에서는 경고 없이 동작한다.
- 갚는 시점: v5 가 ESLint 새 메이저를 지원하지 않게 되거나 보안 수정이 v7 에만 나올 때. 두 규칙을 `boundaries/dependencies` 정책 하나로 옮기고, 테스트의 규칙 ID 와 `{{ from.captured.slice }}` 템플릿 동작을 다시 확인한다.

### TD-002: CI 를 모든 마일스톤(M6) 이후까지 꺼 둠

- 상태: Open
- 영역: infra
- 위치: `.github/workflows/ci.yml`
- 내용: `pull_request`·`push` 트리거의 브랜치 필터를 존재하지 않는 `mainn`(의도한 오타)으로 바꿔 CI 가 돌지 않는다. 잡 정의(server, web, protocol, commitlint)는 현재 모듈 구조(`:api` 등)에 맞춰 유지한다. 그동안 merge 전 검사는 로컬 `./gradlew build integrationTest` 와 `pnpm lint/typecheck/test`, 커밋 훅(commitlint, lint-staged)에 기댄다.
- 이유: 사용자 결정(2026-11-04). M7(OCI 이전, GitHub Actions 이미지 빌드) 전까지는 CI 실행 비용과 대기 시간이 얻는 것보다 크다.
- 갚는 시점: 모든 마일스톤(M6) 이후(M7 계획, 2026-11-05: M7 은 레지스트리·CI 없이 집 서버 빌드 + ssh 배송으로 했다, ADR-0012). 두 트리거의 `branches: [mainn]` 을 `[main]` 으로 되돌린다. 그때 `gradle/actions/setup-gradle` 빌드 캐시와 Playwright 브라우저 캐시도 함께 검토한다.

### TD-003: Galmuri 를 통째로 번들(부분 집합 없음)

- 상태: 상환됨 (2026-11-16, PR #579) — [#533](https://github.com/JeekLee/loft/issues/533)
- 영역: frontend
- 위치: `apps/web/src/app/fonts.css`, `apps/web/package.json`(`galmuri`)
- 내용: 픽셀 폰트 Galmuri11(약 505 kB)·Galmuri9(약 430 kB) woff2 를 npm 패키지에서 그대로 번들한다. 로그인 화면은 Galmuri11 을, 홈은 Galmuri9 를 처음 쓸 때 통째로 받는다(첫 로드에서 가장 큰 자산). Pretendard 는 패키지의 unicode-range 부분 집합을 쓰므로 해당 없음.
- 이유: 패키지에 부분 집합 파일이 없고, M1 범위에서는 woff2 만 선언해 ttf/bdf 를 빌드에서 빼는 것으로 충분했다. 파일은 해시 이름이라 한 번 받으면 영구 캐시된다.
- 갚는 시점: 첫 로드 크기가 문제가 되거나 맵(M2)에서 Galmuri 를 더 쓰게 될 때. 빌드 시점에 fonttools(`pyftsubset`)로 Latin + KS X 1001 한글(2,350자) 부분 집합을 만들고, 나머지 음절은 unicode-range 로 나눈 두 번째 파일로 둔다(`fonts.css` 와 `test/fonts.test.ts` 갱신).

### TD-004: 아트 검사가 루트 스크립트와 CI 에 없음

- 상태: Open
- 영역: art
- 위치: `packages/art/pyproject.toml`, 루트 `package.json`, `.github/workflows/ci.yml`
- 내용: `packages/art` 는 `package.json` 이 없는 uv 프로젝트라 루트 `pnpm lint`·`test`·`build` 가 돌리지 않는다. 아트 검사(`uv run pytest`, `uv run ruff check`, `uv run ruff format --check`, `uv run loft-art build --check`, `uv run loft-art validate-maps`)는 `packages/art` 에서 손으로 돌린다. 맵이나 생성물이 어긋나도 루트 검사로는 막히지 않는다.
- 이유: M2a 결정(R10). pnpm 작업 공간과 잠금 파일을 아트 트랙에서 건드리지 않고, CI 는 TD-002 로 꺼져 있다.
- 갚는 시점: CI 를 다시 켤 때(TD-002). CI 에 `astral-sh/setup-uv` 아트 잡을 추가하고, 원하면 루트에 `test:art` 스크립트를 둔다. `--check` 는 Pillow 빌드가 같아야 하므로(R13) `uv.lock` 그대로 설치한다.

### TD-005: Phaser 전체 빌드를 지연 청크로 번들

- 상태: Open
- 영역: frontend
- 위치: `apps/web/src/widgets/world-map/ui/engine.ts`(`import Phaser from "phaser"`), `apps/web/package.json`(`phaser`)
- 내용: 맵 엔진 청크(`engine-*.js`)가 Phaser 3 전체 빌드라 약 1.2 MB(gzip 약 328 kB)다. 맵은 이미지·텍스트·도형·카메라·포인터 입력·로더만 쓰는데 물리, 사운드, 타일맵 파서, 파티클 등도 함께 들어간다. 메인 청크와 분리해 지연 로드하므로 로그인·설정 화면에는 영향이 없다.
- 이유: M2 W7 범위에서는 동작과 측정(50 아바타 60fps)이 우선이었다. Phaser 3 는 ES 모듈 트리 셰이킹이 잘 되지 않아 줄이려면 사용자 정의 빌드(webpack `phaser/src` 진입점 또는 Phaser 4 의 모듈 빌드)가 필요하다.
- 갚는 시점: 첫 맵 진입 시간이 문제가 되거나(느린 모바일 회선) Phaser 4 로 올릴 때. 쓰는 모듈만 담은 사용자 정의 빌드로 바꾸고 `mapStats()` 로 회귀를 확인한다.

### TD-006: 월드 부하 스모크가 손으로만 돈다

- 상태: Open
- 영역: realtime
- 위치: `infra/scripts/load-smoke.sh`, `apps/web/playwright.load.config.ts`, `apps/web/e2e/load/{world-load,studio-load}.smoke.ts`, `docs/load-smoke.md`
- 내용: 가짜 클라이언트 50명 스모크(틱 시간, PositionsBatch 지연, 교정·오류·seq 빈 번호)는 `corepack pnpm load:smoke` 로 손으로 돌린다. `pnpm test`, `e2e:live`, CI 어디에도 없다. 한 기계에서 클라이언트와 서버를 함께 돌리므로 네트워크 지연이 없고, 문턱(p95 < 250ms, 틱 p99 < 20ms)은 넉넉한 회귀 경보일 뿐이다.
- 이유: 1분 이상 걸리고 Docker·jar 빌드가 필요해 merge 마다 돌리기 무겁다. CI 는 TD-002 로 꺼져 있다.
- 참고(M3 V8): 스모크가 보지 않는 "멈춘 클라이언트 하나가 다른 사람을 늦추지 않는다"는 이제 `integrationTest` 의 `StalledSocketIT`(진짜 TCP, 매 merge 전 로컬 검증)가 지킨다(KI-009). 이 항목의 나머지(50명 규모 지연·틱 시간)는 그대로다.
- 참고(M4 S8): 작업실 스모크(`corepack pnpm load:smoke:studios`, 작업실 4개 × 8 + 복도 10명, 범위 밖 프레임까지 센다)도 같은 처지다.
- 갚는 시점: CI 를 다시 켤 때(TD-002) 야간 잡으로 넣고 결과 JSON(`LOFT_LOAD_REPORT`)을 남긴다. 또는 운영 서버에서 `loft.world.command` 를 관측하게 되면(현재 actuator 노출은 `dev` 만) 그 값으로 대신한다.

### TD-007: 들어오는 흐름 제어는 소켓 단위뿐이다 (사용자당 소켓 수)

- 상태: Open
- 영역: realtime
- 위치: `apps/server/runnable/server/src/main/java/com/jeeklee/loft/api/realtime/{WorldGateway,InboundBudget,WorldRuntime}.java`, identity-api `MeController`
- 내용: M2 최종 리뷰 I1(Ruling R34)로 소켓마다 프레임 예산(60/s, 버스트 30, 계속 넘으면 1008), `JoinWorld` 1/s, 입장 전 명령 차단, 액터 메일박스 상한(10 000, 넘치면 1013)을 넣었다. 남은 것: (1) 한 계정이 열 수 있는 소켓 수에 상한이 없다. 소켓 N 개면 액터에 닿는 양도 N 배다(입장한 소켓은 계정당 하나지만, 입장하지 않은 소켓도 Ping·`JoinWorld`·`WLD-002` 응답을 만든다). (2) 메일박스 상한은 전체 한도라, 넘치면 그때 보낸 소켓을 닫을 뿐 누가 채웠는지 가리지 않는다. ~~(3) `PUT /api/me/avatar`·`/nickname` 같은 HTTP 에는 앱 수준 속도 제한이 없다(최종 리뷰 Minor 8).~~ M3 V3 에서 갚음: `@RateLimited` + `api.config.RateLimitInterceptor`(사용자 단위 슬라이딩 윈도, `COM-429` + `Retry-After`, 판정 R11).
- 이유: 소켓 예산만으로 한 소켓이 액터를 무한히 채우는 길(I1)은 막혔고, 50명 규모에서 나머지는 Google 로그인 + Cloudflare 로 충분하다고 판단했다.
- 갚는 시점: 더 넓게 열기 전(M7) 또는 남용이 관측되면. 사용자당 열린 소켓 수 상한(`RealtimeConnections` 에서 세어 핸드셰이크에서 거절). HTTP 속도 제한은 M3 V3 에서 넣었다((3)).

### TD-008: prod-app-01 은 pfplay 와 한 신뢰 경계다 (인스턴스 주체·docker 그룹 공유) (M7)

- 상태: Open
- 영역: infra
- 위치: `infra/oci/identity.sh`(동적 그룹 `loft-prod-app`, 정책 `loft-prod-app-backups`), `infra/oci/imds.sh`, VM `/opt/loft/.env.prod`·`/opt/loft/secrets/`
- 내용: `prod-app-01` 의 인스턴스 주체는 `loft-backups-prod` 에 객체를 만들고·나열하고·읽을 수 있다(R7). 같은 VM 의 pfplay 프로세스·컨테이너도 인스턴스 메타데이터로 같은 자격을 얻으므로 loft DB 덤프를 읽거나 새 객체를 쓸 수 있다(덮어쓰기·삭제는 정책이 막는다). 하지만 읽기 권한을 빼도 경계는 좁아지지 않는다: pfplay 러너 사용자가 `docker` 그룹에 있어 root 와 같고, `docker exec` 로 loft 의 PostgreSQL 을 바로 읽을 수 있다. 그래서 VM 전체가 하나의 신뢰 경계이고, 정책은 그대로 둔다(R8). VM 위에서의 복구(O2 `restore-db.sh`)에는 `OBJECT_READ` 가 필요하다.
  - 범위는 덤프와 라이브 DB 보다 넓다(M7 최종 리뷰 m8): `docker` 그룹은 `docker inspect`·`exec`·볼륨으로 `/opt/loft/.env.prod`(DB 비밀번호, Google 클라이언트 시크릿, LiveKit API 키·시크릿)와 터널 자격 증명 `/opt/loft/secrets/cloudflared-loft.json` 까지 읽는다. 터널 자격 증명이 있으면 어디서든 `loft.jeeklee.com` 커넥터를 띄워 사이트를 대신 내보낼 수 있다.
  - 덜어 낸 것: 매일 백업에서 Spring Session 행을 뺀다(`backup-db.sh`, 최종 리뷰 m1). 세션 id 가 곧 쿠키라 덤프가 로그인 수단이 되지 않게. VM 에는 M7 뒤 첫 일반 배포 때 들어간다(TD-013).
  - IMDSv1(최종 리뷰 I1): `/opc/v1/` 은 헤더 없이 인스턴스 주체 인증서를 내주므로, VM 의 웹 프로세스에 GET 하나만 보내게 하는 SSRF 로도 이 자격을 얻는다(코드 실행이 없어도). 막는 스크립트는 `infra/oci/imds.sh`(`areLegacyImdsEndpointsDisabled=true`; `--yes` 가 있어야 바꾸고, `apply.sh` 는 `--with-imds --yes` 일 때만 넘긴다). 상태: **닫힘(2026-11-05), v1 404·v2 200 확인**(사용자 승인 뒤 `infra/oci/imds.sh --yes`, 08:55 KST). 인스턴스 주체를 쓰는 OCI Java SDK 3.97.2(업로드 저장소, M5 P3)는 IMDSv2 만 부른다(`oci-java-sdk-common` 의 `/opc/v2/` + `Authorization: Bearer Oracle`, `/opc/v1` 문자열 없음 — M5 P10 에서 jar 로 확인).
  - pfplay(또는 VM)가 뚫렸다고 보면 돌릴 것: 터널 자격 증명(Cloudflare 에서 터널 토큰 재발급 → `~/work/personal/secrets/loft/cloudflared-loft.json` 교체 → 배포), Google OAuth 클라이언트 시크릿(Google 콘솔에서 재발급 → `infra/.env.prod`), LiveKit API 키·시크릿(새 값 → `infra/.env.prod`), DB 비밀번호(`ALTER ROLE … PASSWORD` 와 `infra/.env.prod` 를 함께), 그리고 모든 세션 무효화(`DELETE FROM loft.spring_session`). 바꾼 값은 다음 배포가 VM 에 쓴다. 버킷의 덤프는 지울 수 없으니(정책) 14일 수명이 지나기를 기다린다.
- 이유: 디스크에 오래 사는 키를 두지 않는 쪽을 골랐고, 한 VM 을 두 서비스가 같이 쓰는 동안은 인스턴스 단위보다 좁게 나눌 수 없다.
- 갚는 시점: loft 를 자기 VM 으로 옮기거나, 덤프를 VM 밖에 둔 키로 암호화할 때(예: `age` 공개 키로 암호화, 개인 키는 VM 밖). 라이브 DB 까지 떼어 내는 것은 VM 분리뿐이다(암호화는 버킷 속 덤프만 지킨다).

### TD-009: DB 백업 실패는 저널에만 남는다 (알림 없음) (M7)

- 상태: Open
- 영역: infra
- 위치: `infra/systemd/loft-db-backup.service`, `infra/scripts/backup-db.sh`
- 내용: 매일 백업이 실패하면 유닛이 `failed` 가 되고 `journalctl -u loft-db-backup` 에만 남는다. 아무에게도 알리지 않으므로 며칠씩 실패해도 모를 수 있다(버킷은 14일만 보관). 지금은 `bash infra/scripts/deploy.sh --status` 로 마지막 결과·시각과 버킷의 최신 객체를 손으로 본다(배포할 때마다 보는 습관).
- 이유: M7 범위에 알림 채널(메일, 웹훅)이 없다. 키 없이 VM 에서 보낼 경로를 고르는 것은 따로 할 일이다.
- 갚는 시점: 운영 알림을 붙일 때. `OnFailure=` 유닛으로 웹훅을 부르거나, 바깥에서 버킷의 최신 객체 나이를 보는 검사(예: 26시간 넘으면 경고)를 둔다.

### TD-010: 운영 이미지는 집 서버에서만 빌드된다 (빌드·배포의 단일 지점) (M7)

- 상태: Open
- 영역: infra
- 위치: `infra/scripts/deploy.sh`, ADR-0012
- 내용: `corepack pnpm run deploy` 는 메인 체크아웃이 있는 집 서버(aarch64)에서 이미지를 만들고 ssh 로 `prod-app-01` 에 보낸다. 집 서버가 꺼지거나 회선이 끊기거나, 집 IP 가 바뀌어 NSG 의 SSH 규칙(집 IP 만 22)에 막히면 새 배포를 할 수 없다. VM 에서는 `deploy.sh --rollback` 이 쓰는 최근 3 SHA 만 다시 띄울 수 있다. 배포에 필요한 시크릿(`infra/.env.prod`, 터널 자격 증명, Google 값)도 집 서버에만 있다.
- 이유: 레지스트리 자격 증명도 소스도 VM 에 두지 않고, CI 는 꺼져 있다(TD-002). 지금 규모에서는 가장 단순한 길이다(R6).
- 갚는 시점: CI 를 다시 켤 때(TD-002). GitHub Actions arm64 빌드 → 레지스트리 → VM pull 로 옮기거나, 적어도 시크릿 사본과 빌드할 수 있는 두 번째 aarch64 머신을 둔다. 집 IP 가 바뀌면 그 전에 `infra/oci/nsg.sh` 의 SSH 출처를 고친다.

### TD-011: Cloudflare DNS 를 손으로 고친다 (M7)

- 상태: Open
- 영역: infra
- 위치: Cloudflare 대시보드(`jeeklee.com` 영역), `infra/livekit/README.md`, `infra/oci/README.md`
- 내용: `lk.loft.jeeklee.com`·`turn.loft.jeeklee.com`(A → `140.245.68.250`, DNS only)은 사람이 대시보드에서 넣었다. 레포에 레코드가 없으니 고정 IP 를 바꾸거나 이름을 늘릴 때 코드로 확인하거나 되돌릴 수 없다. 웹 `loft.jeeklee.com` 은 터널 CNAME 이라 VM 이전과 상관없다.
- 이유: 레포·시크릿에 Cloudflare API 토큰이 없다(터널 로그인 인증서 `~/.cloudflared/cert.pem` 만 있다).
- 갚는 시점: DNS 를 한 번 더 바꿔야 할 때. 영역 하나에 한정된 `DNS:Edit` 토큰을 시크릿 폴더에 두고, 레코드를 확인·적용하는 멱등 스크립트(`infra/oci/` 의 방식)를 만든다.

### TD-012: 집 서버의 옛 운영 스택을 컷오버 7일 뒤에 지운다 (M7)

- 상태: Open
- 영역: infra
- 위치: 집 서버의 compose 프로젝트 `loft`(멈춘 컨테이너 4개, 볼륨 `loft_postgres-data`), `~/loft-cutover/`(컷오버 덤프, 0700), `docs/runbooks/cutover-oci.md` 6.2
- 내용: 컷오버 뒤 롤백(런북 B)을 위해 집 스택과 볼륨을 멈춘 채 남겨 두었다. 메인 체크아웃에서 실수로 `up` 하면 커넥터와 DB 가 둘이 된다(KI-023).
- 이유: 7일 동안은 집 DB 로 바로 되돌릴 수 있어야 한다.
- 갚는 시점: 컷오버 + 7일(2026-11-12, 컷오버 날짜가 다르면 그 날짜 + 7일). **롤백 B(런북)를 했다면 이 항목은 취소다**(집이 다시 운영). 런북 6.2 의 관문이 모두 통과할 때만 지운다: `deploy.sh --status` 가 `marker tunnel-armed: SET`, `tunnel-connectors.sh --expect oci`, 집 `server`·`web`·`cloudflared` 가 하나도 돌지 않음. 그다음 마지막 덤프를 남기고 `down` + `docker volume rm loft_postgres-data` 를 한다(6.2 의 한 덩어리 명령). 6.2 블록은 컷오버 덤프(집 `~/loft-cutover/loft-home-<UTC>.dump`·`.counts`, VM `/opt/loft/backups/cutover-*.dump.zst`)도 함께 지운다. 사용자 데이터와 세션 id 를 담고 있고 보관 규칙이 없기 때문이다. 그 뒤 이 항목을 Paid 로 바꾼다. `~/loft-cutover/loft-home-final.dump` 하나만 남는다. 버킷에 매일 백업이 14개 쌓이면(2026-11-19 무렵) 그것도 지운다.
  - 컷오버는 2026-11-05 KST(2026-11-04 UTC)에 끝났다(런북 실행 기록). **제거 날짜: 2026-11-12**, 6.2 의 관문(`marker tunnel-armed: SET`, `tunnel-connectors.sh --expect oci`, 집 `server`·`web`·`cloudflared` 정지)을 모두 통과할 때만.

### TD-013: M7 뒤 첫 일반 배포가 확인할 것 (컷오버는 일회용 빌드 `0f283ca`) (M7)

- 상태: Open
- 영역: infra
- 위치: `infra/scripts/deploy.sh`, `infra/scripts/backup-db.sh`, `docs/runbooks/cutover-oci.md`(실행 기록, 6.4), Ruling R16
- 내용: 컷오버는 `main` 이 아닌 일회용 빌드 `0f283ca`(= 제품 `c7f5340` + 인프라 `fb15a61`)로 했고, 런북 6.4(장착 상태의 일반 배포)는 `--status` 로 대신했다. 그래서 다음은 아직 운영에서 돌아 본 적이 없다:
  - 장착 상태의 `corepack pnpm run deploy`(경고 없이 `--profile tunnel`, 공개 스모크, `done -> https://loft.jeeklee.com`).
  - M7 최종 수정의 `backup-db.sh`(Spring Session 행 제외). VM 의 `/opt/loft/scripts/backup-db.sh` 는 다음 일반 배포 전까지 옛 파일이다(**M7 뒤 첫 배포 대기**).
  - `deployed-tags` 를 최근 3개로 줄이는 이력 정리.
- 확인된 범위: M21은 2026-11-16에 `6f532c64`를 일반 배포했고 공개·로컬 스모크와 배포 전 백업 복원 비교(25개 테이블 일치), 롤백 태그 3개를 확인했다(M21 실행 레저 `M21-final-report.md`). 다만 배포 뒤 VM 백업 스크립트 교체·수동 백업 및 Spring Session 제외 확인 기록은 이 자료에 없어, 일반 배포 성공만으로 전체 상환을 단정하지 않는다. 위 목록은 컷오버 당시의 기록이다.
- 이유: 컷오버 동안 제품을 바꾸지 않기로 했다(플래너). 장착 뒤에는 worktree 시험 모드가 거절하므로, 일반 배포는 `main` 의 HEAD 를 내보낸다.
- 갚는 시점: M7 뒤 첫 일반 배포(보통 M3). 그 배포는 `main` 의 HEAD 를 내보내므로 플래너의 배포 잠금 아래에서 한다. 끝나면 `bash infra/scripts/deploy.sh --status`(`configured tag` = `running:` = 그 SHA, `marker tunnel-armed: SET`, `rollback tags` 3개 이하)와 수동 백업 한 번(`ssh prod-app-01 'sudo systemctl start loft-db-backup.service; journalctl -u loft-db-backup -n 5 --no-pager -o cat'` → `uploaded …`)을 확인하고 이 항목을 Paid 로 바꾼다. 확인하고 싶으면 그 덤프를 `restore-db.sh --compare` 로 되살려 `loft.spring_session` 이 0 인지 본다.

### TD-014: LiveKit 부하를 운영 VM(A1)에서 재지 않았다 (M3)

- 상태: Open
- 영역: infra
- 위치: `infra/scripts/voice-smoke.sh`, `docs/load-smoke.md` "음성", `infra/compose.prod.yml`(`livekit` 상한 1코어·1g)
- 내용: 20명이 모두 서로 듣는 최악(400 스트림)에서 LiveKit 은 개발 기계(Cortex-X925)로 평균 0.56코어를 썼다. 운영 VM 의 Ampere A1 은 코어당 더 느려서 같은 부하가 컨테이너 상한 1코어에 걸릴 수 있다(추정, 잰 값 아님). 50명 최악은 상한을 넘는다. 상한에 걸리면 그 SFU 의 모든 통화가 끊기거나 소리가 깨진다.
- 이유: VM 에는 pfplay 운영이 같이 돌고, 음성 플래그를 켜기 전 M3 범위에서는 집 기계의 상대 비교로 충분하다고 봤다. 실제 사용자 대부분은 무리로 나뉘고 일부만 말한다.
- 갚는 시점: 음성 플래그를 켠 첫 배포 뒤 사람이 적은 시간에 `voice-smoke.sh` 를 VM 에서 20명으로 돌려(스크립트와 Docker 만 필요) `docs/load-smoke.md` 에 A1 수치를 적는다. 상한에 가까우면 LiveKit 상한을 1.5코어로 올리거나(pfplay 여유 확인), 건물 정원·듣기 반경을 줄인다.

### TD-015: 계정 삭제가 작업실과 대기 중인 신청을 정리하지 않는다 (M4)

- 상태: 상환됨 (2026-11-16, PR #555) — [#538](https://github.com/JeekLee/loft/issues/538)
- 영역: backend
- 위치: `apps/server/contexts/studio/studio-infra`(리스너 없음), KI-029
- 내용: `UserDeletedEvent` 를 받는 studio 쪽 리스너가 없어 탈퇴한 주인의 작업실이 ALLOCATED 로 남고, PENDING 신청도 남는다(M4 최종 리뷰 M2).
- 이유: M4 범위 밖. 관리자가 "탈퇴한 사용자"를 보고 회수·거절한다(KI-029).
- 갚는 시점: M5 또는 다음 studio 작업. `AFTER_COMMIT` 리스너(`REQUIRES_NEW`)로 작업실을 반납 처리(문 안의 사람은 `StudioClosed`)하고 대기 중인 신청을 거절(또는 삭제)한다. IT 로 고정한다.

### TD-016: 스튜디오 릴레이가 이벤트마다 목록 전체를 읽는다 (M4)

- 상태: Open
- 영역: backend
- 위치: `apps/server/contexts/world/world-infra/.../studio/StudioDirectoryAdapter.java`(`find`)
- 내용: `find(id)` 가 `queries.directory()` 로 모든 작업실을 읽고 메모리에서 거른다. 이벤트마다 O(작업실 수)(S5 리뷰 M5, 최종 리뷰 M8).
- 이유: M4 규모(작업실 몇 개)에서는 문제없다.
- 갚는 시점: 작업실이 수십 개를 넘거나 릴레이 지연이 보일 때. `StudioQueries.find(id)` 를 더한다.

### TD-017: 거절 알림(REJECTED)의 통합 테스트가 없다 (M4)

- 상태: 상환됨 (2026-11-12, `4820ce6b`)
- 영역: backend
- 위치: `apps/server/runnable/server/src/test/java/com/jeeklee/loft/notification/NotificationIT.java`, `apps/server/runnable/server/src/test/java/com/jeeklee/loft/api/realtime/NotificationRealtimeIT.java`
- 내용: M20의 `NotificationIT`가 실제 신청 거절 뒤 사유 저장·알림 push를, `NotificationRealtimeIT`가 `STUDIO_REJECTED`의 실시간 전달을 검증한다. 아래는 상환 전 기록이다. REJECTED 알림은 `StudioEventRelayTest`·`WorldMessagesTest` 로만 확인한다(S5 리뷰 M7, 최종 리뷰 M10).
- 이유: 계획의 IT 목록은 승인만 요구했다.
- 갚는 시점: 다음에 `StudioRealtimeIT` 를 고칠 때. 승인 IT 에 거절 하나를 더한다.

### TD-018: 테스트 전용 생성자 오버로드가 `studios=false` 를 기본으로 둔다 (M4)

- 상태: 상환됨 (2026-11-13, `7ae71dd4`)
- 영역: backend
- 위치: `RealtimeWebSocketHandler`(4인자), `WorldGateway`(5인자), `WorldOutbound`(6인자), `WorldRuntime`(6인자) — 모두 `apps/server/runnable/server/src/main/java/com/jeeklee/loft/api/realtime/`
- 내용: `7ae71dd4`가 출시된 서버 `studios` 플래그와 그 분기를 제거해 `studios=false` 기본값 문제를 없앴다. 아래는 상환 전 기록이다. 테스트만 쓰는 오버로드가 늘었고, 플래그를 조용히 꺼 두어 테스트가 틀린 모드를 볼 수 있다(S5 리뷰 M8, 최종 리뷰 M11). 운영 기본은 이제 켜짐이다.
- 이유: 단위 테스트를 짧게 쓰려고.
- 갚는 시점: 다음에 이 클래스들을 고칠 때. 작은 빌더나 명시적 설정 값으로 줄인다. ADR-0042는 출시 플래그 및 관련 오버로드를 제거했다.

### TD-019: M2 회귀 테스트가 고치기 전 코드에서도 통과한다 (M4)

- 상태: Open
- 영역: backend
- 위치: `apps/server/contexts/world/world-app/src/test/java/com/jeeklee/loft/world/application/actor/`(S4 의 M2 회귀 테스트)
- 내용: 구현자가 밝힌 대로 그 테스트는 고치기 전 코드에서도 실패하지 않는다. 동작을 적어 둘 뿐 지키지 못한다(S4 재리뷰 N2, 최종 리뷰 M13).
- 이유: 회귀를 재현하는 순서를 단위 테스트로 만들기 어려웠다.
- 갚는 시점: 그 경로를 다시 고칠 때. 고치기 전 코드에서 실패하는 테스트로 다시 쓰거나, 이름에서 "회귀"라는 주장을 뺀다.

### TD-020: 라이브·부하 하네스가 쿠키·XSRF·개발용 로그인 코드를 따로 가진다 (M4)

- 상태: Open
- 영역: frontend
- 위치: `apps/web/e2e/live/live-client.ts`, `apps/web/e2e/load/harness.ts`; `ClientBodyInit` 은 세 곳(`live-client.ts`, `studio-load.smoke.ts`, `world-load.smoke.ts`)
- 내용: 같은 HTTP 세션 코드가 두 벌이다(S8 리뷰 M4, 최종 리뷰 M25).
- 이유: 두 Playwright 설정이 서로 다른 디렉터리를 본다.
- 갚는 시점: 다음에 하네스를 고칠 때. 공용 e2e 헬퍼 모듈 하나로 모은다.

### TD-021: 정원 시나리오가 실패하면 봇을 정리하지 않는다 (M4)

- 상태: Open
- 영역: frontend
- 위치: `apps/web/e2e/live/studio.spec.ts`(정원 시나리오)
- 내용: 성공했을 때만 public-1 의 봇을 내보낸다. 중간에 실패하면 봇이 10초 유예 동안 방에 남아 같은 서버에서의 재시도(`--repeat-each`, `--retries`)가 STU-001 로 실패할 수 있다. 새로 띄운 서버에서는 영향 없다(S8 리뷰 M5, 최종 리뷰 M26).
- 이유: 정상 경로만 정리했다.
- 갚는 시점: 그 spec 을 다시 고칠 때. `afterEach`/`finally` 에서 봇을 내보내고(LeaveStudio) 닫는다.

### TD-022: APPROVED 알림 문장이 층·칸이 없으면 깨진다 (M4)

- 상태: Open
- 영역: frontend
- 위치: `apps/web/src/widgets/studio-notice/ui/StudioNoticeCards.tsx`
- 내용: 층이나 칸이 null 이면 문장이 어색해진다. 서버가 APPROVED 에는 늘 위치를 넣으므로 지금은 일어나지 않는다(S7 리뷰 M6, 최종 리뷰 M19).
- 이유: 생성 타입이 nullable 이지만 서버 계약상 채워진다.
- 갚는 시점: 알림 카드를 다시 고칠 때. 위치가 없으면 위치 없는 문장을 쓴다.

### TD-023: ID3 태그를 2021년 이후 릴리스가 없는 jaudiotagger 3.0.1 로 읽는다 (M5)

- 상태: Open
- 영역: backend
- 위치: `apps/server/contexts/upload/upload-infra/src/main/java/com/jeeklee/loft/upload/infrastructure/mp3/FileMp3Probe.java`(`readTag`), `apps/server/gradle/libs.versions.toml`(`jaudiotagger`)
- 내용: 계획은 "유지되는 Java mp3 태그 라이브러리"를 요구했다. jaudiotagger 의 마지막 Maven 릴리스는 3.0.1(2021-10)이다. 쓰는 범위는 좁다: 경계가 정해진 ID3v2 바이트에서 제목·아티스트·그림만 읽고, 읽기 실패는 무시한다(오디오 판정은 자체 `MpegFrameScanner`). 판정 R31(M5 P2 리뷰 M6)로 받아들였다.
- 이유: 대안(mp3agic 2017, Tika 는 무겁다)이 더 낫지 않다. 사용처가 `FileMp3Probe.readTag` 한 곳뿐이라 바꾸기 쉽다.
- 갚는 시점: jaudiotagger 에 보안 문제가 알려지거나, 유지되는 대체 라이브러리가 나오거나, 태그 읽기 범위를 넓힐 때. `readTag` 뒤에서 바꾼다.

### TD-024: 객체·DB 및 커밋 뒤 정리 실패를 맞추는 복구가 일부 없다 (M5)

- 상태: 상환됨 (2026-11-16, PR #562) — [#539](https://github.com/JeekLee/loft/issues/539)
- 영역: backend
- 위치: `apps/server/contexts/upload/upload-app/src/main/java/com/jeeklee/loft/upload/application/service/UploadService.java`(`upload`, `replaceCover`), `apps/server/contexts/upload/upload-infra/src/main/java/com/jeeklee/loft/upload/infrastructure/cleanup/ObjectRemovalSweeper.java`, `apps/server/contexts/playback/playback-infra/src/main/java/com/jeeklee/loft/playback/infrastructure/{upload/UploadQueueCleanup,studio/StudioQueueCleanup}.java`; 해결 뒤: `upload-app` `application/port/ObjectWriteJournal.java`·`application/service/ImageObjects.java`, `upload-infra` `persistence/ObjectWriteJournalImpl.java`, `playback-app` `application/service/StudioChannelReconciler.java`, `playback-infra` `infrastructure/studio/StudioChannelSweeper.java`
- 내용: (1) PUT 뒤 DB 커밋 전에 프로세스가 죽으면 어떤 행도 대기열도 모르는 비공개 객체가 남는다(P2 M7, 저장 비용). (2) P6 리뷰 M4 에서 미룬 커밋 뒤 정리 실패도 이 항목에 포함한다: 회수·반납 이벤트의 채널 삭제가 DB 장애로 실패하면 이전 작업실의 채널·항목 행이 남는다. 새 분양은 새 작업실 id 를 쓰므로 재사용되지는 않지만 단순 저장 비용만의 문제라고 보지는 않는다. 현재 리스너는 로그만 남기며 재시도·작업실 존재 대조가 없다.
- 해결한 부분: 업로드 삭제 뒤 큐/홀 정리 실패·이벤트 누락으로 남던 죽은 참조는 R40 복구 점검으로 해결했다. 점검이 메모리 슬롯뿐 아니라 DB 의 모든 업로드 참조를 조회하고, 업로드가 실제로 없으면 업로드 → 채널 잠금 순서로 제거한다. 조회 오류는 삭제로 간주하지 않고 다음 점검에서 재시도한다. `UploadDeletionRaceTest` 는 누락 이벤트/재시작 뒤 미접근 홀, 실패한 정리 뒤 회복을 검증한다. 성공 이벤트와 추가가 경합하던 I2 는 별도 원자성 문제였으며 같은 수정에서 잠금으로 막았다.
- 이유: 단일 인스턴스 M5 에서는 낮은 빈도의 저장소 고아·옛 작업실 행 복구를 이월한다(P6 M4 수용). 업로드 재생 참조 복구는 더 이상 이월하지 않는다.
- 갚는 시점(당시 계획, 아래 해결로 대체 — 버킷 목록 대조 대신 쓰기 의도 기록을 썼다): M6 전 또는 `Clearing the queue of studio … failed` 로그/저장소 고아 누적이 보이면. 하루 이상 된 `uploads/`·`covers/` 객체와 DB 를 대조하고, 없어진 작업실의 채널 행을 재시도 가능한 작업/존재 대조로 정리한다. P3/P10 은 이미 끝났으므로 과거 단계로 상환 시점을 두지 않는다.
- 해결(TD1, #539): (1) 문 사진의 쓰기 의도 기록(`ObjectWriteJournal`, 표 `loft.image_write_intents` — 이름은 그대로 두고 이제 upload BC 의 모든 객체를 다룬다)을 mp3·커버로 넓혔다. `upload`·`replaceCover` 는 PUT 전에 모든 키의 의도를 자기 트랜잭션으로 커밋하고, 행 트랜잭션이 소유자 잠금 다음에 의도를 지운다(`claim`). 하나라도 이미 없으면(점검이 가져감) `UPL-008` 로 행을 커밋하지 않는다. 실패한 변경의 정리는 지우지 못한 객체의 대기열 추가와 의도 삭제를 한 트랜잭션으로 하고, 그것마저 실패하면 의도가 남는다. 남은 의도는 `ObjectRemovalSweeper`(10분)의 `ImageObjects.reconcile` 이 1시간 유예 뒤 제거 대기열로 옮기고 `removeQueuedObjects` 가 지운다(행이 가리키는 키는 지우지 않음). 버킷 목록은 쓰지 않는다. (2) `StudioChannelReconciler`(playback-app, `StudioChannelSweeper` 가 `loft.playback.studio-reconcile-interval` 기본 10분마다)가 저장된 `studio:*` 채널을 키 순서로 100개씩, 한 번에 최대 10쪽 훑어 작업실 BC 가 활성이 아니라고 답한 채널(DB 조회, 끝난 작업실은 다시 활성이 되지 않고 새 분양은 새 UUID v7)을 `QueueService.clear` → `PlaybackEngine.close` 로 지운다(엔진 잠금 → 채널 행 FOR UPDATE → 항목, KI-055 순서). 조회 실패는 사라짐으로 보지 않는다. 리스너는 즉시 정리를 그대로 하고 실패하면 로그 뒤 점검이 재시도한다. 검증: `UploadOrphanRecoveryIT`, `StudioQueueReconcileIT`, `UploadServiceTest`, `StudioChannelReconcilerTest`.

### TD-025: OCI 읽기 PAR 캐시가 프로세스마다이고 첫 목록에서 PAR 을 하나씩 만든다 (M5)

- 상태: Open
- 영역: backend
- 위치: `apps/server/contexts/upload/upload-infra/src/main/java/com/jeeklee/loft/upload/infrastructure/storage/OciObjectStore.java`
- 내용: 읽기 URL(객체 한정 ObjectRead PAR, 1시간)은 서버 메모리에서 재사용한다(15분 이상 남으면). 재시작하면 캐시가 비어, 커버 N개를 보이는 목록 응답은 PAR 생성을 N번 차례로 부른다(한 번에 수십 ms, OCI 장애 때는 호출마다 최대 약 10초 — `OciClientSettings`). 같은 키의 동시 미스 두 개는 PAR 을 둘 만든다(둘 다 동작, 남는 것은 만료 뒤 하루 정리가 지운다). 옛 프로세스의 PAR 은 만료까지 남는다.
- 이유: Loft 규모(사용자 수십, 업로드 1인 200MB)에서는 지연이 보이지 않고, PAR 은 무료이며 수 제한이 문제 되지 않는다(P3 리뷰 M6).
- 갚는 시점: 목록 응답 지연이 보이거나 버킷의 PAR 수가 수천을 넘을 때. 키별 생성 단일화(`computeIfAbsent` 식 진행 중 future), 목록의 커버 URL 을 병렬로 만들기, 또는 커버만 같은 출처 캐시 프록시로 돌리기.

### TD-026: 재생에 서버 쪽 지표가 없다 (곡 넘어감 지각은 부하 스모크만 잰다) (M5)

- 상태: Resolved (M6 F3, 2026-11-05)
- 영역: backend
- 위치: `apps/server/contexts/playback/playback-app/src/main/java/com/jeeklee/loft/playback/application/service/PlaybackEngine.java`, `apps/server/contexts/playback/playback-infra/src/main/java/com/jeeklee/loft/playback/infrastructure/scheduler/ExecutorPlaybackScheduler.java`, `apps/server/runnable/server/src/main/java/com/jeeklee/loft/api/realtime/PlaybackRequests.java`, `apps/web/e2e/load/playback-load.smoke.ts`
- 내용: 월드 액터는 명령마다 시간을 재지만(`loft.world.command`), 재생은 곡 끝 타이머가 얼마나 늦게 돌았는지, 1초 점검이 몇 번 고쳤는지(끝났는데 재생 중, 점유 불일치), `playback-push` 대기열 깊이·버린 수(가득 차면 WARN 만), 채널 잠금 대기 시간을 재지 않는다. 지금 아는 것은 부하 스모크가 클라이언트에서 잰 "곡이 끝난 서버 시각 → 다음 상태 도착" 뿐이다(2026-11-05, 같은 기계: p99 33ms).
- 이유: 단일 인스턴스·수십 명 규모에서 스모크 수치가 목표(p99 < 50ms)보다 한참 아래이고, M5 범위가 이미 넓다.
- 갚는 시점: 운영에서 곡이 늦게 넘어간다는 말이 나오거나 M6(perform, 타이밍이 더 빡빡함) 전에. Micrometer 타이머 `loft.playback.advance.lateness`(예정 시각 → 처리 시각), 카운터 `loft.playback.sweep.fixed{kind}`, 게이지 `loft.playback.push.queue`. 액터가 아니므로 엔진에 `Clock` 과 같이 지표 포트를 주입한다.
- 해결: `PlaybackMetrics` 포트와 `api.realtime.MicrometerPlaybackMetrics`로 곡 경계 커밋 뒤 `loft.playback.advance.lateness` 타이머, `loft.playback.channel.lock.wait` 타이머(p50/p95/p99), `loft.playback.sweep.fixed{kind=end|occupancy}` 카운터, `loft.playback.push.queue` 게이지와 `loft.playback.push.dropped` 카운터를 추가했다. `loft.playback.delay.boost`는 활성 채널 중 가장 큰 boost(ms)이며 채널·사용자별 meter를 늘리지 않는다. IDLE/close에서 boost 관측값을 지운다. 주기 점검 자체의 병렬화는 TD-027에 남긴다.

- M6 F10 확인: 서버 지표 구현/검증은 F3 보고서, 브라우저+재생 부하 측정은 `docs/load-smoke.md` 로 추적한다.

### TD-027: 복구 점검이 느린 채널 하나를 기다리면 전체가 늦어진다 (M5 최종 리뷰 M4)

- 상태: Open
- 영역: backend
- 위치: `PlaybackEngine.sweep`, `ExecutorPlaybackScheduler.every`
- 내용: 점검은 채널 잠금·DB 작업과 업로드 참조 복구를 순서대로 수행하고 중복 실행을 막는다. 느린 조회/채널 하나가 뒤 채널의 복구를 지연시킨다. 정상 곡 끝 타이머는 독립 실행된다.
- 갚는 시점: M6 이후 별도 후속 작업으로 명시적으로 연기한다(2026-11-05 최종 리뷰 M3). 제한된 독립 병렬 복구와 슬롯별 진행 중 가드를 도입하고, 멈춘 채널이 다른 채널 복구를 막지 않는 테스트와 점검 지연 측정을 추가한다. 정상 종료 타이머 지표(TD-026 해결)와 정상 네트워크 부하 결과는 이 복구 한계의 해결 증거가 아니다.

### TD-028: 음성 출력이 공유 마스터 게인을 거치지 않는다 (M5 최종 리뷰 M5)

- 상태: Resolved (M6 F6)
- 영역: frontend
- 위치: `apps/web/src/entities/voice/lib/web-audio-output.ts`
- 내용: 받은 음성의 게인은 `ctx.destination` 에 직접 연결하고 mp3 는 `sharedAudio.master()` 로 간다. 공유 컨텍스트(R41)만으로 그래프 목적지가 같아지지는 않는다. 현재 마스터는 unity 이고 사용자용 마스터 조절이 없어 M5 청취 회귀는 아니다.
- 해결: `createBrowserVoice` 가 `sharedAudio.master()` 를 출력 목적지로 주입한다. F10 최종 믹스 녹음도 이 master 를 탭한다. 단위 테스트와 실제 SDK·공유 오디오 그래프 통합 테스트가 음성 GainNode → master 연결을 확인한다.
- 갚는 시점: M6 또는 마스터 조절을 추가하기 전. 출력 목적지를 주입해 음성도 마스터로 연결하고 실제 그래프 목적지를 검증한다.

### TD-029: 오프셋 미세 보정이 seek 직후 버퍼링을 다시 잴 수 있다 (M5 최종 리뷰 M7)

- 상태: Open
- 영역: frontend
- 위치: `apps/web/src/shared/lib/playback/drift.ts`(`realign`), KI-037
- 내용: R38 의 즉시 보정은 3초 휴지를 건너뛴다. 버스트 Pong 이 로드/seek 직후 오면 버퍼링을 오차로 보고 다시 seek 할 수 있다. 조기 시계 보정과 ≤150ms 라이브 기준은 유지해야 한다.
- 갚는 시점: M6 전 또는 반복 seek 관측 시. 오프셋 이동과 버퍼링을 구분하거나 준비 완료 때 대기 중인 미세 점검을 합쳐 실행한다.

### TD-030: 재생 부하 측정 중 청중 이동을 검증하지 않는다 (M5 최종 리뷰 M9)

- 상태: Open
- 영역: test
- 위치: `apps/web/e2e/load/playback-load.smoke.ts`, `docs/load-smoke.md`
- 내용: 초기 입장 때 기준점 전 상태는 별도 집계하고, 범위 밖 0 및 지각 p99 측정은 정지한 봇으로 수행한다. 따라서 반복 입장·퇴장·엘리베이터 이동 중 채널 범위의 정확성은 그 수치로 입증되지 않는다.
- 갚는 시점: M6 전 부하 하네스 확장. 정지 지각 측정을 유지하고 이동 단계를 추가해 각 기준점 전 허용 경계와 이후 올바른 채널 상태/범위 밖 0 을 구분해 검증한다.

### TD-031: 휴대폰 직접 부르기는 실기기 검증 뒤 재검토한다 (M9 R14/R24)

- 상태: Open
- 영역: frontend / audio
- 위치: `features/queue-add`, `app/perform-binding.ts`
- 내용: `(pointer: coarse)`이며 `(any-pointer: fine)`가 없는 기기는 직접 부르기 체크박스를 비활성화하고 “공연은 PC에서 해 주세요”를 표시한다. 보정 창과 마이크·sender를 시작하지 않는다. 일반 곡 추가(내 업로드 포함), 공연 듣기와 토크백은 유지한다. PC에서 넣은 공연의 차례가 휴대폰에서 오면 sender만 막고 안내한다. 기존 프로토콜에는 공연 거절 명령이 없어 서버의 정상 곡 종료가 원래 위치를 복원할 때까지 부스에 남으며 청중에게는 보컬 없이 반주가 들린다(승인된 예외).
- 갚는 시점: Android Chrome 실기기 체크리스트에서 내장·유선·Bluetooth 입출력 보정과 지연, 화면 꺼짐·백그라운드 복귀를 확인한 뒤 공연 지원 및 거절 경로를 재검토한다. 에뮬레이터 검증은 이 부채를 닫지 않는다.

### TD-032: Android 실기기 검증이 남아 있다 (M9)

- 상태: Open
- 영역: test / audio
- 내용: 물리 Android 기기 확인은 아직 남아 있다. [사용자의 실기기 확인(user's real-device check)](../.superpowers/sdd/2026-11-05-m9-soundcloud-mobile/android-checklist.md)에서 화면 꺼짐·앱 전환·복귀와 내장·유선·Bluetooth를 확인한다. TD-031의 휴대폰 공연 제한은 유지한다.
- 내용: M21 `af812cf2`에서 실제 SoundCloud live 경로를 `LOFT_E2E_SOUNDCLOUD_REAL=1` 명시 실행으로 분리했다(`apps/web/e2e/live/README.md`, `support/live-env.ts`). 기본 live는 가짜 제공자를 쓰며 실서비스 통과를 뜻하지 않는다. 실제 제공자 검증 경로의 부재는 해소됐고 Android 실기기 확인만 남는다.
- 갚는 시점: 사용자 Android 실기기 체크리스트 완료. 실제 SoundCloud 경로는 릴리스 시 명시 실행으로 별도 확인한다.

### TD-033: 라이브 재생 late-comer 시각 검증의 호스트 부하 민감도 (M11)

- 상태: Open
- 영역: realtime / test
- 위치: `apps/web/e2e/live/playback.spec.ts`
- 내용: 150ms 검증 실패가 변경 없는 `be5d54ac`에서도 재현됐다(KI-049). 공유 호스트 부하와 실제 재생 오차를 분리할 증거가 더 필요하다.
- 확인된 범위: M21은 실패 시 시각 표본·재생 상태·호스트 부하 진단을 추가했다(`af812cf2`). L 단위에서 4/4 실행의 차이가 100ms 이하였고, 2026-11-14 최종 live도 62/0/2로 2회 연속 통과했다(`650dda30`). 다만 L 보고서는 L4를 재현되지 않은 항목으로 기록하며 부하 민감도의 원인·수정은 확정하지 않았다. 남은 범위는 높은 부하에서 재발 시 진단 자료로 원인을 분리하는 것이다. 150ms 한도는 유지하므로 전체 상환으로 바꾸지 않는다.
- 갚는 시점: 재생 검증 후속 작업에서 부하·시계·브라우저 관측을 함께 기록하고 안정적인 검증 조건을 정한다. 현재 허용 오차를 완화하지 않는다. M12 R23/K2Q에서도 변경 없는 `eb756278`에 278.907 / 163.844 / 257.377ms 실패가 3/3 재현됐다(호스트 부하 약 80). 최종 통합 live 검증은 조용한 호스트에서 공유 `heavy.sh`의 timing 전용 `--exclusive`로 실행하고, 로그·부하를 남긴다.

### TD-034: hermetic 지도 시작·이동 표본 검사의 호스트 부하 민감도 (M11b)

- 상태: 상환됨 (2026-11-14, `650dda30`)
- 영역: frontend / test
- 위치: `apps/web/e2e/notices.spec.ts`(움직이는 이름표 회피, `samples.travel` 임계값), `apps/web/e2e/interaction-prompt.spec.ts`(카메라 준비 대기 `expect.poll` 5초), `apps/web/src/app/settings-window.test.tsx`(전체 실행 중 MSW 미처리 `GET /api/notices`)
- 내용: M21 `d6903b54`의 지도·카메라 준비 신호, `d468ba10`의 명시적 시계 진행과 프레임 표본으로 시간 창 의존을 제거했다. 설정 창 테스트는 `createBulletinMock().handlers`로 `/api/notices`를 처리한다. `650dda30`의 최종 hermetic은 기본 3회와 느린 4코어 1회 모두 325/0/5로 통과했다. 아래는 상환 전 기록이다. 공유 호스트의 부하 평균이 20–60 일 때 카메라가 5초 안에 준비되지 않거나, 표본 창 안에서 아바타 이동량이 임계값보다 작아 실패한다. 다시 돌리면 통과한다. M11b 에서 번갈아 돌린 A/B(N2 이전 main 1/3 실패, N2 0/3 실패)로 변경과 무관한 기존 부하 민감도임을 확인했다. `settings-window.test.tsx` 는 pre-push 전체 실행에서 한 번 실패했고 단독 6/6 통과했다.
- 이유: 임계값이나 대기를 그냥 늘리면 실제 회귀를 가릴 수 있다. 부하와 무관한 검증 조건(프레임 수 기준 표본, 카메라 준비 신호, 명시적 MSW 처리기)을 먼저 정해야 한다.
- 갚는 시점: 다음 지도·셸 테스트 정비 때. 시간 대신 프레임·이벤트 기준으로 기다리고, `/api/notices` 처리기를 설정 창 테스트에 넣는다. 허용 오차를 완화하지 않는다.

### TD-035: 교체된 신고 문 사진의 증거 보관 (M12 R10)

- 상태: Open (M12 범위 밖)
- 영역: moderation / upload
- 내용: 신고에는 작업실 id·사진 버전만 남고 옛 객체는 교체·삭제 시 정리된다. 관리자에게 현재 사진과 “신고 뒤 바뀜”을 보여 주지만 신고 당시 사진을 복원할 수 없다(KI-053).
- 갚는 시점: 신고 운영 정책을 정할 때 보관 기간·접근 권한·삭제 정책을 합의하고 증거 스냅샷 수명주기를 설계한다. 일반 문 사진을 무기한 보관하지 않는다.

### TD-036: 관리자 문 사진 내리기의 주인 알림 (M12 R11)

- 상태: Open (M12 범위 밖)
- 영역: studio / notification
- 내용: 관리자 내리기는 사진을 지우지만 주인에게 사유나 알림을 보내지 않는다. 주인은 기존 속도 제한 안에서 다시 올릴 수 있다(KI-053).
- 갚는 시점: 운영에 필요해지면 알림 종류·사유·재업로드 정책을 정하고 기존 알림 흐름에 연결한다.

### TD-037: 출시 후 작업실 관리 플래그 제거 (M12 R25)

- 상태: 상환됨 (2026-11-13, M20b)
- 영역: frontend / rollout
- 상환: 작업실·재생·작업실 관리 웹 플래그를 제거하고 출시된 ON 동작으로 통합했다. 환경·하네스의 주입, OFF 전용 분기·테스트·문 스프라이트와 생성 경로를 제거했다. 기존 문 PNG와 타일 ID 0–30은 유지하며 생성기로 자산·매니페스트를 재생성했다. ADR-0042에서 voice·perform 출시 플래그도 제거했다. LiveKit 설정 필수·브라우저 능력 검사는 유지한다.

### TD-038: 옛 작업실 분양 결과 전달 제거 (M20 R4)

- 상태: 상환됨 (2026-11-13, M20b)
- 영역: studio / notification / frontend
- 상환: 옛 테이블·쓰기·확인 API·푸시·웹 카드와 R26 다리를 제거하고 알림함으로 통합했다. 알림 플래그와 꺼짐 경로도 제거했다.
- V25 배포 전 백업 생성·복원 검증 및 객체 이름 기록은 필수다. V25는 파괴적이다. V24가 복사한 30일 이내 미확인 행 외의 옛 데이터는 사라진다. 롤백은 서버 중지 → 배포 전 백업 복원 → 이전 이미지 배포이며 복원한 V24 DB에 M20b 서버를 먼저 시작하지 않는다([ADR-0029](adr/0029-legacy-studio-result-delivery-removed.md), [런북](runbooks/db-backup-restore.md)).

### TD-039: hermetic suite 장시간 실행의 준비 대기가 취약하다 (M20 R25)

- 상태: Resolved (2026-11-14, M21 #517)
- 영역: frontend / test
- 기록된 flake(M20): `hermetic-flakes.log`의 `studio-announcement-management.spec.ts:15`, `interaction-prompt.spec.ts:184`. M21 flake 표의 F15·F06 이다.
- 진단·반영(M20): phone-mini-player/shell-final/notices/studio-designs의 null camera 접근을 준비될 때까지 기다리도록 고쳤다. `waitForFirstMap`(기대 mapId, 15초)을 S2-fix1의 9개 spec과 studio-management·shell-final 2개 spec에 추가했다. 5초 기본 대기는 약 8분 직렬 실행 후반의 호스트 부하에 취약했다.
- 남은 한계(M20): W2-fix1의 합성 12배 CPU 스트레스에서 15초 초과 실행 1건은 원인 추적을 마치지 못했다. M21 은 합성 스트레스 대신 4 느린 코어에서 첫 부팅을 재서(n=160, max 9.4초) 예산을 정했다(flake 표 F18).
- 상환(M21 테스트 안정화): 실패마다 근본 원인을 [flake 표](../.superpowers/sdd/2026-11-13-m21-test-stability/INV-report.md)에 적고 고쳤다. 전체 hermetic 은 `--network none` 컨테이너 러너 `corepack pnpm e2e:hermetic` 로 돌려 N1(`ERR_NETWORK_CHANGED`)을 없앴다(X). 준비 대기는 `apps/web/e2e/support` 공용 헬퍼로 suite 전체에 적용했다(H, A1–A5). 첫 부팅 예산은 측정한 `FIRST_BOOT_MS` = 15초 하나다. 실제 제품 race 는 P 단위에서 RED 테스트와 함께 고쳤다. 전역 timeout 증가, retries, skip, assertion 완화는 없다.
- 게이트: R25 경로와 `--workers=1` 은 없앴다. 규칙은 KI-061 에 있다.
- 종료 기준 결과(M21 #517, main `650dda30`, 2026-11-14, [runs.tsv](../.superpowers/sdd/2026-11-13-m21-test-stability/runs.tsv) `exit-*`): root `lint`·`typecheck`·`test`·`build` 통과(web 2289, protocol 70). 기본 workers(2) `corepack pnpm e2e:hermetic` 3회 연속 325 passed / 0 failed / 5 skipped(7.7·8.2·9.7분), 4 느린 코어(`--cpus 0-3`) 1회 325/0/5(24.1분). 전체 `corepack pnpm e2e:live` 2회 연속 62/0/2(17.0·16.3분). skip 둘은 opt-in(`LOFT_PERFORM_LOAD=true`) `perform-load.spec.ts` 의 `load metrics profile exposes real loopback Tick measurements` 와 `perform under M5 playback load: 42 bots + two actual browsers for three minutes` 다. 시작 시 호스트 load average 는 다른 프로젝트 부하로 6–15 였다. M21 전 기준선(INV)은 272/0/11(6.8–7.4분) 3회, 4 느린 코어에서 15 실패였다.

### TD-040: Chromium 시계 오프셋 추정이 재고정 문턱 근처에서 흔들린다 (M21 L10)

- 상태: Open
- 영역: realtime / frontend
- 위치: `apps/web/src/shared/api/realtime/socket-client.ts`(`estimateClockOffset`, 최근 8개 Pong 중 최소 RTT), `apps/web/src/shared/lib/audio/song-anchor.ts`(20ms 재고정), [P2 보고서](../.superpowers/sdd/2026-11-13-m21-test-stability/P2-report.md) C2, M21 원장 T22.
- 내용: Chromium 에서 오프셋 추정이 ±13–20ms 씩 계단으로 바뀐다. 이 값이 20ms 재고정 문턱 근처에 있으면 song anchor 가 몇 초 간격으로 반대 방향 ±20ms 이동 한 쌍을 만든다(live 측정: +20.5ms 뒤 3.9초 만에 −20.1ms, 합 0.4ms). 지금까지 잃은 박자는 없고 라이브 판정은 기록된 이동으로 정당하게 면제한다.
- 이유: 추정기나 서버 쪽 이동의 문턱을 바꾸면 드리프트 보정과 SoundCloud 정렬(KI-037)이 함께 바뀐다. M21 은 테스트 안정화 범위라 하지 않았다(P2 는 Firefox 출력 타임스탬프 쌍만 고쳤다).
- 갚는 시점: perform 동기를 다시 만질 때. 오프셋 추정에 평활화를 넣거나 서버 쪽 이동에 히스테리시스를 둔다. 드리프트 보정(지속 드리프트는 여전히 재고정)과 SoundCloud 정렬(KI-037)을 함께 검증하고, 바뀌는 의미는 ADR-0017 에 적는다.

### TD-041: 공용 가짜 월드에 작업실 입장과 시계 맞춘 Pong 이 없다 (M21 A4)

- 상태: Open
- 영역: frontend / test
- 위치: `apps/web/e2e/support/fake-world.ts`, `apps/web/e2e/playback-panel.spec.ts`·`library-save.spec.ts`(spec 안 `/ws` 라우팅), `soundcloud-hidden.spec.ts` 작업실 경우, [review-A4](../.superpowers/sdd/2026-11-13-m21-test-stability/review-A4.md) M4.
- 내용: `fakeWorld` 는 층 스냅샷과 실제 `Date.now()` Pong 만 준다. 작업실 입장 응답(`studioEntered`)과 가짜 시계에 맞춘 Pong(`clientSentAtMs` 메아리 또는 `now(clientSentAtMs)`)이 없어 위 spec 은 `/ws` 를 직접 라우팅한다.
- 이유: 옵션 두 개(`join?: (snapshot) => ServerBody`, Pong 시계)를 더하고 세 spec 을 옮기면 공용 hot file 과 재생 spec 을 크게 바꾼다. 지금 spec 은 결정적으로 통과한다(A4).
- 갚는 시점: 다음에 이 spec 들의 `/ws` 시나리오를 바꿀 때. 옵션을 더하고 `support-helpers.spec.ts` 에 자체 검사를 넣은 뒤 옮긴다. 홀 전용 가짜(`playback-panel` 의 둘)는 지금 `onClient` 로도 옮길 수 있다.

### TD-042: IT 컨텍스트마다 살아 있는 PlaybackEngine 이 한 DB 를 나눠 쓴다 (TD1)

- 상태: Open — [#563](https://github.com/JeekLee/loft/issues/563)
- 영역: backend / test
- 위치: `apps/server/runnable/server/src/test/java/com/jeeklee/loft/support/`(캐시된 Spring 테스트 컨텍스트), `PlaybackEngine`(1초 정리, 모든 업로드 재조정), `PlaybackChannelRepositoryImpl.lock`, U548 보고서 fix round 1.
- 내용: 캐시된 IT 컨텍스트마다 엔진이 살아 있어 정리·재조정이 테스트 자신의 엔진과 같은 DB 를 동시에 쓴다. 엔진 하나의 채널 잠금이 막아 주는 경합(KI-055 교착, `lock()` 의 `PLY-010`)이 IT 에서만 생긴다. 한 엔진이 닫은 채널을 다른 엔진의 나중 `createIfAbsent` 가 다시 만들 수도 있다.
- 이유: 운영은 서버 하나·엔진 하나라 생기지 않는다(ADR-0002). 지금 IT 는 잠금 순서로 결정적으로 통과한다.
- 갚는 시점: 재생 IT 가 다시 간헐 실패하거나 컨텍스트를 정리할 때. IT 컨텍스트에서는 정리·재조정 스케줄을 끄고 테스트가 직접 부른다.

### TD-043: 픽셀 글꼴 unicode-range CSS 가 렌더 차단 CSS 에 들어 있다 (TD-003 상환)

- 상태: Open — [#565](https://github.com/JeekLee/loft/issues/565)
- 영역: frontend
- 위치: `apps/web/src/app/fonts/loft-pixel.css`(생성물, `scripts/subset-pixel-fonts.py`), `apps/web/src/app/fonts.css`(`@import`)
- 내용: Loft Pixel 의 첫 파일에 KS X 1001 한글 2,350자가 흩어져 있어 가족마다 `unicode-range` 조각이 약 1,700개다. 이 CSS(약 76 KB, gzip 약 28 KB)가 첫 화면을 막는 `index-*.css` 에 들어간다.
- 이유: R4 가 받아들였다. 한 번 받으면 캐시되고, 로그인에서 글꼴 약 448 KB 를 줄인 것에 비해 작다.
- 갚는 시점: 첫 화면 CSS 크기가 문제가 될 때. `loft-pixel.css` 를 늦게 링크하거나, 화면에 보이는 차이 없이 범위를 합쳐 줄인다(`test/pixel-fonts.test.ts` 의 분할·범위 검사 유지).

### TD-044: `loft.image_write_intents` 이름이 내용(모든 upload 객체 의도)과 맞지 않는다 (TD1)

- 상태: Open — [#566](https://github.com/JeekLee/loft/issues/566)
- 영역: backend
- 위치: `apps/server/shared/setting/database/src/main/resources/db/migration/V15__studio_door.sql`, `apps/server/contexts/upload/upload-app/src/main/java/com/jeeklee/loft/upload/application/port/ObjectWriteJournal.java`, `ObjectWriteJournalImpl`.
- 내용: TD-024(#562)로 이 표가 문 사진뿐 아니라 mp3·커버 쓰기 의도도 담는데 이름은 `image_write_intents` 그대로다.
- 이유: TD1 이전 이미지로 코드 롤백해도 같은 표를 쓰게 일부러 이름을 지켰다(판정 R7a).
- 갚는 시점: TD1 이전으로의 롤백 창이 지난 뒤. Flyway 마이그레이션으로 표 이름을 바꾸고 `ObjectWriteJournalImpl` 을 맞춘다.

### TD-045: 쪽지 탈퇴 정리가 마지막 실패 뒤에 되잡는 장치가 없다 (M22 최종 리뷰 serverA m3)

- 상태: Open — [#569](https://github.com/JeekLee/loft/issues/569)
- 영역: backend
- 위치: `apps/server/contexts/social/social-infra/src/main/java/com/jeeklee/loft/social/infrastructure/identity/MessageAccountDeletionCleanup.java`(`attempt >= ATTEMPTS` 분기와 일반 `RuntimeException` 분기), `MessageRetention`.
- 내용: `UserDeletedEvent`(AFTER_COMMIT) 뒤의 쪽지 정리(`forget`)가 정해진 재시도를 모두 실패하면 오류 로그만 남긴다. 그러면 탈퇴한 사람의 쪽지가 상대에게 계속 보이고 알림함 미리보기도 비워지지 않는다(R32). 90일 보관 정리가 지울 때까지 "상대는 사본을 갖지 않는다"(R13)가 깨진다.
- 이유: 잠금 순서상 교착이 나지 않아 실패 가능성이 낮고, 다른 BC 의 AFTER_COMMIT 정리와 같은 최선 노력 모양이다.
- 갚는 시점: 이 실패가 한 번이라도 로그에 보이거나 출시 뒤 첫 정리 주기. `MessageRetention` 의 매일 정리가 identity 가 더 이상 모르는 참가자 id 에 `forget` 을 돌린다(identity 조회 포트 필요).

### TD-046: 쪽지 대화 목록과 push 요약이 N+1 이다 (M22 최종 리뷰 serverA m4)

- 상태: Open — [#570](https://github.com/JeekLee/loft/issues/570)
- 영역: backend
- 위치: `apps/server/contexts/social/social-app/src/main/java/com/jeeklee/loft/social/application/service/MessageQueries.java`(행마다 `views.summary`), `MessageViews`, `MessageChanges.deliver`.
- 내용: 요약 하나가 쿼리 10–12개(참가자, 마지막 쪽지, `members.find` ×2, `areFriends` ×2, `BlockDao.exists` ×2, 설정, 받는 사람 참가자, 친구가 아니고 답이 없으면 `counted` + `countedConversations`)를 돈다. 20행 한 쪽이 약 200문장이고, 보내기·읽기마다 두 참가자에게 같은 일을 한다.
- 이유: 출시 규모에서는 충분하고, 요약 규칙(R33)을 한 곳에 두는 편이 정확성에 낫다.
- 갚는 시점: 대화 목록 p95 가 눈에 띄게 늘거나 쪽 크기를 키울 때. 쪽의 멤버·친구·차단 조회를 한 번에 묶고 `countedConversations` 를 쪽마다 한 번만 센다.

### TD-047: 탈퇴와 겹친 알림 쓰기가 고아 행을 남길 수 있다 (M22 최종 리뷰 serverB m3)

- 상태: Open — [#571](https://github.com/JeekLee/loft/issues/571)
- 영역: backend
- 위치: `apps/server/contexts/notification/notification-app/src/main/java/com/jeeklee/loft/notification/application/service/FriendPerformAlerts.java`(`started`), `NotificationPreferences.java`, `NotificationAccountDeletion`.
- 내용: `started` 가 `friendsOf(performer)` 를 읽은 뒤 친구마다 따로 넣는데, 그 사이 친구 F 의 탈퇴 정리(REQUIRES_NEW, AFTER_COMMIT)가 끝나면 비운 알림함에 새 `FRIEND_PERFORM_STARTED` 행이 생긴다. 탈퇴와 겹친 `PUT /api/me/notification-preferences` 도 `preferences.delete` 뒤에 `notification_preference` 행을 다시 만든다. 알림 행은 30일 정리가 지우지만 설정 행은 영원히 남는다. 화면에 보이지 않고 uuid 말고 개인 정보는 없다.
- 이유: 창이 좁고 사용자에게 보이는 영향이 없다. 교차 BC FK 는 설계상 없다.
- 갚는 시점: 탈퇴 데이터 감사 때. 보관 정리가 identity 에 없는 사용자의 `notification_preference` 행(과 알림 행)을 지운다(identity 조회 포트 필요).

### TD-048: 보정 없이 추정 지연으로 노래하는 Firefox 공연자의 목소리는 출력 지연만큼 늦다 (M22 FX4)

- 상태: Open — [#583](https://github.com/JeekLee/loft/issues/583)
- 영역: frontend
- 위치: `apps/web/src/shared/lib/audio/output-clock.ts`, `apps/web/src/features/perform-calibration/model/storage.ts`(`estimateLatency`), ADR-0017 "보정: Firefox 는 출력 지연을 읽지 않는다".
- 내용: KI-066 을 피하려고 Firefox 는 출력 지연을 읽지 않는다. 루프백 보정을 재지 않은 Firefox 공연자는 목소리 시각을 출력 지연만큼 늦게 찍는다(PulseAudio 약 31 ms, 블루투스 100–300 ms). 청중은 모두 같은 만큼 늦어 서로 맞고, 위치 표시가 그만큼 앞선다.
- 이유: 탭이 멈추는 것보다 일정한 지연이 낫다는 사용자 결정(2026-11-17, R39)이다.
- 갚는 시점: Firefox 공연자가 실제로 생기거나 Firefox 가 교착을 고치면. 후보는 Firefox 에서 노래 전에 측정 보정을 요구하는 것이다.

### TD-049: 헤르메틱 e2e 픽스처가 일부 API 를 스텁하지 않아 Vite 프록시 ECONNREFUSED 로그가 남는다

- 상태: Open — [#609](https://github.com/JeekLee/loft/issues/609)
- 영역: frontend
- 위치: `apps/web/e2e/` 헤르메틱 픽스처(`hermetic-fixtures.ts`, `e2e/support`)
- 내용: 전체 헤르메틱 실행마다 `/api/voice/token`(약 20회), `/api/me/blocks`(약 15회), `/api/studios/{id}/playlist`, `/api/playback/items/song/media` 요청이 라우트되지 않고 Vite 프록시로 빠져 `proxy error … ECONNREFUSED` 가 약 50줄 찍힌다. 테스트는 통과하지만 로그가 진짜 실패 신호를 가린다.
- 이유: M22 이전부터 있었다(M22 FWS 게이트 로그 50줄, M23 NS 게이트 47줄). M23 단위들은 새로 더하지 않았고 범위 밖이다.
- 갚는 시점: 헤르메틱 픽스처를 손볼 때 기본 스텁을 추가하고, 라우트되지 않은 `/api` 요청을 실패로 만드는 가드(WG 의 gathering 픽스처가 하는 "모든 요청이 스텁됐는지" 단언)를 공통으로 올린다.
