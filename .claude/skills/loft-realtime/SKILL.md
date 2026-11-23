---
name: loft-realtime
description: Use when touching WebSocket messages, packages/protocol, the world actor, event seq/snapshots, or clock/playback sync on either side
---

# loft-realtime

WebSocket + Protobuf 프로토콜, 월드 액터, 이벤트와 순번, 스냅샷 재수화, 시계 동기화 규칙. **백엔드와 프론트엔드 양쪽**에 적용한다.
출처는 설계 문서 §14.4(`docs/superpowers/specs/2026-11-04-loft-design.md`, 배경은 §5.3, §10.3). 각 규칙 끝의 `[출처]` 는 그 규칙이 생긴 경험이다.

서버 코드는 `loft-backend`, 클라이언트 코드는 `loft-frontend` 스킬도 함께 쓴다.

## 상태 소유

- 실시간 상태(위치, 작업실 출입, 주인, 잠금, 재생 타임라인, perform 상태)는 **서버 메모리**가 권위를 갖는다. 큐, 업로드, 계정처럼 남아야 하는 것만 DB 에 저장한다.
- 서버 인스턴스는 **하나**다. 이 제약을 ADR 로 문서화한다(`docs/adr/0002-single-instance-in-memory-authority.md`). 수평 확장이 필요해지면 채널(월드)을 인스턴스 단위로 나눈다. `[pfplay-platform ADR-009: 단일 인스턴스 전제를 숨겨둔 문제]`
- **월드 하나 = 액터 하나**: 월드의 모든 명령(이동, 입장, 큐 변경, 잠금, 타이머)은 그 월드 전용 단일 스레드 큐에서 순서대로 처리한다. 락이 필요 없고, 퇴장 처리와 분양 회수 같은 여러 단계 전이가 원자적이다. `[pfplay-platform: 분산 락 실패 시 작업 유실]`
  - 액터 밖에서 월드 상태를 직접 읽거나 고치지 않는다. WebSocket 핸들러는 디코딩한 명령을 액터에 넘기기만 한다.
  - M2 의 월드 액터 결정(단일 스레드 메일박스, 20Hz 틱, 층별 seq·스냅샷 R1/R16, 이동 예산 R28, 유예·정원·속도 제한, 송신 큐 R19/R20, 4409 R27/R33)은 `docs/adr/0010-world-actor-and-ticks.md` 에 모았다. 바꾸면 그 ADR 을 고친다.
  - **들리는 사람 집합(M3 V2, V2b)**: 액터가 차단 쌍(`SetBlocks`/`AddBlock`/`RemoveBlock`)을 갖고, 4틱마다(5Hz) 바뀐 층만 `HearingRule.pairs`(5타일 들어옴/6타일 나감, 같은 방 = 들림, 방 안↔밖·차단 = never)로 다시 계산해 집합이 바뀐 사람에게만 `WorldOutbox.audibleSet(AudibleSet)`(전체 집합, 월드 전체 단조 `version`)을 보낸다. **관계는 대칭이다**(R18: 음성 강제가 발행자 쪽 구독 권한뿐이라 한 집합 = 내가 듣는 사람 = 나를 들을 수 있는 사람). 히스테리시스는 듣는 사람별이 아니라 층별 **연결 쌍(`HearingPair`) 집합**에 두고 각 집합은 거기서 파생한다 — 듣는 사람별 이전 집합으로 판단하지 않는다. 소켓이 닫힌 사람(유예 중)은 바로 모든 쌍에서 빠지고(R19), 퇴장·엘리베이터·새 연결 재입장 때도 쌍을 지워 다시 시작한다. 입장·재접속·엘리베이터·스냅샷 요청 뒤에는 변화 없어도 새로 보낸다. 자세한 규칙은 ADR-0010 "들리는 사람 집합".
  - **배선(M3 V5, `api.realtime`)**: `WorldOutbound.audibleSet` → 그 사람의 소켓 큐에만 `VoiceAudibleSet`(seq 0, 층 범위 또는 작업실 범위, 반경은 `WorldSettings.hearing`), `loft.features.voice=false`(`FeatureProperties.voice`) 면 버림(R17). `WorldOutbox.audibleSet` 에 기본 구현은 없다(빠뜨리면 컴파일 오류). 집합은 기준점(Snapshot·FloorChanged·StudioEntered) 뒤 틱에서만 나오고 소켓 큐가 FIFO 라 와이어에서 기준점 뒤에 온다 — 이 순서를 깨는 경로(직접 쓰기, 별도 큐)를 만들지 않는다. 차단은 `WorldBlocks`: 입장 때 소켓 스레드에서 읽어 **`Join` 명령에 담는다**(따로 `SetBlocks` 를 먼저 보내면 그 사이 유예 만료가 지울 수 있다 — 함께 적용돼야 하는 상태는 명령 하나로 보낸다), 이벤트 `UserBlocked`/`UserUnblocked`(AFTER_COMMIT) → `AddBlock`/`RemoveBlock`, 읽기 뒤에 커밋된 이벤트는 세대 번호로 알아채 입장 뒤 다시 읽기. 액터에서 값을 읽어야 하면(신고 맥락의 `Locate`) 명령에 `CompletableFuture` 를 담아 액터가 채우고 묻는 쪽이 시간 제한을 두고 기다린다 — 액터가 기다리거나, 미래에 비동기 아닌 단계를 이어 액터 스레드에서 돌게 하지 않는다.
  - **작업실 연결(M4 S5)**: 층(2층 이상)과 작업실 목록은 시작 때 `api.realtime.StudioWorldFeed` 가 `StudioDirectory` 로 읽어 `LoadDirectory` 로 넣는다(웹 서버보다 먼저). 이후 studio 이벤트(AFTER_COMMIT)는 `world-infra` 의 `StudioEventRelay` 가 **한 스레드에서 차례로** 처리한다: 바뀐 작업실은 이벤트 내용이 아니라 그 순간 목록을 다시 읽어 `StudioChanged`(없으면 `StudioClosed`)로 넣으므로 마지막에 들어간 것이 늘 최신 커밋 상태다. 다시 읽기가 실패하면(DB 순단) 같은 스레드에서 1·2·4·8·16초 뒤 다시 읽고, 5분마다 목록 전체를 같은 스레드에서 다시 읽어 `StudioFeed.reload` → `LoadDirectory`(멱등)로 맞춘다 — 실패한 잠금이 문을 열어 둔 채 남지 않게(M4 최종 리뷰 M1). 리스너는 트랜잭션 밖 이벤트도 받는다(`fallbackExecution`). 비밀번호가 있는 `EnterStudio` 는 `StudioEntryRequests` 가 작은 bounded 풀(소켓마다 한 번에 하나, 넘치면 `WLD-004`)에서 `StudioPasswords` 로 확인하고 결과(`EntryGrant`)만 액터에 넣는다. 비밀번호는 로그에 남기지 않는다. 작업실 결과는 notification BC가 저장하고 `NotificationsChanged`로 그 사용자의 열린 소켓 모두에 직접(seq 0) 보낸다(`WorldOutbound.toUser`). 옛 봉투 65/`studio_notice`는 영구 예약이며 알림 플래그와 옛 확인 API는 제거됐다(ADR-0029). 출시된 작업실 연결과 목록·변경 힌트는 항상 제공한다.
  - **작업실 = 액터 안의 방(M4, ADR-0013)**: 작업실 내부는 따로 액터가 아니라 같은 액터의 방이다. 범위 `Scope{world_id, studio_id}`(floor_id 비움), 맵 `studio`, 방마다 단조 seq(방이 비었다 다시 열려도 이어 센다, `RoomRegistry`). 위치·말풍선·이모지·사람 목록·스냅샷은 층과 같은 기계(`FloorState`)로 방 안에서만 오간다(방 → 복도, 복도 → 방, 방 A → 방 B 모두 안 감). 들어가기는 한 명령 안에서 층에 `PresenceLeft(FLOOR_CHANGED)` → 방에 `PresenceJoined` → 본인에게 직접 `StudioEntered`(방 스냅샷, seq 0), 나가기·회수·반납은 반대로 `StudioExited`(층 스냅샷)이다. 들어가는 사람은 자기 `PresenceJoined` 를 `StudioEntered` 보다 먼저 받을 수 있다: 스냅샷이 덮으므로(`Snapshot.seq` ≥ 그 seq) 클라이언트는 들어가는 중 받은 그 범위의 이벤트를 버린다. 정원 8 은 유예 중인 사람을 센다. 층 문 상태는 `StudioSlotUpdated`(층 seq), 방의 이름·잠금은 `StudioUpdated`(방 seq), 엘리베이터 목록 변화는 `FloorsChanged`(seq 0, ≤1/s). 잠금 확인(BCrypt)은 액터 밖, 결과 `EntryGrant` 의 `lockVersion` 이 지금과 다르면 거절(`STU-002`). 부스는 이동 검증에서 막힘(M6 까지). 검증: `StudioRealtimeIT`, 라이브 `apps/web/e2e/live/studio.spec.ts`(와이어 장벽), `corepack pnpm load:smoke:studios`(범위 밖 프레임 0).
  - 액터가 처리하는 명령은 모두 `WorldMetrics` 포트로 시간을 잰다(`loft.world.command{command=Tick|Move|…}`, p50/p95/p99, `api.realtime.MicrometerWorldMetrics`). 액터는 시계를 읽지 않는다(측정 시간은 레지스트리의 것). `dev` 프로필에서 `/actuator/metrics/loft.world.command?tag=command:Tick`.
  - **재생은 예외(M5, ADR-0015)**: 재생 타임라인(지금 곡·시작 서버 시각·D)과 큐 변경은 액터가 아니라 `playback` BC 의 `PlaybackEngine`(채널마다 잠금 + 메모리 `Timeline`, 변경마다 자기 트랜잭션, 곡 끝 타이머 + 1초 점검)이 소유한다. 액터는 청중만 내준다: world-app `AudienceDirectory`(방 = `studio:<id>`, 1층 방 밖 = `hall`, 유예 포함 멤버·살아 있는 연결·`hallFloor()` 의 불변 사본)를 **그 명령의 응답을 송신 큐에 넣기 전에** 게시하고(입장 직후의 상태 변경을 놓치지 않게), 방·홀이 비거나 차는 것은 `OccupancyFeed` 로 액터가 아닌 `world-occupancy` 스레드에서 알린다. playback 코드·DB 는 액터 스레드에서 부르지 않는다. 엔진의 1초 점검이 점유를 사본과 다시 맞춘다(알림만 믿지 않는다, R37).
