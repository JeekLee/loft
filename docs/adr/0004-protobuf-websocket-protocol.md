# ADR-0004: WebSocket + Protobuf 실시간 프로토콜

- Status: Accepted (2026-11-04)
- 근거: 설계 문서 §10.3, §14.4

## Context

서버는 위치(초당 10~20회 변경분), 작업실 상태, 큐, 재생 타임라인, 잠금, perform 상태를 클라이언트에 실시간으로 보낸다. 백엔드(Java)와 프론트엔드(TypeScript)가 같은 메시지 정의를 써야 한다.

- pfplay 에서는 enum 과 타입을 손으로 복제해 양쪽이 어긋났다. `[pfplay-web TD-006]`
- 이벤트에 순번이 없어 순서 역전과 유실을 클라이언트가 알 수 없었다. `[pfplay-web·platform: seq 없음, 순서 역전]`
- 범위 밖 이벤트(이전 작업실의 이벤트 등)가 현재 화면에 섞였다. `[pfplay-web]`

## Decision

**전송**
- Spring 의 일반 WebSocket(STOMP 없음). 경로 `/ws`, **바이너리 프레임**.
- 메시지는 `packages/protocol` 의 Protobuf 가 유일한 출처다. Java 와 TS 코드는 거기서 생성한다. enum 이나 타입을 손으로 복제하지 않는다.
- 봉투는 방향마다 하나: 클라이언트→서버 `loft.v1.ClientMessage`, 서버→클라이언트 `loft.v1.ServerMessage`. 종류는 `oneof` 로 나눈다.
- 하위 호환을 깨는 변경 금지: 필드 번호 재사용 금지, 지운 필드는 `reserved`.

**인증과 종료 코드** (M1 U5 에서 추가)
- 핸드셰이크에서 인증한다. 로그인·온보딩을 마친 세션만 업그레이드하고, 아니면 업그레이드 전에 HTTP `401 COM-401`/`403 IDN-004` 다. 열린 소켓에는 `UserId` 가 묶인다.
- 로그인이 사라지면(그 HTTP 세션의 로그아웃, 계정 탈퇴) 서버가 소켓을 종료 코드 **4401** (`unauthenticated`, HTTP 401 에 대응하는 응용 범위 4000–4999 코드)으로 닫는다. 탈퇴는 그 사용자의 모든 소켓(모든 탭·기기), 로그아웃은 그 세션으로 연 소켓만. 서버는 소켓을 등록한 뒤 계정과 HTTP 세션을 다시 확인해서, 핸드셰이크와 등록 사이에 사라진 로그인도 4401 로 닫는다. 로그아웃 쪽 닫기는 HTTP 세션을 지운 **뒤에** 한다(그 전에 닫으면 같은 쿠키로 들어온 핸드셰이크가 재확인을 통과해 살아남는다).
- 클라이언트는 4401 을 받으면 재연결하지 않고 세션을 다시 확인한다(`GET /api/me`). 세션이 아직 유효하면 보통 재연결 백오프를 거쳐 다시 연결한다. 열리기 전에 닫힌 경우(브라우저는 핸드셰이크의 HTTP 상태를 숨긴다)는 재연결 백오프를 이어 가면서 세션을 다시 확인한다.
- 느린 소켓(M2 W3, `RealtimeConnections`): 쓰기 하나가 `loft.realtime.send-time-limit`(기본 5초)보다 오래 걸리거나 그 뒤에 `send-buffer-size-limit`(기본 512KB)보다 많이 쌓이면 서버가 종료 코드 **4500** (`SESSION_NOT_RELIABLE`, Spring 이 정한 응용 범위 코드)으로 닫는다. 그 소켓에는 그 뒤 아무것도 보내지 않는다. 클라이언트는 4401 이 아닌 다른 종료처럼 보통 재연결 백오프로 다시 연결하고 스냅샷으로 재수화한다(놓친 이벤트를 재생하지 않는다).
- 주의: 이미 한도를 넘은 소켓은 Spring 데코레이터가 어떤 종료 코드든 4500 으로 바꿔 닫는다. 그래서 느린 소켓을 로그아웃·탈퇴·세션 점검이 닫으면 4401 대신 4500 이 간다. 클라이언트는 재연결하고, 핸드셰이크가 401 이 되어 viewer 재확인으로 `/login` 에 간다. 결과는 같고 한 번 돌아갈 뿐이다.
- 탭 교체(M2 W5, `WorldGateway`): 소켓 하나 = 월드의 사람 하나. 같은 계정이 다른 소켓에서 `JoinWorld` 하면 서버가 이전 소켓을 종료 코드 **4409** (`replaced`, HTTP 409 에 대응)로 닫고, 액터의 `Join` 이 그 사람을 새 연결로 한 번에 옮긴다(유예 없음, 다른 사람에게 PresenceLeft/Joined 없음). 클라이언트는 4409 를 받으면 **재연결하지 않는다**(`onRejected("replaced")`): 다시 붙으면 다른 탭을 4409 로 밀어내서 두 탭이 서로를 끝없이 닫는다. 안내 문구는 웹(W8)이 붙인다.
  - 교체는 소켓이 열릴 때가 아니라 `JoinWorld` 때 일어난다(Ruling R33): 소켓은 월드에 들어간 뒤에야 사람을 가진다. 그래서 들어가지 않은 탭(핑만 하는 소켓, M1 의 여러 소켓)은 아무도 밀어내지 않고, 정원 초과(`WLD-001`)로 거절된 탭은 "그 사용자의 탭"이 아니므로 다음 탭이 들어올 때 4409 로 닫히지 않는다.
