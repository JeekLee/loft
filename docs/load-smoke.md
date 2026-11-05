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

## 작업실 스모크 (M4 S8)

작업실 방(ADR-0013)이 범위를 지키며 버티는지 본다: 작업실 4개 × 8명(정원) + 복도 10명 = 42명, 60초.

```bash
corepack pnpm load:smoke:studios                                   # 루트에서
LOFT_LOAD_REPORT=/tmp/studio-load.json corepack pnpm load:smoke:studios
```

`load:smoke`(위 월드 스모크)와 서버를 나누지 않는다: 한 번에 하나씩, 매번 새 서버(건물 정원 50, 유예 10초 때문). 설정은 같은 `playwright.load.config.ts`(부트스트랩 관리자 이메일 `LOAD_ADMIN_EMAIL`, `dev` 프로필이 켜는 음성 때문에 LiveKit 자리 표시 값 — 토큰은 서버 안에서 서명만 한다).

시나리오(`apps/web/e2e/load/studio-load.smoke.ts`, 공통 부분 `harness.ts`):

- 관리자가 신청 2개를 승인해 2층 1·2호를 분양한다(새 서버 기준). 작업실 = `public-1`, `public-2`(1층), 분양 2개(2층). 복도 = 1층 5명, 2층 5명.
- 자리 잡기: 1층 작업실 사람은 스폰에서 (3, 4) 칸으로 걸어가 들어간다. 2층 사람은 엘리베이터 아래 (2, 3) 칸으로 걸어가 2층으로 탄 뒤(도착 뒤 2틱 쉰다: 서버가 놓은 자리는 이동 예산이 비어 있다, ADR-0010) 복도를 따라 문 칸까지 걸어 들어간다. 자리를 잡은 뒤 방마다 8명, 복도마다 5명인지 확인한다.
- 걷기: 지금 맵의 걷기 모델(`maps/conformance/*.walk.json`, 작업실은 부스 칸을 막은 채)로 월드 스모크와 같은 무작위 걸음, 같은 말풍선·이모지 확률. 말풍선 글에는 보낸 사람의 범위(`[f:1]`, `[s:public-1]` …)를 붙인다.
- 클라이언트마다 받은 것을 자기 위치와 대조한다: 다른 층·방 범위의 프레임, 자기 층·방에 없는 사람의 위치·말풍선·이모지, 다른 범위 꼬리표가 붙은 말풍선 = **범위 밖**. 범위마다 seq 빈 번호, 교정, 서버 오류, 예상 못 한 닫힘, PositionsBatch 종단 지연, 서버 틱. 들어가는 중(입장·엘리베이터·`JoinWorld` 의 스냅샷 전)에 온 그 범위의 이벤트는 스냅샷이 덮으므로(`client.proto`: `Snapshot.seq` ≥ 그 seq) 버린다. 들어가는 사람 자신의 `PresenceJoined` 가 그 예다.
- 실패 조건: 범위 밖·seq 빈 번호·교정·서버 오류·닫힘이 하나라도 있으면(자리 잡기 포함), PositionsBatch p95 ≥ 250ms, 틱 p99 ≥ 20ms.

### 최근 수치

2026-11-05, M4 S8 브랜치(main 9c6328b + S8), 개발 기계(Linux, 20 vCPU), 42명, 60초:

| 항목 | 값 |
|---|---|
| 입장 / 자리 잡음 | 42 / 42 |
| 보낸 Move / 받은 위치 | 36 970 / 291 649 |
| 말풍선 보냄 / 받음 | 235 / 1 709 |
| 이모지 보냄 / 받음 | 314 / 2 260 |
| 범위 밖, 교정, seq 빈 번호, 예상 못 한 닫힘, 서버 오류 | 0, 0, 0, 0, 없음 |
| PositionsBatch 종단 지연 p50 / p95 / p99 / max | 33.2 / 50.4 / 52.5 / 62.1 ms |
| 서버 틱: 걷기 구간 평균 (1 201 틱) | 0.28 ms |
| 서버 틱: 감쇠 창 p50 / p95 / p99 / max | 0.25 / 0.51 / 0.69 / 9.85 ms |
| 하니스 이벤트 루프 지연 p50 / p99 / max | 5.1 / 5.9 / 27.5 ms |