- 큐 변경처럼 DB 에 저장되는 명령은 액터 안에서 저장이 성공한 뒤에 이벤트를 내보낸다. (재생 큐는 위 예외: 엔진이 커밋 뒤 상태를 낸다.)
- 위치는 초당 10~20회, 변경분만 보낸다. (§10.3)

## 이벤트와 순번

- 모든 서버→클라이언트 이벤트는 범위(월드 또는 작업실)별 **단조 증가 `seq`** 를 가진다. 클라이언트는 빈 번호나 역전을 발견하면 **스냅샷을 다시 받는다**. 재연결도 이벤트 재생이 아니라 스냅샷 재수화로 처리한다. `[pfplay-web·platform: seq 없음, 순서 역전]`
  - 직접 응답(`Pong`, `Error`, `Snapshot`, `FloorChanged`, `FloorList`, `PositionCorrection`)과 듣는 사람별 직접 메시지 `VoiceAudibleSet`(M3, 40번, 전체 집합 + `version`: 서버는 월드 전체에서 단조 증가하는 번호를 쓰고, 클라이언트는 연결·`JoinWorld`·층 이동마다 마지막 적용 번호를 0 으로 되돌린 뒤 `version ≤ 마지막 적용` 을 버림)은 `seq = 0`, 브로드캐스트 이벤트는 `seq ≥ 1`. **예외: `ChatBubble`·`Emote` 는 층 방송이지만 `seq = 0`**(M3 Ruling R3, `FloorEvent.sequenced() == false`, `FloorBroadcast` 가 seq ≠ 0 이면 거부). **작업실 방 안에서도 같다**(M4 Ruling R12: 방 seq 를 쓰지 않는다): 보낸 사람과 차단 쌍인 사람을 빼고 보내므로(`FloorBroadcast.excluded`, `recipients` 에 이미 빠져 있음) 순번이 있으면 빈 번호가 생긴다. 상태가 아니라 스냅샷과 무관하다. 스냅샷은 본문 `Snapshot.seq` 를 기준점으로 담고, 층 브로드캐스트는 보낸 사람을 포함해 그 층의 입장한 모든 연결로 간다(ADR-0004, `server.proto` 주석). 클라이언트는 `seq = 0` 을 순번 검사에서 제외한다. (`docs/adr/0004-protobuf-websocket-protocol.md`)
  - **`PlaybackState`(M5, ServerMessage 90)는 seq 0 직접 메시지인 전체 상태 + `version`** 이다(R3): 채널(`studio:<id>`·`hall`), 지금 곡(`startedAtServerMs`, 그 곡의 `delayMs`), 다음 곡들, 설정 D. 범위는 작업실 `Scope{world, studio_id}` / 홀 `Scope{world, floor_id "1"}`. `version` 은 채널마다 엄격히 증가하고 재시작 뒤에도 앞선 값보다 크다(부팅 ms × 1000 + 카운터). 클라이언트는 들고 있는 것보다 **작은** 버전을 버리고, 같은 버전은 상태를 들고 있을 때만 중복으로 조용히 버린다(들고 있지 않으면 적용, R23). 보내는 때: 바뀔 때마다 그 채널 청중의 연결 모두(`api.realtime.PlaybackPushes`, 채널 잠금 아래라 송신 큐에 넣기만), 기준점(`StudioEntered`, 1층 `Snapshot`/`FloorChanged`, 1층으로 나오는 `StudioExited`, 재동기 스냅샷)을 큐에 넣은 **직후** 같은 소켓으로 한 번(`WorldOutbound.Listener.baseline` → `api.realtime.PlaybackRequests`, `playback-push` 스레드에서 `stateOf`), 그리고 클라이언트 `RequestPlayback`(ClientMessage 90)의 답. 답할 수 없으면(채널 없음·닫힘, 읽기 실패) **빈 상태**(`channel_id ""`, 버전 0)로 답하고 `COM-400` 을 쓰지 않는다(R19: `COM-400` 은 상관 id 가 없어 진행 중인 입장을 끝낸다, KI-030). 웹은 빈 상태 = "여기서는 아무것도 안 나옴". 사본으로 대상을 고르므로 들어가는 경계에서는 같은 상태가 기준점 앞(범위 밖, 버림)에도 올 수 있다: 클라이언트는 현재 채널이 아닌 상태를 `playback_state_out_of_scope` 로 기록하고 버린다. 미디어 URL 은 방송에 넣지 않는다(R9, `GET /api/playback/items/{id}/media`).
