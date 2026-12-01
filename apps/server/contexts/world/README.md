# world — 공간과 실시간 상태

건물 안의 공간 상태를 서버에서 결정합니다. 모든 참가자가 같은 상태를 보도록 world actor가 다음을 처리합니다.

- 홀 이동, 의자 착석, 작업실 입장
- 층·방 소속과 무대
- 음성을 들을 수 있는 대상(가까이 있거나 같은 방에 있는 사람)

![가상 사용자들과 말풍선으로 인사하는 홀](../../../../docs/assets/readme/hall.webp)

## 도메인 모델

주요 클래스: [Presence](world-domain/src/main/java/com/jeeklee/loft/world/domain/model/presence/Presence.java) · [Profile](world-domain/src/main/java/com/jeeklee/loft/world/domain/model/presence/Profile.java) · [WorldPoint](world-domain/src/main/java/com/jeeklee/loft/world/domain/model/common/WorldPoint.java) · [FloorMap](world-domain/src/main/java/com/jeeklee/loft/world/domain/model/floor/FloorMap.java) · [Stage](world-domain/src/main/java/com/jeeklee/loft/world/domain/model/stage/Stage.java).

다이어그램의 연결선은 포함 관계와 ID 참조이며 DB FK가 아닙니다.

```mermaid
classDiagram
    Presence *-- Profile
    Presence *-- WorldPoint
    FloorMap --> WorldPoint : 이동 검증
    Stage --> Presence : performer
    class Presence {
        ParticipantId userId
        Profile profile
        WorldPoint position
    }
    class WorldPoint {
        int x
        int y
    }
    class Stage {
        ParticipantId performer
    }
```

불변식:

- 위치는 발 좌표. 충돌 사각형·이동 예산·지도 경계는 서버가 검증
- 좌석 점유와 층·방 소속은 actor 상태가 기준
- 말풍선·이모지는 snapshot에 넣지 않음

## 진입점

REST endpoint는 없습니다. `/ws`로 들어오는 protobuf 명령과, 다른 context가 호출하는 `world-api`의 internal API가 진입점입니다.

## WebSocket 메시지

protobuf 인코딩은 world-infra의 outbound adapter에서 합니다.

| 방향 | 메시지 | 설명 |
|---|---|---|
| 수신 | `JoinWorld` | 공간 입장·재연결 기준점 요청 |
| 수신 | `Move` | 이동 목표 전달·서버 충돌/속도 검사 |
| 수신 | `UseElevator / ListFloors` | 층 이동 / 층 목록 요청 |
| 수신 | `SendChat / SendEmote` | 말풍선 / 이모지 방송 요청 |
| 수신 | `Sit / Stand / SetAway` | 좌석 / 일어서기 / 자리 비움 |
| 수신 | `RequestSnapshot` | 빠진 변경을 전체 상태로 복구 |
| 수신 | `EnterStudio / LeaveStudio / KickFromStudio` | 작업실 입장 / 퇴장 / 추방 |
| 수신 | `VisitOwnStudio / VisitFriendStudio / VisitGatheringStudio` | 내 방 / 친구 / 모임 목적지 방문 |
| 수신 | `TalkbackHold / SetTalkbackEnabled` | 무대 talkback 입력 |
| 송신 | `Snapshot / PositionsBatch` | 전체 공간 기준점 / 20 Hz 위치 묶음 |
| 송신 | `PresenceJoined / PresenceLeft / PresenceUpdated` | 참가자 입장 / 퇴장 / 프로필 변경 |
| 송신 | `FloorChanged / FloorList / FloorsChanged` | 층 이동·목록·목록 갱신 |
| 송신 | `ChatBubble / Emote / SitState` | 말풍선·이모지·좌석 상태 |
| 송신 | `PositionCorrection` | 서버가 보정한 위치 |
| 송신 | `StudioEntered / StudioExited / StudioUpdated` | 작업실 입장·퇴장·정보 |
| 송신 | `StudioSlotUpdated / StudioRedesigned` | 문 슬롯 / 지도 재배치 |
| 송신 | `KickResult / VoiceAudibleSet` | 추방 결과 / 들을 수 있는 대상 전체 |
| 송신 | `PerformState / StageMove / StudioNeonChanged` | 무대 상태 / 공연자 이동 / 문 네온 |

메시지 정의는 [protocol](../../../../packages/protocol/README.md), transport는 [support/realtime](../../shared/support/realtime/README.md)에 있습니다.

## 이벤트

다른 context와 주고받는 integration event입니다. 전달 방식은 세 가지입니다.

- sync in-process: 같은 프로세스에서 consumer를 직접 호출. 재시작 후 재전달 없음
- best effort: 메모리 queue
- outbox: DB에 저장하고 실패 시 재시도