같은 날 월드 스모크(50명, 하니스를 나눈 뒤): 교정·빈 번호·오류 0, 지연 p95 52.6ms, 틱 창 p99 1.7ms.

## 재생 (M5 P10)

작업실마다 큐가 돌고 1층 홀 플레이리스트가 돌 때 곡이 제때 넘어가고, 상태가 그 채널 사람에게만, 모두에게 같게 가는지 본다(ADR-0015). 작업실 4개 × 8명 + 1층 홀 10명 = 42명, 3분.

```bash
corepack pnpm load:smoke:playback                                      # 루트에서
LOFT_LOAD_SECONDS=300 corepack pnpm load:smoke:playback                # 듣는 시간(기본 180초)
LOFT_LOAD_REPORT=/tmp/playback-load.json corepack pnpm load:smoke:playback
```

같은 `playwright.load.config.ts`(`dev` 프로필이 `loft.features.playback` 을 켠다, 저장소는 로컬). 한 번에 하나씩, 매번 새 서버.

시나리오(`apps/web/e2e/load/playback-load.smoke.ts`, 공통 부분 `harness.ts`, 테스트 mp3 는 `e2e/live/mp3.ts` 가 코드로 만든다):

- 관리자가 2층 1·2호를 분양하고, 자기 mp3 5곡(10–20초, 시드 고정)을 올려 홀 플레이리스트에 넣는다. 작업실 사람은 저마다 mp3 2곡을 올린다.
- 자리 잡기는 작업실 스모크와 같다(1층 작업실은 (3, 4) 칸에서, 2층은 엘리베이터 → 문 칸). 홀 10명은 1층 스폰에 남는다. 모두 `RequestPlayback` 을 한 번 보내 자기 채널(`studio:<id>`·`hall`)의 상태가 오는지 확인한다.
- 작업실마다 8명이 한 곡씩 두 바퀴 큐에 넣는다(작업실당 16곡, 약 4분 분량). 그 뒤 3분 동안 아무도 움직이지 않고 듣기만 한다(5초마다 Ping). 걷기·말풍선 부하는 작업실 스모크가 따로 본다.
- 잰다: **곡 넘어감 지각** = 다음 곡 상태가 그 채널의 첫 사람에게 닿은 시각 − 앞 곡의 서버 끝(`startedAtServerMs + durationMs`, 서버와 하니스가 같은 기계 시계), 다음 곡 시작 여유(새 `startedAt` − 앞 곡 끝, 1500ms 여야 함), **채널 합의**(같은 `version` 을 채널 모두가 받았고 곡·시작 시각이 같은가, 닫기 직전 1초에 처음 보인 버전은 뺀다), **범위 밖 상태**(받은 `PlaybackState` 의 채널이나 범위가 자기 자리와 다름), 빈 상태(`channel_id ""`), 서버 오류, 예상 못 한 닫힘, 월드 틱. 자리 잡는 동안(들어가는 경계)의 범위 밖 상태는 사본으로 대상을 고르는 설계상 생길 수 있어(ADR-0015 4번) `setupOutOfScope` 로 따로 센다.
- 실패 조건: 범위 밖(듣는 동안)·빈 상태·합의 어긋남·서버 오류·닫힘이 하나라도 있으면, 넘어감이 너무 적으면, 지각 p99 ≥ 50ms, 다음 곡 시작 여유 < 1495ms, 틱 p99 ≥ 20ms.

### 최근 수치

2026-11-05, M5 P10 브랜치(main f3b4f042 + P10), 개발 기계(위 음성 절의 DGX Spark), 42명, 180초:

| 항목 | 값 |
|---|---|
| 입장 / 자리 잡음 | 42 / 42 |
| 받은 `PlaybackState`(전체 / 빈 상태) | 1 068 / 0 |
| 채널별 튼 곡 | public-1 11, public-2 11, 분양 11·12, 홀 10 |
| 곡 넘어감 | 50 |
| 곡 넘어감 지각 p50 / p99 / max | 24 / 33 / 33 ms |
| 다음 곡 시작 여유 min / max | 1500 / 1503 ms |
| 채널 합의 어긋남 | 0 |
| 범위 밖(듣는 동안) / 자리 잡는 동안 | 0 / 0 (같은 날 앞선 실행 3번: 1, 2, 1 — 모두 입장 경계의 홀 상태) |
| 서버 오류, 예상 못 한 닫힘 | 없음, 0 |
| 서버 틱: 구간 평균 (3 600 틱) | 0.02 ms |
| 서버 틱: 감쇠 창 p50 / p95 / p99 / max | 0.02 / 0.03 / 0.06 / 0.25 ms |
| 하니스 이벤트 루프 지연 p50 / p99 / max | 5.2 / 6.0 / 22.6 ms |

읽는 법: 지각은 서버 곡 끝 타이머(→ 가상 스레드에서 채널 잠금·저장·커밋) + 송신 큐 + 루프백이다. 서버 쪽 지표가 없어 나눠 보지는 못한다(TD-026). 틱이 걷기 스모크보다 작은 것은 아무도 걷지 않기 때문이다: 재생은 액터 밖에서 돌고 액터에는 청중 사본 게시만 더했다(입장·나가기 때). 같은 기계라 네트워크 지연은 없다.

## 음성 (M3 V9)

LiveKit(SFU)이 "20명이 동시에 말할 때" 얼마나 쓰는지 본다. 월드 서버·브라우저는 없다: SFU 부하는 Loft 코드가 아니라 전달하는 오디오 스트림 수(= 모든 사람의 듣기 집합 크기 합)로 정해진다.

```bash
corepack pnpm voice:smoke                          # 루트에서. Docker, Node 24 필요
VOICE_SMOKE_TALKERS=50 corepack pnpm voice:smoke   # 발화자 수(기본 20), 구독자 수는 VOICE_SMOKE_SUBSCRIBERS(기본 = 발화자 수)
VOICE_SMOKE_SECONDS=120 corepack pnpm voice:smoke  # 부하 시간(기본 75초, 앞 VOICE_SMOKE_WARMUP=15초는 수치에서 뺀다)
```

`infra/scripts/voice-smoke.sh` 가 운영과 같은 `livekit/livekit-server:v1.13.11 --dev` 를 host 네트워크·`127.0.0.1` 빈 포트에 띄우고(시그널링과 UDP 만, 루프백 인터페이스만, ICE/TCP 끔 — `e2e-live.sh` 와 같은 설정. 키·시크릿은 실행마다 새로 만들고 출력하지 않는다), `livekit/livekit-cli:v2.19.3` 의 `lk load-test --audio-publishers N --subscribers N --layout 5x5` 를 Docker 로 돌리면서 `docker stats` 로 LiveKit 컨테이너의 CPU(%, 한 코어 = 100)와 메모리를 쉬지 않고 잰다(`docker stats --no-stream` 한 번이 1–2초 걸려 표본 간격도 그만큼). 레이아웃 `5x5` 는 구독자 하나가 트랙을 25개까지 받는다(기본 `speaker` 는 6개뿐이라 20명 실험에 맞지 않는다). 가짜 발행자는 쉬지 않고 소리를 낸다(~20kbps, 무음 압축 없음): 실제 대화보다 무겁다. `pnpm test`·`e2e:live` 에 없다. LiveKit 버전·설정이나 듣기 규칙(반경·방)이 바뀌면 손으로 돌린다(TD-006 과 같은 방식, TD-014).

### 최근 수치