- **쪽지 `MessagesChanged`(M22, ServerMessage 230, `message.proto`)** 는 seq 0 직접 메시지다. 커밋 뒤에만, 두 참가자의 모든 연결(모든 탭)로 `api.realtime.WorldMessagePusher`(social-app의 `MessagePusher` 포트, ADR-0033)가 보낸다. 받는 쪽 관점의 `ConversationSummary`, 더해진 `MessageItem`, 상대가 읽은 위치, 안 읽은 대화 수를 싣는다. 새 쪽지, 읽음 위치, 상대의 탈퇴 때 보낸다. 재연결은 이벤트가 아니다: 웹은 (재)연결 때 첫 페이지를 다시 읽는다(ADR-0030, M19 R18).
- 상태 전이는 **하나의 이벤트**로 보낸다. 예: 분양 회수는 `StudioRevoked(studioId, prevOwner, reason)` 하나로 보내고, 큐 비우기·잠금 해제·주인 제거를 별도 이벤트로 쪼개지 않는다. 클라이언트가 중간 상태를 보지 않게 한다. `[pfplay-platform: EXIT + 등급 변경 분리 문제]`
- 아웃박스는 첫 버전에서 쓰지 않는다. 이유: 단일 프로세스 안에서 직접 전달하고, 유실은 `seq` + 스냅샷으로 복구하며, 프로세스가 죽으면 모든 연결이 끊겨 어차피 재수화한다. pfplay 의 유실은 인스턴스 간 Redis pub/sub 과 키 만료에서 왔다. 다중 인스턴스로 가면 다시 검토한다. (`docs/adr/0003-no-outbox-in-v1.md`)
- **정확성은 주기 점검으로 보장한다**: 액터가 주기적으로 불변식(유예가 지난 끊긴 세션, 끝났는데 진행 중인 재생, 정원 초과, 분양 DB 상태와 메모리 상태의 불일치)을 검사하고 고친다. 판정은 클라이언트 신호가 아니라 실제 살아 있는 WebSocket 세션 기준이다. `[pfplay-platform ADR-008/009, 재생 11시간 정지 사례]`

> **M9:** 이 문서의 과거 10초 유예·조용한 재개 설명은 `docs/adr/0019-away-presence.md`(away, 소켓 손실 후 10분)로 대체됐다. 연결된 away는 음성을 유지하고 소켓 손실은 fail-closed다.

- 연결 끊김 → 유예(10초) → 확정 퇴장. 서버 부팅 직후에도 유예를 둔다.

## 프로토콜