- 느린 월드 소켓(M2 W5, `WorldOutbound`): 월드 메시지는 소켓마다 큐에 쌓이고 I/O 스레드가 비운다. 큐가 `loft.world.resync-depth`(기본 200)를 넘으면 그 소켓의 층 이벤트를 버리고, 큐가 비면 새 Snapshot 을 보낸다(닫지 않는다, 클라이언트는 Snapshot 을 기준점으로 다시 맞춘다). 스냅샷을 기다리는 동안 `WLD-002`(그 연결이 입장하지 않음)가 오면 기다림을 끝내고, 요청이 사라졌으면 층 이벤트를 `resync-depth` 만큼 더 버린 뒤 다시 요청한다. 그래도 직접 응답이 `loft.world.close-depth`(기본 1000)를 넘으면 4500 으로 닫는다. `RequestSnapshot`·`ListFloors` 는 소켓마다 초당 2회, `JoinWorld` 는 초당 1회(프로필 DB 읽기 전에 검사), 넘으면 직접 `WLD-004`.
- 들어오는 프레임 예산(M2 최종 리뷰 I1, Ruling R34, `WorldGateway.admit`/`InboundBudget`): 소켓마다 모든 프레임(Ping·깨진 프레임 포함)이 디코딩 전에 토큰 하나를 쓴다. 토큰 버킷 `loft.realtime.inbound-frames-per-second`(기본 60, 20Hz 이동 + 나머지 여유) / `inbound-burst`(기본 30). 토큰이 없으면 프레임을 버리고 직접 `WLD-004` 를 **초당 한 번만** 보낸다. 조용한 1초 없이 `inbound-abuse-close-after`(기본 3초) 동안 계속 넘으면 종료 코드 **1008** 로 닫는다.
- 입장하지 않은 소켓(입장 전, 정원 초과로 거절됨, 다른 탭에 교체됨)의 `JoinWorld`·`Ping` 이 아닌 명령은 게이트웨이가 직접 `WLD-002` 로 답하고 액터에 넘기지 않는다. 80 코드 포인트를 넘는 `SendChat` 도 게이트웨이가 직접 `WLD-003`.
- 액터 메일박스는 클라이언트 명령에 대해 `loft.world.mailbox-capacity`(기본 10 000)로 묶인다(`WorldRuntime.offer`). 그만큼 쌓여 있으면 그 명령을 버리고 보낸 소켓을 종료 코드 **1013** 으로 닫는다. 액터 자신의 틱·주기 점검(그리고 어댑터의 끊김·퇴장·프로필 갱신·재동기 요청)은 이 한도를 거치지 않으므로 버려지지 않는다.

| 종료 코드 | 뜻 | 서버 | 클라이언트 |
|---|---|---|---|
| 4000 `leaving` | 의도적인 페이지 이탈 (`pagehide`, `persisted=false`), 10초 조용한 leave 유예 후 `PresenceLeft(DISCONNECTED)` (M9 R36) | `RealtimeConnections.LEAVING`, `@loft/protocol`의 `LEAVING_CLOSE_CODE` | 재연결하지 않음; bfcache와 숨김은 이 코드를 보내지 않음 |
| 4401 `unauthenticated` | 로그인이 사라짐(로그아웃, 탈퇴, 세션 만료), 즉시 퇴장 | `RealtimeConnections.UNAUTHENTICATED` | 재연결하지 않고 viewer 재확인, 아직 유효하면 백오프로 재개 |
| 4409 `replaced` | 같은 계정의 다른 소켓이 월드에 들어옴 | `RealtimeConnections.REPLACED` | 재연결하지 않음(`REPLACED_CLOSE_CODE`) |
| 4500 `SESSION_NOT_RELIABLE` | 소켓이 너무 느림 | `RealtimeSendOverflow.CLOSE`, `WorldOutbound` | 백오프로 재연결, 스냅샷으로 재수화 |
| 1008 `POLICY_VIOLATION` | 프레임 예산을 3초 넘게 계속 넘음(R34) | `RealtimeConnections.FLOODING` | 백오프로 재연결. 그 뒤 60초 동안은 Pong 이 시도 횟수를 0 으로 돌리지 않음(`POLICY_BACKOFF_HOLD_MS`): 다시 넘치는 클라이언트가 3초마다 붙지 않고 30초 상한까지 물러난다 |
| 1013 `SERVICE_OVERLOAD` | 월드 메일박스가 가득 차 명령을 받지 못함(R34) | `RealtimeConnections.OVERLOADED` | 1008 과 같다 |