2026-11-05, 개발 기계(aarch64 Cortex-X925 ×10 + Cortex-A725 ×10, 최대 3.9GHz, 128GB, NVIDIA DGX Spark(GB10) — `/sys/devices/virtual/dmi/id/product_name`), LiveKit·`lk` 가 같은 기계(루프백, 네트워크 지연·손실 없음):

| 구성 | 전달 스트림 | 받은 트랙 / 손실 | LiveKit CPU 평균 / p95 / 최대 (한 코어 = 100%) | 메모리 최대 |
|---|---|---|---|---|
| 발화자 20 + 구독자 20 (모두가 모두를 들음) | 400 | 400/400, 0% | 56% / 71% / 72% | 251 MiB |
| 같은 구성 (첫 실행) | 400 | 400/400, 0% | 55% / 70% / 72% | 242 MiB |
| 발화자 50 + 구독자 50 (구독자당 25 트랙 상한) | 1 250 | 1 250/2 500(레이아웃 상한), 0% | 159% / 175% / 184% | 620 MiB |

LiveKit 로그의 WARN 은 `error reading data channel` 만(구독자 수 × 5 정도, `lk` 가 끝날 때 연결을 닫으며 남는 것으로 보인다). ERROR 는 없었다.

읽는 법과 운영(OCI `prod-app-01`, Ampere A1 2 OCPU, LiveKit 컨테이너 상한 1코어·1g)과의 비교:

- CPU 는 전달 스트림 수에 거의 비례한다(400 → 0.56코어, 1 250 → 1.6코어: 스트림 1 000 개당 약 1.3코어). 메모리는 참가자 수를 따라가고(20+20 = 250 MiB, 50+50 = 620 MiB) 1g 상한 안이다.
- 20명이 한 무리로 모두 서로 듣는 것은 최악이다. 실제로는 듣기 집합이 5–6타일 반경으로 잘리고(넓은 홀의 무리 몇 개), 말하지 않는 사람은 마이크가 꺼져 있거나 무음이라 전달할 패킷이 거의 없다(Opus DTX). 20명이 여러 무리로 나뉘면 스트림은 수십–백여 개다.
- A1(Neoverse N1, 3.0GHz)은 코어당 성능이 X925 보다 낮다(대략 절반–2/3 로 본다, 이 기계에서 잰 값이 아니다). 그 비율이면 400 스트림 최악은 A1 한 코어의 0.8–1.1 배로, **LiveKit 컨테이너 상한 1코어에 걸린다**. 50명 최악(1 250 스트림)은 상한을 크게 넘는다. 평소(무리로 나뉘고 일부만 말함)는 여유가 크다. 설계 §10.4 의 "수십 명 규모면 CPU 1코어 이하" 는 무리로 나뉜 경우에만 맞다.
- 그래서 VM 에서 직접 재야 한다(TD-014): 이 스크립트는 저장소 없이도 돈다(Docker 와 Node 만 필요). pfplay 가 같은 VM 에 있으므로 사람이 적은 시간에 짧게 돌린다.

## M6 perform + 재생 동시 부하

명령: `LOFT_PERFORM_LOAD=true VITE_FEATURE_PERFORM=true corepack pnpm e2e:live perform-load.spec.ts`. 기존 live harness 의 임시 PostgreSQL·로컬 LiveKit·실제 서버와 Chromium 을 사용하고 끝나면 컨테이너를 지운다. 이 opt-in 실행만 서버를 dev,e2e 프로필로 띄워 기존 부하 도구와 같은 로컬 metrics 를 노출한다(127.0.0.1 바인딩). 일반 live 는 e2e 프로필을 유지한다. 일반 `e2e:live` 에서는 이 3분 시나리오를 명시적으로 건너뛴다.

R26 에 따라 작업실 4개×8 봇 + 1층 홀10 봇(기존 M5 부하 42명)을 그대로 두고, **다섯 번째 전용 작업실에 실제 공연자/청중 브라우저 2개**를 둔다(합계44명). 각 일반 작업실 큐는 사람당 15초 mp3 두 곡, 홀은 반복 플레이리스트다. 공연자는 실제 정밀 mp3 반주 anchor 에 맞춘 합성 비프를 송출하고 청중 최종 master 믹스를 180초 동안 녹음한다.