- 메시지는 `packages/protocol` 의 Protobuf 하나가 출처다. 클라이언트↔서버 봉투 하나에 `oneof` 로 종류를 나눈다. 하위 호환을 깨는 변경 금지(필드 번호 재사용 금지, `reserved`). enum 이나 타입을 손으로 복제하지 않는다. `[pfplay-web TD-006]`
  - 봉투: `loft.v1.ClientMessage`(`oneof body`), `loft.v1.ServerMessage`(`seq`, `scope`, `oneof body`). 정의 파일: `packages/protocol/proto/loft/v1/{common,world,client,server,studio,voice}.proto`.
  - 생성물: Java `com.jeeklee.loft.protocol.v1.*`(`apps/server/protocol` 모듈에서 생성, `runnable:server` 의 실시간 어댑터만 사용), TS `@loft/protocol`(`ClientMessageSchema`, `ServerMessageSchema`, `create`, `toBinary`, `fromBinary`). 생성물을 손으로 고치지 않는다.
  - 메시지 종류를 지울 때는 필드를 `reserved` 로 남긴다. buf breaking 검사(`FILE`)가 PR 에서 `main` 대비 확인한다(CI `protocol` 잡). CI 를 모든 마일스톤(M6) 이후까지 꺼 둔 동안(TD-002)은 이 검사가 돌지 않으므로 리뷰에서 `reserved` 를 확인한다.