**순번(`seq`)**
- **직접 응답**(`Pong`, `Error` 처럼 특정 요청에 대한 답)은 `seq = 0` 이다. 순번 검사 대상이 아니다.
- **브로드캐스트 이벤트**는 범위(월드 또는 작업실)별 단조 증가 `seq ≥ 1` 을 가진다.
- 클라이언트는 빈 번호나 역전을 발견하면 스냅샷을 다시 받는다. 재연결도 이벤트 재생이 아니라 스냅샷 재수화로 처리한다.
- 스냅샷(M2 W1 에서 추가)은 직접 응답(`seq = 0`)이지만 본문 `Snapshot.seq` 에 찍은 순간의 범위 순번을 담는다. 클라이언트는 그 범위에서 `seq > Snapshot.seq` 인 이벤트만 적용한다. 층 이동(`FloorChanged`)은 새 층 스냅샷을 품은 직접 응답 하나다.
- 음성 가청 집합(M3 V1 에서 추가, `voice.proto` 의 `VoiceAudibleSet`, `ServerMessage` 40번)은 요청에 대한 답이 아니지만 **듣는 사람 한 명에게 가는 직접 메시지**라 `seq = 0` 이다. 매번 전체 집합을 담고, 월드 전체에서 단조 증가하는 `version`(서버 메모리, 재시작하면 처음부터지만 그때 모든 소켓이 닫힌다)을 단다. 클라이언트는 새 연결·`JoinWorld`·층 이동마다 마지막 적용 번호를 0 으로 되돌리고, 그보다 큰 것만 적용한다. 그래서 층 순번에 끼지 않고, 유실·역전이 재동기화를 부르지 않는다.
- `oneof` 번호 구역: M2 까지 10–22, M3 음성 40–59, M4 60–89, M5 90–119(병렬 규칙 1).
- 상태 전이는 **하나의 이벤트**로 보낸다(예: `StudioRevoked(studioId, prevOwner, reason)` 하나). 클라이언트가 중간 상태를 보지 않게 한다. `[pfplay-platform: EXIT + 등급 변경 분리 문제]`

**범위**
- 모든 이벤트는 대상 `worldId`/`studioId` 를 담는다. 클라이언트는 현재 범위와 다르면 버린다.
- 층 범위(M2 W1 에서 추가): `Scope.floor_id`. 층 이벤트(위치 배치, 출입, 갱신, 말풍선, 이모지, 앉기)는 `worldId` + `floorId` 를 담고 순번은 **층별**로 센다.

**시계와 재생**
- 재생 이벤트는 `playbackId`, `startedAt`, `serverNow` 를 담는다. 클라이언트는 핑 왕복으로 시계 오프셋을 추정한다. `[pfplay-web: 클라이언트 시계 무보정, #403]`
- 다시 로드하는 트리거는 영상 ID 가 아니라 `playbackId` 다. `[pfplay-web #384]`

**잘못된 입력**
- 서버가 깨진 바이너리 프레임이나 텍스트 프레임을 받으면 연결을 끊지 않고 `Error{code="COM-400"}` 를 `seq = 0` 으로 응답한다.
- 클라이언트가 디코딩할 수 없거나 알 수 없는 `ServerMessage` 를 받으면 앱이 죽지 않고 `recordClientEvent("message_decode_failed")` 후 무시한다.

## Consequences

- 메시지 정의를 바꾸면 양쪽 코드가 함께 재생성된다. 타입 불일치는 컴파일 단계에서 드러난다.
- 바이너리 프레임이라 브라우저 개발자 도구에서 바로 읽기 어렵다. 클라이언트 이벤트 기록과 디코딩 도구로 보완한다.
- `seq = 0` 규칙 덕분에 클라이언트는 직접 응답을 순번 검사에서 빼고, 브로드캐스트만 검사하면 된다.
- 하위 호환 규칙 때문에 필드를 지울 때도 번호는 영구히 예약된다.
