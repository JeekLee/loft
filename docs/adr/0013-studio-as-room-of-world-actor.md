# ADR-0013: 작업실 = 월드 액터의 방

- Status: Accepted (2026-11-05, M4)
- 근거: [ADR-0002](0002-single-instance-in-memory-authority.md)(단일 인스턴스·메모리 권위), [ADR-0003](0003-no-outbox-in-v1.md)(당시 아웃박스 없음 결정), [ADR-0010](0010-world-actor-and-ticks.md)(월드 액터와 틱), [ADR-0011](0011-per-bc-modules-connectors-pattern.md)(BC 별 모듈).

## Context

M4 에서 사람이 작업실에 들어간다. 작업실 안에서는 그 작업실 사람만 보이고 말풍선·이모지·위치가 그 안에서만 오간다(§4.2). 정원은 8명(끊김 유예 중인 사람 포함)이고, 분양 작업실은 주인이 비밀번호로 잠근다. 분양(신청·승인·회수·반납·잠금)은 DB 에 남아야 하므로 새 `studio` BC 가 갖는다. 정해야 했던 것: 작업실 내부의 실시간 상태(누가 안에 있는지, 위치, 순번)를 누가 들고 있는지, 층의 문 상태·엘리베이터 목록이 분양 상태를 어떻게 알게 되는지, 잠금 확인(BCrypt)을 어디서 하는지.

## Decision

### 작업실은 월드 액터 안의 방이다

- 작업실 내부는 **월드 액터 하나 안의 방(room)** 이다. 따로 액터를 두지 않는다. 방은 층과 같은 `FloorState` 를 쓰고 범위만 다르다: `Scope{world_id, studio_id}`(floor_id 비움), 방 맵은 `studio`(`maps/studio.tmj`). 위치 묶음(20Hz), 말풍선·이모지, 사람 목록, 스냅샷, seq 는 층의 기계를 그대로 쓴다(ADR-0010).
- 방마다 단조 seq 가 있다. 방은 사람이 처음 들어올 때 열고 비면 버리지만, **방 id 의 seq 는 잊지 않는다**(판정 R25): 다시 열린 방은 이어서 센다. `RoomRegistry` 가 갖는다.
- 말풍선·이모지는 방 안에서도 순번 없는 직접 방송이다(`seq = 0`, M3 판정 R3·M4 판정 R12): 차단 쌍을 빼고 보내므로 순번이 있으면 빈 번호가 생긴다. 방 seq 를 쓰지 않는다.
- 들어가기(`EnterStudio`): 그 작업실 문의 닿는 거리(48px, 문 사각형 기준) 안, 방 인원(유예 중 포함) < 8, 잠겼으면 주인이거나 유효한 허가. 통과하면 **층에 `PresenceLeft(FLOOR_CHANGED)` → 방에 `PresenceJoined` → 본인에게 직접 `StudioEntered`(방 스냅샷)** 순서로 한 명령 안에서 낸다. 나가기(`LeaveStudio`)는 방의 `exit` 문 닿는 거리 안에서, 반대 순서로 `StudioExited(LEFT)` 와 층 스냅샷을 주고, 들어온 문 가운데 칸에 아래를 보고 세운다. 층·방 사이로 듣기 쌍은 넘지 않는다(M3 판정 R17·R18).
- 끊김 유예 중인 사람은 방에 남아 정원에 센다. 유예 안에 다시 들어오면 `JoinWorld` 의 답이 그 방의 `StudioEntered` 다.
- 부스(`booth` 영역)는 이동 검증에서 막힌 칸이다(perform 중에만 여는 것은 M6).
- M3 이음매: 읽기 포트 `RoomMembership.roomOf(ParticipantId)` 는 액터 상태의 읽기 전용 복사본(틱마다 바꿔 끼우는 불변 맵)으로 답한다(판정 R6). 같은 방 = 들림, 방 안↔밖 = 안 들림은 M3 의 `HearingRule` 하나가 판단한다.

### 분양 상태는 studio BC 가 갖고, 액터는 목록 사본을 갖는다

- 분양 애그리거트·층·잠금 해시는 `studio` BC 가 DB 에 저장하고 도메인 이벤트를 커밋 뒤(AFTER_COMMIT)에 낸다(ADR-0003). 액터는 그 **작업실 목록(StudioDirectory)과 층 목록의 사본**을 갖는다: 부팅 때 `LoadDirectory` 로 한 번 읽고(웹 서버보다 먼저), 이후 이벤트마다 그 작업실을 **다시 읽어** `StudioChanged`/`StudioClosed`/`FloorAdded` 로 넣는다(이벤트 내용이 아니라 그 순간의 커밋 상태라 마지막에 들어간 것이 늘 최신이다). 간선은 `world-infra → studio-app`(`docs/CONTEXT_MAP.md`).
- 층의 문 상태(`EMPTY`/`OCCUPIED`/`LOCKED`, 이름, 인원)는 이 사본에서 나온다: 층 스냅샷의 `slots`, 바뀌면 그 층에 `StudioSlotUpdated`(층 seq). 작업실 이름·잠금이 바뀌면 방에 `StudioUpdated`(방 seq). 엘리베이터 목록에 보이는 것이 바뀌면 월드 힌트 `FloorsChanged`(seq 0, 1초에 한 번 이하로 묶음, 판정 R26). 클라이언트는 목록이 열려 있을 때만 다시 묻는다.
- 회수·반납(`StudioClosed`)은 안에 있던 사람 모두를 들어온 문 앞으로 내보내고(`StudioExited(CLOSED)`, 층 스냅샷) 문을 `EMPTY` 로 바꾼다(판정 R10). 큐 지우기는 M5 의 훅이다.
- 층은 지우지 않는다. 2층은 처음부터 있다(마이그레이션 시드, 판정 R2). 1층은 정적 맵, 2층 이상은 `floor-template`.