- 전송: 경로 `/ws`, **바이너리 프레임**만. 서버는 깨진 바이너리 프레임이나 텍스트 프레임을 받아도 연결을 끊지 않고 `Error{code="COM-400"}` 를 `seq = 0` 으로 응답한다. 클라이언트는 디코딩할 수 없거나 알 수 없는 `ServerMessage` 를 받으면 죽지 않고 `recordClientEvent("message_decode_failed")` 후 무시한다.
- 모든 이벤트는 대상 `worldId`/`studioId` 를 담고(`Scope`), 클라이언트는 현재 범위와 다르면 버린다. `[pfplay-web]`
- ID 는 메시지와 JSON 에서 문자열이다.
- 허용 출처(`loft.realtime.allowed-origins`, env `LOFT_WS_ALLOWED_ORIGINS`) 기본값은 **비어 있다**(같은 출처만). Vite 출처는 `dev` 프로필에서만, 운영은 정확히 `https://loft.jeeklee.com`. M1 은 WebSocket 인증을 핸드셰이크에서 한다(`HandshakeInterceptor` 가 업그레이드 전에 401/403). `onopen` 뒤에 끊으면 클라이언트가 재연결을 반복한다. `[M0 final review I2]`
- 인증 계층(M1 U5): 보안 필터 체인(`SecurityConfig` + `OnboardingGuardFilter`)이 `/ws` 를 먼저 401 `COM-401`/403 `IDN-004` 로 막고, `RealtimeHandshakeInterceptor` 가 같은 규칙을 다시 확인(심층 방어)한 뒤 소켓 세션 속성에 `UserId`(`RealtimeSessionAttributes.USER_ID`, 읽기는 `RealtimeSessionAttributes.userId(session)`)와 HTTP 세션 id 를 묶는다. 세션 속성을 쓰는 곳은 인터셉터 하나다.
- 열린 소켓은 `RealtimeConnections` 에 등록된다. 계정 탈퇴(`UserDeletedEvent`, AFTER_COMMIT)는 그 사용자의 모든 소켓을, 로그아웃(identity 의 `SessionLogoutListener` 빈, 세션 무효화 **뒤에** 호출. 같은 id 로 여러 번 불려도 되게 멱등)은 그 HTTP 세션으로 연 소켓만 **종료 코드 4401 `unauthenticated`** 로 닫는다(ADR-0004). 세션 만료(30일 비활동)는 이벤트가 없으므로 `RealtimeSessionSweep` 이 `loft.realtime.session-check-interval`(기본 60초)마다 열린 소켓을 `RealtimeLoginCheck`(주입한 `Clock`)로 다시 확인해 4401 로 닫는다(KI-006). 테스트는 `sweep()` 을 직접 부른다. 핸들러는 소켓을 **먼저 등록하고 그다음** `RealtimeLoginCheck` 로 계정·HTTP 세션을 다시 확인한다(아니면 4401). 핸드셰이크 검사와 등록 사이에 끝난 탈퇴·로그아웃을 놓치지 않기 위해서다. 출처 검사(`OriginHandshakeInterceptor`)는 인증 인터셉터보다 앞에 둔다.
- **소켓에 쓰는 곳은 `RealtimeConnections` 하나다**(M1 review m5). `session.sendMessage`/`session.close` 를 직접 부르지 않는다. `register` 가 소켓을 `ConcurrentWebSocketSessionDecorator`(`loft.realtime.send-time-limit` 5초, `send-buffer-size-limit` 512KB, `TERMINATE`)로 감싸 보내기를 직렬화한다. `send(session, ServerMessage)` 는 던지지 않고, 다른 호출자가 쓰는 중이면 버퍼에 넣고 바로 돌아간다. **하지만 소켓이 비어 있으면 그 호출자가 직접 쓰고, 쓰기가 끝날 때까지 최대 send-time-limit 동안 막힌다**(Ruling R19: `register` 가 Tomcat 세션 속성 `org.apache.tomcat.websocket.BLOCKING_SEND_TIMEOUT` 을 send-time-limit 으로 둬서 데이터·닫기 프레임 모든 쓰기가 그 안에 끝난다). 그러므로 **월드 액터나 틱 스레드에서 `send` 를 부르지 않는다**. W5 는 브로드캐스트를 I/O 실행기에 넘긴다. 한도를 넘은 소켓은 `RealtimeSendOverflow` 로 한 번 넘어가고, **넘침은 되돌릴 수 없다**(Ruling R20): 데코레이터가 그 뒤 모든 메시지(스냅샷 포함)를 조용히 버리므로, 유효한 정책은 소켓을 닫는 것뿐이다(기본: 4500 `SESSION_NOT_RELIABLE` → 클라이언트가 재연결해 스냅샷으로 재수화, ADR-0004). 닫지 않는 정책은 아무도 닫지 않는 침묵 소켓을 남긴다. 느린 클라이언트에게 닫지 않고 스냅샷을 다시 보내려면 **W5 가 `send` 를 부르기 전에 자기 소켓별 큐 깊이를 보고** 밀린 이벤트 대신 스냅샷을 보낸다. 닫기는 전용 플랫폼 스레드 풀(16개, 넘치면 대기열)에서 돈다: 로그아웃·탈퇴 요청 스레드가 멈춘 클라이언트를 기다리지 않는다. Spring 데코레이터의 `close` 는 다른 보내기가 한도 검사로 잠금을 쥔 동안 **아무것도 하지 않고 돌아오므로**, `RealtimeConnections` 가 닫기가 실제로 소켓에 닿았는지 확인하고 몇 번 다시 시도한 뒤 직접 닫는다.
- **월드 어댑터(M2 W5, `api.realtime`)**: `RealtimeWebSocketHandler` 는 Ping 만 직접 답하고 월드 명령은 `WorldGateway` 에 넘긴다. 게이트웨이는 디코딩(`WorldMessages.decode`: `FACING_UNSPECIFIED` = 방향 유지, `EMOTE_KIND_UNSPECIFIED` = 직접 `WLD-005`)한 명령을 `actor.tell` 할 뿐 월드 상태를 읽지 않는다. `JoinWorld` 의 프로필(이름·태그·외형)은 게이트웨이가 소켓 스레드에서 `ParticipantProfiles` 로 읽어 명령에 담는다(액터 스레드에서 DB 금지). **소켓 하나 = 사람 하나**: 같은 계정의 다른 소켓이 `JoinWorld` 를 보내면(R33: 입장한 소켓만 사람을 가진다) 이전 소켓을 4409 로 닫고 액터의 `Join` 이 같은 사람을 새 연결로 옮긴다(층·위치 그대로, PresenceLeft/Joined 없음). 교체된 소켓이 닫혀도 `Disconnect` 가 아니다(현재 연결만 끊김으로 친다). "현재 연결" 기록과 `Join` 전달은 사용자별 잠금 안에서 함께 한다. 로그아웃·세션 점검(4401)·연결 끊김 = `Disconnect`(유예 10초), 탈퇴 = 즉시 `Leave`. 닉네임·아바타 변경 이벤트(AFTER_COMMIT) = 프로필을 다시 읽어 `UpdateProfile`.
- **월드 송신은 소켓별 큐(`WorldOutbound`)**: 액터의 `WorldOutbox` 호출은 메시지를 한 번 만들어(방송은 받는 사람 모두 같은 객체) 각 소켓 큐에 넣고 바로 돌아간다. 소켓마다 한 번에 하나의 비우기 작업이 `world-out-N` 플랫폼 스레드에서 `RealtimeConnections.send` 를 부른다. 멈춘 소켓은 자기 스레드와 큐만 붙잡는다. 큐가 `loft.world.resync-depth` 를 넘으면 그 소켓의 층 이벤트를 버리고(새로 오는 것도), 큐가 비면 `RequestSnapshot` 을 액터에 보내고, 그 소켓의 Snapshot/FloorChanged 가 올 때까지 층 이벤트를 계속 버린다(그 사이 이벤트는 스냅샷이 덮는다). 스냅샷 대기는 `WLD-002` 응답으로 끝나고, 요청이 사라졌으면 `resync-depth` 만큼 더 버린 뒤 다시 요청한다(영원히 버리지 않는다). 직접 응답은 버리지 않고, `close-depth` 를 넘으면 4500 으로 닫는다. `RequestSnapshot`·`ListFloors` 는 게이트웨이가 소켓마다 초당 2회, `JoinWorld` 는 초당 1회(프로필 읽기 전에)로 제한한다(`WLD-004`). **들어오는 흐름 제어(R34)**: 핸들러가 모든 프레임을 디코딩 전에 `WorldGateway.admit`(소켓별 토큰 버킷 `loft.realtime.inbound-*`, 60/s·버스트 30, 넘으면 버리고 `WLD-004` 초당 한 번, 3초 넘게 계속이면 1008)에 통과시킨다. 입장하지 않은 소켓의 명령은 게이트웨이가 `WLD-002` 로 답하고 액터에 보내지 않는다. 클라이언트 명령은 `WorldRuntime.offer`(메일박스 상한 `loft.world.mailbox-capacity`, 넘치면 1013 으로 그 소켓을 닫음)로, 어댑터 자신의 명령(끊김·퇴장·프로필·재동기)은 `tell` 로 넣는다. 틱·주기 점검은 액터 스케줄러가 직접 넣어 버려지지 않는다. 클라이언트는 1008/1013 뒤 60초 동안 Pong 으로 백오프를 되돌리지 않는다. `WorldRuntime` 은 웹 서버보다 먼저 시작하고 나중에 멈춘다(종료 중 소켓 닫기가 멈춘 메일박스에 부딪히지 않게), 멈춘 뒤의 `tell` 은 조용히 버린다. 이 배선은 `WorldResyncWiringTest`(진짜 액터·런타임·큐, 멈춘 가짜 소켓, 스레드 이름 검사)와 `StalledSocketIT`(진짜 TCP 로 읽지 않는 클라이언트, 다른 사람 지연·4500 닫기·유예 퇴장. 멈춘 클라이언트는 닫기 프레임을 받지 못하고 연결이 끊긴다, KI-009)가 지킨다.
- 클라이언트(`socket-client.ts`)는 4409 를 받으면 재연결하지 않는다(`onRejected("replaced")`, 다른 탭과 서로 밀어내지 않게). 4401 을 받으면 재연결하지 않고 `onRejected("unauthenticated")`, 열리기 전에 닫히면 백오프를 이어 가며 `onRejected("handshake_failed")` 를 알린다. `app/realtime-connection.ts` 는 둘 다 viewer 쿼리를 invalidate 해서 401 이면 가드가 `/login` 으로 보낸다. 4401 뒤 다시 확인한 viewer 가 아직 온보딩 상태면 `client.resume()` 으로 **보통 재연결 백오프를 거쳐** 다시 연결한다(시도 횟수는 Pong 에서만 0). `app/realtime-connection.ts` 는 4409 에서 세션을 다시 확인하지 않고 연결 store 의 `replaced.useHere()` 를 채우고, `widgets/world-notice` 가 "다른 탭에서 열려 있어요" 알림과 "여기서 다시 열기" 버튼을 보여 준다(누르면 `client.resume()`, 서버가 다른 탭을 4409 로 닫는다).

