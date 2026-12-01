# world — 공간과 실시간 상태

사용자는 홀을 걷고, 의자에 앉고, 문을 열어 작업실로 들어갑니다. 이 context는 모든 참가자에게 같은 위치·좌석·무대를 보여 주고, 가까이 있거나 같은 방에 있는 사람의 음성을 들을 수 있도록 공간 상태를 결정합니다.

![가상 사용자들과 말풍선으로 인사하는 홀](../../../../docs/assets/readme/hall.webp)

## 도메인 모델

주요 모델: [Presence](world-domain/src/main/java/com/jeeklee/loft/world/domain/model/presence/Presence.java) · [Profile](world-domain/src/main/java/com/jeeklee/loft/world/domain/model/presence/Profile.java) · [WorldPoint](world-domain/src/main/java/com/jeeklee/loft/world/domain/model/common/WorldPoint.java) · [FloorMap](world-domain/src/main/java/com/jeeklee/loft/world/domain/model/floor/FloorMap.java) · [Stage](world-domain/src/main/java/com/jeeklee/loft/world/domain/model/stage/Stage.java). 아래 연결은 모델의 포함·ID 참조 관계이며 DB 외래 키를 뜻하지 않습니다.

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

주요 불변식: 위치는 발 좌표이며 충돌 사각형·이동 예산·지도 경계를 서버에서 검증합니다. 좌석 점유와 층·방 소속은 actor의 상태가 기준입니다. 말풍선·이모지는 snapshot에 저장하지 않습니다.

## HTTP 계약

[OpenAPI](../../runnable/server/openapi/loft-api.json)의 공개 operation 요약입니다. 파라미터·응답·오류는 해당 계약과 `world-api`의 API interface에서 확인합니다. `/api/admin/**`는 관리자용입니다.

독립 REST endpoint가 없습니다. `/ws`의 protobuf 명령과 다른 BC에서 호출하는 내부 API가 진입점입니다.

소유권·입장 여부 등 추가 업무 권한은 각 operation에서 검사합니다. `user`는 ACCESS 인증 사용자, `TEMP`는 온보딩 중인 사용자입니다.

## 실시간 메시지

`JoinWorld`, `Move`, `UseElevator`, `SendChat`, `SendEmote`, `Sit`, `Stand`, `RequestSnapshot`, `ListFloors`, `SetAway`, 작업실 입장·퇴장·방문·추방, talkback 입력을 처리합니다. `Snapshot`, `PositionsBatch`, presence·좌석·층·작업실·무대 변경, `VoiceAudibleSet`, `StudioNeonChanged`, `StudioRedesigned`를 송신합니다. protobuf 인코딩은 world infra의 outbound adapter가 담당합니다.

| 방향 | protobuf 메시지 | 의미 |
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

wire 정의는 [protocol](../../../../packages/protocol/README.md), 공통 transport는 [support/realtime](../../shared/support/realtime/README.md)를 참조합니다.

## 이벤트

producer가 발행하는 cross-context 사실을 정리합니다. sync in-process는 같은 프로세스에서 직접 호출하며 재시작 후 재전달하지 않습니다. best effort는 메모리 queue를, outbox는 DB 저장과 재시도를 사용합니다.

| 이름 | 발행 시점 | 전달 | 소비자 ID |
|---|---|---|---|
| `world.baseline-queued` | 공간 snapshot을 송신 큐에 넣은 뒤 | sync in-process | `playback.baseline-queued` |
| `world.space-occupancy-changed` | 공간 점유 변경 | sync in-process | `playback.space-occupancy-changed` |
| `world.stage-began` | actor가 무대 시작을 수락 | best effort | `social.stage-began`, `notification.stage-began` |
| `world.stage-ended` | actor가 무대 종료를 수락 | best effort | `social.stage-ended`, `notification.stage-ended` |

