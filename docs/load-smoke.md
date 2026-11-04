# 월드 부하 스모크

가짜 클라이언트 50명(건물 정원)이 실제 서버에 들어와 20Hz 로 걷고 가끔 말풍선·이모지를 보낼 때 월드 액터와 송신이 버티는지 본다(M2 W9). 벤치마크가 아니라 한 기계에서의 회귀 경보다. 액터 구조는 ADR-0010.

## 실행

```bash
corepack pnpm load:smoke                       # 루트에서. Docker, Java 21, Node 24 필요
LOFT_LOAD_SECONDS=120 corepack pnpm load:smoke # 걷는 시간(기본 60초)
LOFT_LOAD_CLIENTS=20 corepack pnpm load:smoke  # 클라이언트 수(기본 50 = 정원)
LOFT_LOAD_REPORT=/tmp/load.json corepack pnpm load:smoke  # 수치를 JSON 파일로도
```

`infra/scripts/load-smoke.sh` 가 임시 PostgreSQL 컨테이너를 띄우고 서버 jar 를 빌드한 뒤 `apps/web/playwright.load.config.ts` 를 돌린다. 설정이 jar 를 `dev` 프로필(`POST /api/dev/login`, `/actuator/metrics`)로 빈 `127.0.0.1` 포트에 올린다. 브라우저는 없다: Playwright 는 `@loft/protocol` 을 읽는 TypeScript 실행기일 뿐이다. `pnpm dev`·운영과 겹치지 않는다. `pnpm test`·`e2e:live` 에 들어 있지 않으므로 월드 액터·송신·틱·이동 검증을 바꾼 PR 에서 손으로 돌린다.

시나리오(`apps/web/e2e/load/world-load.smoke.ts`):

- 클라이언트마다 개발용 로그인 → 닉네임 → 매니페스트 기본 아바타(REST) → `/ws`(쿠키 + 허용된 Origin) → `JoinWorld`.
- 20Hz 로 걷는다: 자기 칸 중심으로 간 다음, 걷기 모델(`maps/conformance/hall-1f.walk.json`)의 빈 4방향 이웃 칸 중심으로 한 칸씩, 112px/s(서버 128px/s + 20% 예산 아래). 칸에 닿으면 30% 확률로 멈추고(`moving=false`) 최대 1초 쉰다. 난수는 시드 고정(`LOFT_LOAD_SEED`)이라 매번 같은 걸음이다.
- 초당 10% 확률로 말풍선, 15% 확률로 이모지(각각 1초에 1회 이하: 서버 제한 2/s·3/s 보다 여유를 둔다. 서버는 도착 시각으로 세므로 흔들린다).
- 잰다: **PositionsBatch 종단 지연**(한 클라이언트가 Move 를 보낸 시각 → 그 위치가 담긴 PositionsBatch 를 층의 각 클라이언트가 받은 시각, 같은 프로세스 시계. 틱 대기 0–50ms 를 포함한다), 교정(`PositionCorrection`), 서버 오류 코드, 층 seq 빈 번호, 예상하지 못한 소켓 닫힘, 하니스 자신의 이벤트 루프 지연(하니스가 병목이 아니었는지), 서버 **틱 시간**(`/actuator/metrics/loft.world.command?tag=command:Tick`, 백분위는 `loft.world.command.percentile` + `phi`; 액터가 `Tick` 명령 하나 — 모든 층의 위치 모으기와 송신 큐 넣기 — 에 쓴 시간).
- 지연 표본의 키는 (사람, 위치)다(PositionsBatch 에는 입력 순번이 없다). 같은 사람이 5초 안에 같은 위치를 다시 보내면 그 위치는 어느 보냄의 배달인지 모호하므로 재지 않고 `ambiguousSkipped` 로 센다.
- 서버 틱 수치의 뜻: `walkMeanMs` 는 걷기 구간만의 평균(입장이 끝난 뒤 읽은 `COUNT`·`TOTAL_TIME` 과의 차이). `windowP50/P95/P99Ms`·`windowMaxMs` 는 Micrometer 의 **감쇠 창**(대략 최근 2분) 값이라 실행 전체가 아니다(60초 실행이면 입장 구간도 들어간다, 2분보다 길게 돌리면 끝부분만). 틱 시간은 액터가 `Tick` 하나를 **처리하는** 시간뿐이고, 메일박스에서 Move 뒤에 기다린 시간은 들어 있지 않다(그건 종단 지연에만 보인다).
- 실패 조건: 닫힘·seq 빈 번호·교정·서버 오류가 하나라도 있으면, PositionsBatch p95 ≥ 250ms, 서버 틱 p99 ≥ 20ms.

## 최근 수치

2026-11-04, `main` + M2 W9 (리뷰 수정 후), 개발 기계(Linux, 20 vCPU), 클라이언트 50명, 60초:

| 항목 | 값 |
|---|---|
| 입장 | 50 / 50 |
| 보낸 Move | 43 193 (클라이언트당 약 14/s) |
| 받은 PositionsBatch / 위치 | 59 800 / 2 149 850 |
| 지연을 잰 배달 / 모호해서 뺀 배달 | 1 135 050 / 1 014 800 (작은 홀에서 칸 중심을 자주 다시 밟는다) |
| 말풍선 보냄 / 받음 | 279 / 13 950 (= 279 × 50, 같은 층 전원) |
| 이모지 보냄 / 받음 | 350 / 17 500 |
| 교정, seq 빈 번호, 예상 못 한 닫힘, 서버 오류 | 0, 0, 0, 없음 |
| PositionsBatch 종단 지연 p50 / p95 / p99 / max | 23.4 / 51.8 / 54.8 / 61.9 ms |
| 서버 틱: 걷기 구간 평균 (1 206 틱) | 0.26 ms |
| 서버 틱: 감쇠 창 p50 / p95 / p99 / max | 0.20 / 0.46 / 0.62 / 3.6 ms |
| 하니스 이벤트 루프 지연 p50 / p99 / max | 5.1 / 6.0 / 14.7 ms |

읽는 법: 지연은 거의 전부 20Hz 틱 대기(0–50ms)다. 하니스도 20Hz 로 보내므로 p50 은 하니스 타이머와 서버 틱의 위상에 따라 실행마다 달라진다(이전 실행 35ms, 이번 23ms). 비교는 p95·p99 로 한다. 틱 자체는 1ms 미만으로 50ms 주기의 2% 아래다. 50명이 한 층(1층 LP 바, 걸을 수 있는 칸 23개)에 몰린 최악 구성이다. 클라이언트와 서버가 같은 기계이므로 네트워크 지연은 들어 있지 않다.
