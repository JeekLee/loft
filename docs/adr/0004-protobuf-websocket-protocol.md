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

**순번(`seq`)**
- **직접 응답**(`Pong`, `Error` 처럼 특정 요청에 대한 답)은 `seq = 0` 이다. 순번 검사 대상이 아니다.
- **브로드캐스트 이벤트**는 범위(월드 또는 작업실)별 단조 증가 `seq ≥ 1` 을 가진다.
- 클라이언트는 빈 번호나 역전을 발견하면 스냅샷을 다시 받는다. 재연결도 이벤트 재생이 아니라 스냅샷 재수화로 처리한다.
- 상태 전이는 **하나의 이벤트**로 보낸다(예: `StudioRevoked(studioId, prevOwner, reason)` 하나). 클라이언트가 중간 상태를 보지 않게 한다. `[pfplay-platform: EXIT + 등급 변경 분리 문제]`

**범위**
- 모든 이벤트는 대상 `worldId`/`studioId` 를 담는다. 클라이언트는 현재 범위와 다르면 버린다.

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