## 시계와 재생

- 서버는 재생 이벤트에 `playbackId`, `startedAt`, `serverNow` 를 담는다. 클라이언트는 핑 왕복으로 시계 오프셋을 추정한다. `[pfplay-web: 클라이언트 시계 무보정, #403]`
  - 오프셋 추정: 최근 샘플 중 RTT 가 `0..5000`ms 인 것만 쓰고, RTT 최소 샘플로 `serverNow - (clientSentAt + rtt / 2)`. RTT 가 음수이거나 5000ms 초과(탭이 잠들었다 깬 경우 등)인 샘플은 버린다.
  - 연결 직후에는 Ping 을 0.25초 간격으로 4번 더 보낸다(M5 R38, `socket-client.ts` `CLOCK_BURST_*`): 페이지 로드 중 늦게 처리된 Pong 하나(왕복이 비대칭이라 오차 최대 RTT/2)에 추정이 머물지 않게. 버스트 Ping 은 Pong 감시(“틱에 답 없는 Ping 2개”)에 세지 않는다.
  - 시간은 서버는 주입한 `java.time.Clock`, 클라이언트는 주입한 `now: () => number` 로만 다룬다. 테스트에서 고정 시계를 넣을 수 있어야 한다.
- 재생 위치는 `0..duration` 으로 제한하고, 범위를 벗어나면 정지 후 재동기화한다. 드리프트가 임계값을 넘으면 seek 하는 **주기 보정 루프**를 둔다.
  - M5 값(R6, R7): 위치 = `songPositionMs(serverNow, startedAt, D)` = `serverNow − startedAt − D`(`shared/lib/playback/position.ts`, 음수 = 아직 시작 전, M6 공연자 경로는 D = 0). 새 곡은 서버 기준 1.5초 뒤 시작(`max(now + 1500, prevEnd + max(0, prevD − nextD))`), D 는 400–1500ms(50 단위, 기본 500), 곡 경계에서만 바뀐다. 드리프트(`shared/lib/playback/drift.ts`): 1초마다 재고 |오차| > **200ms** 면 seek, seek 뒤 3초는 재지 않음, 탭이 다시 보이면 즉시. 곡이 끝났는데 3초 안에 새 상태가 없으면 `RequestPlayback`.
  - 주기 점검은 200ms 아래를 고치지 않는다. 그래서 오프셋 추정이 50ms 넘게 바뀌면 바로 50ms 임계값으로 다시 잰다(`PlaybackSession.clockOffsetChanged` → `DriftCorrector.realign`, R38, KI-037). mp3 의 브라우저 간 시작점 차이(≤ 50ms)는 고치지 않는다(KI-034).
- 다시 로드하는 트리거는 영상 ID 가 아니라 **`playbackId`** 다(같은 곡이 연속으로 와도 다시 재생). `[pfplay-web #384]` M5 에서는 `(itemId, startedAtServerMs)` 가 그 키다(홀 플레이리스트는 같은 곡을 새 시작 시각으로 다시 튼다).

## 재연결 (클라이언트)

- 재연결은 지수 백오프 + jitter, 상한 30초. 시도 횟수는 연결 뒤 **첫 Pong** 을 받아야 0 으로 되돌린다(`onopen` 에서 되돌리면 받자마자 끊는 서버에 ≤500ms 간격으로 영원히 재연결한다). `[M0 final review minor 7]` 반쯤 열린 TCP(네트워크 전환·잠 깨기)는 Pong 감시가 끊는다: Ping 틱에 답 없는 Ping 이 2개면 클라이언트가 닫고 보통처럼 재연결한다(벽시계가 아니라 틱으로 센다, M3 F1·KI-024).
- 소켓 클라이언트는 "원하는 구독 집합"을 단일 출처로 두고, 재연결 시 그것으로 맞춘 뒤 스냅샷을 받는다. (§14.5)
- 연결, 끊김, 재수화, 범위 밖 이벤트, 드리프트 보정은 `recordClientEvent` 로 기록한다.

## 경로와 명령 (루트에서 `corepack pnpm`, 서버는 `apps/server`. 2026-11-04 `main` 에서 실행 확인)