| 소비하는 사실 | 전달 | 소비자 · 코드 |
|---|---|---|
| `social.user-blocked` | sync in-process | [world.user-blocked](world-api/src/main/java/com/jeeklee/loft/world/api/event/WorldBlockEvents.java) |
| `social.user-unblocked` | sync in-process | [world.user-unblocked](world-api/src/main/java/com/jeeklee/loft/world/api/event/WorldBlockEvents.java) |
| `identity.nickname-changed` | sync in-process | [world.nickname-changed](world-api/src/main/java/com/jeeklee/loft/world/api/event/WorldIdentityEvents.java) |
| `identity.avatar-changed` | sync in-process | [world.avatar-changed](world-api/src/main/java/com/jeeklee/loft/world/api/event/WorldIdentityEvents.java) |
| `identity.user-deleted` | sync in-process | [world.user-deleted](world-api/src/main/java/com/jeeklee/loft/world/api/event/WorldIdentityEvents.java) |
| `studio.directory-changed` | sync in-process | [world.directory-changed](world-api/src/main/java/com/jeeklee/loft/world/api/event/WorldDirectoryEvents.java) |
| `studio.directory-closed` | sync in-process | [world.directory-closed](world-api/src/main/java/com/jeeklee/loft/world/api/event/WorldDirectoryEvents.java) |
| `studio.floor-added` | sync in-process | [world.floor-added](world-api/src/main/java/com/jeeklee/loft/world/api/event/WorldDirectoryEvents.java) |

상세 보장과 계약 검증은 [support/event](../../shared/support/event/README.md) 및 [ADR-0051](../../../../docs/adr/0051-name-based-integration-events.md)을 참조하세요.

## 설계 포인트

### 한 건물의 단일 쓰기 순서

명령을 하나씩 처리하는 actor가 위치·좌석·듣기 집합을 함께 바꿉니다. race를 줄이고 테스트 시계를 주입하기 쉽지만 한 건물의 authority는 한 프로세스 메모리에 묶입니다. DB·네트워크 조회는 actor 밖의 app/infra가 준비합니다. ([ADR-0010](../../../../docs/adr/0010-world-actor-and-ticks.md))

### snapshot과 순서 번호

층·방마다 sequence를 매겨 클라이언트가 빠진 변경을 알아챌 수 있게 합니다. 다시 들어오거나 뒤처진 연결에는 전체 snapshot을 주므로 모든 개별 움직임을 영속화할 필요가 없습니다. ([ADR-0004](../../../../docs/adr/0004-protobuf-websocket-protocol.md))

### 무대와 곡의 분리

performer의 위치·talkback·듣기 방향은 world, 곡 시작·종료는 playback이 소유합니다. 연동은 world의 공개 API를 통해 actor 명령을 넣는 방식입니다. ([ADR-0017](../../../../docs/adr/0017-perform-decode-and-stage-ownership.md))

## 하위 모듈

| 모듈 | 책임 |
|---|---|
| [world-api](world-api) | HTTP·실시간·이벤트 입력, primitive 내부 API, 자기 app 호출 |
| [world-app](world-app) | 유스케이스·트랜잭션·입출력 포트 |
| [world-domain](world-domain) | 모델·불변식·도메인 규칙 |
| [world-infra](world-infra) | 저장·외부 서비스·다른 BC 호출·출력 adapter |

의존 규칙은 [Context Map](../../../../docs/CONTEXT_MAP.md)을 따릅니다.

## 코드 읽기 시작점

1. [WorldGateway](world-api/src/main/java/com/jeeklee/loft/world/api/realtime/WorldGateway.java)
2. [WorldSessionService](world-app/src/main/java/com/jeeklee/loft/world/application/service/WorldSessionService.java)
3. [WorldActor](world-app/src/main/java/com/jeeklee/loft/world/application/actor/WorldActor.java)
4. [WorldOutbound](world-infra/src/main/java/com/jeeklee/loft/world/infrastructure/external/realtime/WorldOutbound.java)
5. [TiledMapReader](world-infra/src/main/java/com/jeeklee/loft/world/infrastructure/external/map/TiledMapReader.java)

빌드·검증은 [Server README](../../README.md)을 참조하세요.