곡 경계 지각은 각 봇이 받은 다음 PlaybackState 시각 − 이전 곡의 서버 종료 시각으로 잰다(같은 호스트 시계). 측정 중 PlaybackState 채널/범위와 PerformState 작업실 범위를 검증한다. 오류/예상 밖 소켓 종료는 0, 경계 지각 p99<50ms, 월드 Tick p99<20ms 를 tripwire 로 사용한다. 정렬은 실제 녹음의 모든 요청 박자를 검출한 뒤 |오차| p95≤30ms 를 검사하고 N/p50/p95/max 를 남긴다.

TD-030 의 이동 단계는 이 시나리오에서 추가하지 않았다. 배치할 때 실제 속도로 걷고 본 측정은 방 안 고정 배치다. TD-027 의 직렬 복구 점검도 그대로 남는다.

### 03ecca20 최초 통합 실행 (실패, F7b 전)

- 실제180초 위상, 봇42 + 브라우저2; 곡 경계 수신430회, 지각 p99/max34ms, 범위 밖 PlaybackState/PerformState0, 예상 밖 봇 연결 종료0.
- 정렬은351박자 중120박자만 완전 검출(누락/부분 등65.812%). 검출된 박자 |오차| p50=0.024577ms, p95=0.040338ms, max=0.285232ms 이지만 **성공 결과가 아니다**. 약65초 이후 수신기가 사라져 목소리가 빠졌다. 이 실행 당시에는 R30의 디코더 메타데이터 대응 결함이 F7b 수정 전 상태였다. 수정 후 결과는 아래 최종 통과 실행에 기록했다.
- 녹음 block 유실/중복0; raw currentFrame anomaly214개, ±50ms 안의 요청 박자28개. 최종 통과 실행의 원시 anomaly 전체 목록은 아래 S1 M6 링크에 있다.
- 이 첫 실행의 Tick 값은 e2e 프로필에서 metrics를 열지 않아 미측정(401/NaN)이었다. opt-in load에만 dev,e2e 프로필을 적용했고 실제 Tick preflight가200/유한값으로 통과했다. 이 수정을 Tick 수치로 오인하지 않는다.
- 장시간 미디어 trace ZIP 종료가 실패하여 load 파일만 Playwright trace를 끄고 JSON 통계/녹음 분석 결과를 보존한다. 오류 게이트는 이후 처리된 perform/encoded 실패 telemetry도 포함한다. 이후 F7b 통합 후 전체 부하를 다시 실행했으며, 아래에 최종 통과 결과를 기록했다.

### F7b 최종 통과 실행 (294457f1)

실제 측정 위상 180680ms (목표 180000ms), 작업실 4×8 봇 + 홀10 + 다섯째 작업실의 실제 브라우저2 = 44명(R26). 곡 경계 수신 430회, 지각 p99/max 29/29ms (<50ms), 범위 밖 PlaybackState/PerformState 0, 오류 0, 예상 밖 연결 종료 0다. 월드 Tick p99 0.05ms, max 0.2ms (Micrometer 최근 약2분 window), 측정 위상 평균 0.02ms다. 반주/음성은 351/351박자 완전 검출, dropout0%, absolute p50/p95/max 0.014033/0.048309/1.321043ms다. 수신 decoded 9099 chunks, unmatched0/resync0/backlog0/reorder-drop0다. 봇은 기존 M5처럼 월드/재생 와이어 부하이며 44개의 SFU 오디오 발행자를 뜻하지 않는다.

녹음 sequence 유실/중복0, raw clock anomalies277개와 nearby 박자28개는 [S1 M6 측정](spikes/S1-perform-sync.md)의 전체 목록으로 관리한다. raw metadata를 실패에서 제외해도 파형·dropout·오차 검사는 엄격히 유지한다. TD-030 이동 단계와 TD-027 직렬 복구 점검은 미해결이다.