### 잠금 확인은 액터 밖에서 하고 결과만 넣는다

- 액터 스레드에서 I/O·DB·BCrypt 를 하지 않는다(ADR-0010). 비밀번호가 있는 `EnterStudio` 는 실시간 어댑터가 작은 bounded 풀에서 `StudioAccessService.checkPassword` 로 확인하고, 결과를 허가 `EntryGrant`(`PASSWORD_OK(lockVersion)`·`PASSWORD_WRONG`·`RATE_LIMITED`)로 명령에 담는다. 액터는 `lockVersion` 이 지금 사본과 같을 때만 받는다: 확인과 입장 사이에 잠금이 바뀌면 옛 허가로는 들어가지 못한다(`STU-002`).
- 실패 횟수 제한(작업실·사용자당 10분에 5번)은 studio-app 의 메모리 카운터다(판정 R4, 단일 인스턴스 ADR-0002). 재시작하면 초기화된다(KI-027).

## Alternatives

- **작업실마다 액터 하나**: 방의 스레드가 나뉘어 한 작업실의 부하가 다른 곳을 늦추지 않는다. 버린 이유: 들어가기·나가기·회수가 층과 방 두 액터에 걸친 전이가 되어(층에서 빠짐 + 방에 들어감 + 정원 확인) 순서·원자성을 다시 만들어야 하고(ADR-0002 가 피하려던 것), 같은 방 듣기 규칙(M3)이 액터를 넘나든다. 규모(건물 50명, 작업실 8명)에서 액터 하나의 틱은 1ms 아래다(`docs/load-smoke.md`, 작업실 4개 × 8 + 복도 10명: 틱 p99 0.7ms).
- **작업실 내부 상태를 DB 에 저장**: 위치·출입은 초당 수십 번 바뀌는 휘발성 상태라 메모리 권위 원칙(ADR-0002)에 어긋난다.
- **액터가 이벤트 내용으로 사본을 고친다**: 이벤트가 커밋 순서와 다르게 도착하면 옛 상태가 이긴다. 이벤트를 신호로만 쓰고 매번 다시 읽는다. 다시 읽기가 실패하면 같은 릴레이 스레드에서 몇 번(1·2·4·8·16초) 다시 읽고, 5분마다 목록 전체를 다시 읽어 `LoadDirectory`(멱등)로 맞춘다: 잠금 변경을 놓쳐 문이 열린 채 남지 않게(M4 최종 리뷰 M1). 같은 스레드라 "마지막에 들어간 것이 최신" 이 그대로다.

## Consequences

- 층과 방이 같은 코드를 쓰므로 순번·스냅샷·재동기 규칙(ADR-0004)이 그대로 맞는다. 범위 밖 이벤트는 클라이언트가 버린다.
- 방이 같은 액터에 있으므로 정원·출입·회수가 한 명령 안에서 원자적이다. 대신 모든 작업실의 부하가 한 스레드에 모인다. 다중 인스턴스나 큰 규모가 필요해지면 건물(월드) 단위로 나누고(ADR-0002), 같은 프로토콜 뒤에서 방을 액터로 쪼갤 수 있다.
- 실시간 알림(`StudioNotice`)은 액터를 거치지 않고 사용자 소켓에 직접 간다. 그래서 회수 때 알림이 `StudioExited(CLOSED)` 보다 먼저 올 수 있다(KI-028). 웹은 둘의 순서를 가정하지 않는다.
- 운영에서는 기능 플래그(`loft.features.studios`, `VITE_FEATURE_STUDIOS`)가 꺼져 있는 동안 작업실 입장·알림·`FloorsChanged` 가 클라이언트에 닿지 않는다(층은 목록에서 온다). 마일스톤을 마치는 배포에서 켠다: M4 최종 수정에서 서버는 `application.yml` 의 `${LOFT_FEATURES_STUDIOS:true}`, 웹은 `apps/web/Dockerfile` 빌드 단계의 `ARG`/`ENV VITE_FEATURE_STUDIOS=true` 로 켰다(`.dockerignore` 가 `.env.*` 를 빼므로 `.env.production` 은 이미지에 닿지 않는다, 최종 리뷰 I2).
- 검증: 액터 테스트(가상 시계), `StudioRealtimeIT`(진짜 소켓, FIFO 장벽), 라이브 e2e `apps/web/e2e/live/studio.spec.ts`(두 브라우저, 와이어 장벽, 잠금, 정원 8, 새 층, 반납), 부하 스모크 `corepack pnpm load:smoke:studios`.