| 무엇 | 경로·명령 |
|---|---|
| proto 정의 | `packages/protocol/proto/loft/v1/{common,world,client,server,studio,voice,playback}.proto` |
| buf 설정 | `packages/protocol/buf.yaml`(lint `STANDARD`, breaking `FILE`), `buf.gen.yaml` |
| TS 코드 생성 | `pnpm --filter @loft/protocol generate` |
| 프로토콜 테스트 / lint | `pnpm --filter @loft/protocol test`, `pnpm --filter @loft/protocol lint` (`buf lint`) |
| 서버 WebSocket | `apps/server/runnable/server/src/main/java/com/jeeklee/loft/api/realtime/` (`RealtimeWebSocketConfig`, `RealtimeWebSocketHandler`, `ServerMessages`) |
| 서버 테스트 | `cd apps/server && ./gradlew :runnable:server:test --tests '*ProtocolRoundTrip*'`, `./gradlew :runnable:server:integrationTest --tests '*RealtimeWebSocketIT*'` |
| 클라이언트 소켓·시계 | `apps/web/src/shared/api/realtime/{socket-client,clock,backoff}.ts` |
| 클라이언트 이벤트 기록 | `apps/web/src/shared/lib/telemetry/` (`recordClientEvent`) |
| 연결 상태 store | `apps/web/src/entities/connection/` (`useConnectionStore`) |
| 클라이언트 테스트 | `pnpm --filter @loft/web test` |
| 라이브 e2e(두 브라우저, 이동·말풍선·이모지·엘리베이터·4409) | 루트 `corepack pnpm e2e:live` (`apps/web/e2e/live/world.spec.ts`) |
| 라이브 음성 e2e(진짜 LiveKit: 거리·차단·층·마이크, 먼 사람 0 바이트) | 루트 `corepack pnpm e2e:live e2e/live/voice.spec.ts` (`apps/web/e2e/live/voice.spec.ts`) |
| 라이브 음성 e2e 월드 소켓만 끊김(KI-024: 발화자 닫힘 ①·반쯤 열림 → Pong 감시·듣는 사람 V2b, 새 집합으로만 다시 열림) | 루트 `corepack pnpm e2e:live voice-world-drop.spec.ts` (`apps/web/e2e/live/voice-world-drop.spec.ts`, 헬퍼 `voice-page.ts`) |
| 음성 부하 스모크(LiveKit CPU, `lk load-test`) | 루트 `corepack pnpm voice:smoke` (`infra/scripts/voice-smoke.sh`, `docs/load-smoke.md` "음성") |
| 부하 스모크(가짜 클라이언트 50개, 틱 시간·PositionsBatch 지연) | 루트 `corepack pnpm load:smoke` (`apps/web/e2e/load/world-load.smoke.ts`, 방법·최근 수치 `docs/load-smoke.md`) |
| 작업실 부하 스모크(작업실 4개 × 8 + 복도 10명, 범위 밖 프레임) | 루트 `corepack pnpm load:smoke:studios` (`apps/web/e2e/load/studio-load.smoke.ts`) |
| 라이브 e2e 작업실(분양·와이어 장벽·잠금·정원·새 층·반납) | 루트 `corepack pnpm e2e:live` (`apps/web/e2e/live/studio.spec.ts`) |
| 라이브 e2e 재생(두 브라우저 ≤ 150ms, 늦게 들어옴, 드리프트, 건너뛰기, 다시 들어옴, 회수 / 1층 홀·2층 조용함·소리 켜기) | 루트 `corepack pnpm e2e:live e2e/live/playback.spec.ts e2e/live/playback-hall.spec.ts` (테스트 훅 `window.__loftPlayback`, 개발 빌드만) |
| 재생 부하 스모크(작업실 4개 × 8 + 홀 10명, 짧은 곡 3분: 곡 넘어감 지각·범위 밖 상태·합의) | 루트 `corepack pnpm load:smoke:playback` (`apps/web/e2e/load/playback-load.smoke.ts`) |
| 서버 재생 IT | `cd apps/server && ./gradlew :runnable:server:integrationTest --tests '*PlaybackRealtime*'` |

## 참고 문서

- `docs/adr/0002-single-instance-in-memory-authority.md` — 단일 인스턴스, 메모리 권위, 월드 단위 분할
- `docs/adr/0003-no-outbox-in-v1.md` — 아웃박스 미도입 이유와 재검토 조건
- `docs/adr/0004-protobuf-websocket-protocol.md` — 프로토콜 규칙, `seq = 0` 직접 응답
- `docs/adr/0013-studio-as-room-of-world-actor.md` — 작업실 = 월드 액터의 방, 목록 사본, 잠금 확인
- `docs/adr/0010-world-actor-and-ticks.md` — 월드 액터, 20Hz 틱, 층 seq·스냅샷, 이동 예산, 유예·정원·속도 제한, 송신 큐, 4409
- `docs/adr/0014-voice-hearing-set-and-publisher-permissions.md` — 듣기 집합(대칭, 반경, 5Hz), 발행자 쪽 구독 권한, fail closed, M6 제약
- `docs/adr/0015-playback-timeline-in-playback-bc.md` — 재생 타임라인은 playback BC 의 메모리, 청중 사본·점유 알림, `PlaybackState` 전달 규칙
- `docs/load-smoke.md` — 부하 스모크 실행법과 수치
- `docs/CONTEXT_MAP.md` — BC 관계(`world`, `studio`, `playback`, `voice`)
- `docs/KNOWN_ISSUES.md`

## M6 perform (ADR-0017)

- world 가 무대/부스/복귀/토크백을 소유하고 playback 이 곡 수명주기/D boost 를 소유한다. 친구 공연 알림의 `PerformStarted`/`PerformEnded` 는 playback 호출이 아니라 world 무대의 `StageChange`(받아들인 begin, 모든 무대 제거)에서 `api.realtime.PerformStageEvents` 가 자기 스레드로 낸다(M22 FWS, ADR-0031). PLAYING 커밋 직후 시작 여유 1.5초 안에 PerformStage.begin 을 큐에 넣는다(R21). 액터에서 playback/DB/I/O 호출 금지.
- `perform.proto` 의 클라이언트 120–122 = hold / talkback enabled / margin, 서버 120 = PerformState(방 범위, seq0, 단조 version), 121 = StageMove(이동 당사자 직접, 예측/경로 초기화). 방 기준 상태 바로 뒤에는 빈 무대라도 새 PerformState 를 보낸다.
- VoiceAudibleSet 필드 7 `allowed_listener_ids` 는 내 트랙을 들을 수 있는 사람이다. audible 필드 2 는 내가 듣는 사람이다. perform 의 비대칭 집합을 별도로 적용하고 빈 필드7을 필드2로 대체하지 않는다. 차단이 무대보다 우선이다.
- Opus padding 끝 `0x53` + uint32 big-endian 48kHz 곡 위치. code0/1/2/3 프레임을 보존하며 stamp/read 한다. 비영 padding 은 RFC6716 인코더 MUST 위반(KI-040), E2EE 불가, 도장 없음은 링에서 제외한다.
- 반주/링은 동일 SongAnchor. 공연자 D=0 에서 캡처 위치−보정값으로 stamp 하고 청중은 실제 곡 D 로 놓는다. 늦은 PCM 은 버리고 곡 중간 D/반주를 옮기지 않는다. 기준점 이동은 링과 반주가 함께 따른다.
- R20: 청중 누적 margin 을 5초마다, late/p01<120 에 조기 보고(같은 reporter ≥4초); 곡 끝 보고 없음. D boost 는 다음 곡 경계에서만, configured D 는 바닥, effective≤1500. healthy(late0,p01≥250)는 −50, IDLE 은 reset.
- 실제 두/세 브라우저+늦은 입장 최종 믹스 수치는 S1 보고서 M6 측정으로 관리한다. 합성 입력은 음향 보정을 제외하며 사용자 실기기 확인을 통과로 주장하지 않는다.