| 발행 이벤트 | 시점 | 전달 | consumer ID |
|---|---|---|---|
| `world.baseline-queued` | 공간 snapshot을 송신 큐에 넣은 뒤 | sync in-process | `playback.baseline-queued` |
| `world.space-occupancy-changed` | 공간 점유 변경 | sync in-process | `playback.space-occupancy-changed` |
| `world.stage-began` | actor가 무대 시작을 수락 | best effort | `social.stage-began`, `notification.stage-began` |
| `world.stage-ended` | actor가 무대 종료를 수락 | best effort | `social.stage-ended`, `notification.stage-ended` |

| 구독 이벤트 | 전달 | consumer |
|---|---|---|
| `social.user-blocked` | sync in-process | [world.user-blocked](world-api/src/main/java/com/jeeklee/loft/world/api/event/WorldBlockEvents.java) |
| `social.user-unblocked` | sync in-process | [world.user-unblocked](world-api/src/main/java/com/jeeklee/loft/world/api/event/WorldBlockEvents.java) |
| `identity.nickname-changed` | sync in-process | [world.nickname-changed](world-api/src/main/java/com/jeeklee/loft/world/api/event/WorldIdentityEvents.java) |
| `identity.avatar-changed` | sync in-process | [world.avatar-changed](world-api/src/main/java/com/jeeklee/loft/world/api/event/WorldIdentityEvents.java) |
| `identity.user-deleted` | sync in-process | [world.user-deleted](world-api/src/main/java/com/jeeklee/loft/world/api/event/WorldIdentityEvents.java) |
| `studio.directory-changed` | sync in-process | [world.directory-changed](world-api/src/main/java/com/jeeklee/loft/world/api/event/WorldDirectoryEvents.java) |
| `studio.directory-closed` | sync in-process | [world.directory-closed](world-api/src/main/java/com/jeeklee/loft/world/api/event/WorldDirectoryEvents.java) |
| `studio.floor-added` | sync in-process | [world.floor-added](world-api/src/main/java/com/jeeklee/loft/world/api/event/WorldDirectoryEvents.java) |

전달 보장과 계약 검증은 [support/event](../../shared/support/event/README.md)와 [ADR-0051](../../../../docs/adr/0051-name-based-integration-events.md)에 정리했습니다.

## 설계

### World actor

건물 하나의 위치·좌석·듣기 집합은 actor 하나가 명령을 하나씩 처리하며 바꿉니다. race가 줄고 테스트에서 clock을 주입하기 쉽지만, 한 건물의 authority가 한 프로세스의 메모리에 묶입니다. DB·네트워크 조회는 actor 밖의 app/infra에서 미리 준비합니다. ([ADR-0010](../../../../docs/adr/0010-world-actor-and-ticks.md))

### Snapshot과 sequence

층·방마다 sequence를 붙여 클라이언트가 빠진 변경을 감지합니다. 재접속했거나 뒤처진 연결에는 전체 snapshot을 보내므로 개별 움직임을 모두 저장할 필요가 없습니다. ([ADR-0004](../../../../docs/adr/0004-protobuf-websocket-protocol.md))

### 무대와 playback 분리

performer의 위치·talkback·듣기 방향은 world가, 곡 시작·종료는 playback이 소유합니다. 연동할 때는 world의 공개 API로 actor에 명령을 넣습니다. ([ADR-0017](../../../../docs/adr/0017-perform-decode-and-stage-ownership.md))

## 모듈 구조

| 모듈 | 역할 |
|---|---|
| [world-api](world-api) | Controller·WebSocket handler·event listener, primitive 타입의 internal API. 자기 app을 호출 |
| [world-app](world-app) | Use case, transaction, inbound/outbound port |
| [world-domain](world-domain) | Domain model과 불변식 |
| [world-infra](world-infra) | Persistence, 외부 서비스, 다른 BC 호출을 맡는 outbound adapter |

모듈 간 의존 규칙은 [Context Map](../../../../docs/CONTEXT_MAP.md)을 따릅니다.

## 주요 클래스

1. [WorldGateway](world-api/src/main/java/com/jeeklee/loft/world/api/realtime/WorldGateway.java)
2. [WorldSessionService](world-app/src/main/java/com/jeeklee/loft/world/application/service/WorldSessionService.java)
3. [WorldActor](world-app/src/main/java/com/jeeklee/loft/world/application/actor/WorldActor.java)
4. [WorldOutbound](world-infra/src/main/java/com/jeeklee/loft/world/infrastructure/external/realtime/WorldOutbound.java)
5. [TiledMapReader](world-infra/src/main/java/com/jeeklee/loft/world/infrastructure/external/map/TiledMapReader.java)

빌드와 테스트 명령은 [Server README](../../README.md)에 있습니다.