- R30: WebCodecs 입력 메타데이터는 제출 순서 FIFO + 출력 timestamp sanity check 로 대응한다. 네이티브 출력이 −1μs 반올림될 수 있어 exact timestamp Map 조회로 정상 PCM 을 누락하면 안 된다. 불일치는 카운트한 resync 로 관측하며 Opus 링과 mp3 정밀 플레이어 모두 같은 원칙이다.

## 네온

네온은 이벤트 일정과 독립적으로 playback 채널의 발행 상태에서 계산한다. 작업실의 perform 곡 재생은 `LIVE`, 일반 곡과 기본 재생목록 재생은 `LISTEN`, IDLE 및 닫힌 채널은 `OFF`다. 홀 채널에는 네온이 없다. `TimelineTest.anEmptiedChannelStopsAndTheCutItemCountsAsPlayed`가 빈 작업실의 재생 중단을 검증한다.

`playback-app.StudioSignFeed`는 커밋된 상태를 받아 `playback-infra.world.WorldStudioSigns`의 전용 단일 스레드 실행기에 넣기만 한다. `StudioSignDebouncer`는 주입한 Clock/PlaybackScheduler로 작업실마다 2초 동안 유지된 마지막 값만, 직전 발행 값과 다를 때 발행한다. world 호출과 디바운스는 채널 잠금 아래에서 실행하지 않는다. 기존 `playback → world` 간선으로 world-app `StudioSigns.set(studioId, sign)`를 호출하며 `api.realtime.WorldRuntime`은 `SetStudioSign` 액터 명령만 큐에 넣는다.

액터는 작업실별 표시를 보관하고 문이 있는 층에 `StudioNeonChanged`(ServerMessage 240)를 순번 있는 방송(seq ≥ 1)으로 보낸다. 공개 작업실 두 곳은 홀 층(1층), 분양 작업실은 그 작업실 층을 사용한다. 층 스냅샷 `Snapshot.neons`(7)는 해당 층의 켜진 표시만 담으며 방 스냅샷에는 비운다. 디렉터리에서 작업실이 사라지면 켜진 표시의 OFF를 방송하고 상태를 삭제한다. 부팅 시에는 모두 OFF다.

`neon.proto`: `NeonSign` = OFF(0), LISTEN(1), LIVE(2); 3은 향후 JAM용 주석만 둔다. `StudioNeon { studio_id=1; sign=2; }`, `StudioNeonChanged { neon=1; }`. `loft.features.studio-neon`/`LOFT_FEATURES_STUDIO_NEON` 기본 false이며 dev/e2e/IT에서는 true다. 꺼져 있으면 발행기는 동작하지 않고 방송은 없으며 스냅샷 네온도 비어 있다. M23 LAUNCH 이후 운영 compose 기본값은 true이며 서버 false는 독립 네온 kill switch다(운영 절차: `loft-infra`).

## M23 easel notice hints

`StudioAnnouncementsChanged` (ServerMessage 242, `gathering.proto`) is a studio-specific REST invalidation hint sent world-wide with seq 0 and no scope after commit, through `WorldOutbound.toAll`. It carries no actor state, does not advance floor/room seq, and adds no snapshot data. Only `studio-events` enables this new hint. Existing in-room announcement revisions remain unchanged. R34: collect committed ids in a synchronized set and flush **at most one world-wide batch per second**, regardless of edits/studio count (injected Clock, manual flush for deterministic tests). `repeated studio_ids = 2` carries every dirty studio; field 1 `studio_id` remains readable for compatibility, but new senders populate only field 2. Snapshot/clear the dirty set and reserve the send time before enqueueing so changes during delivery survive for the next window. The app easel binding deduplicates both fields and refreshes each affected studio's query on a hint and all easel queries on socket open; scheduled notice boundaries still use `serverNow`/`nextChangeAt`.

## M23 StudioEvent hints and visit (ADR-0034 wire names retained)

`GatheringsChanged { revision = 1 }`(ServerMessage **241**, `gathering.proto`)는 커밋 후 모든 연결에 보내는 범위 없는 **seq 0** REST 무효화 힌트다. R10: 변경을 전역 초당 최대 1회로 합치며 층·방 순번을 늘리거나 snapshot 상태를 추가하지 않는다. 웹은 힌트·socket open/reopen에서 gathering 쿼리를 다시 읽고, 시간 전이는 `serverNow`/`nextChangeAt`으로 처리한다. R34의 **242** 공지 힌트도 seq 0이며 여러 작업실 id를 한 배치에 담는다. **240** `StudioNeonChanged`만 위 네온 절의 층 순번 방송이다.

`VisitGatheringStudio { gathering_id = 1 }`(ClientMessage **240**)는 LIVE/STUDIO를 확인한 뒤 기존 원격 작업실 방문 경로와 입장 검사를 쓴다. 예정·알 수 없는 이벤트는 GTH-016이다(홀 이벤트는 제거했다). events가 꺼지면 gathering REST는 404, 힌트는 없고 방문 명령은 기존 unknown-command 경로다. 상세 계약은 `docs/adr/0032-studio-gatherings.md`와 소유권·고정 wire 이름 예외 `docs/adr/0034-studio-absorbs-gathering.md`.
