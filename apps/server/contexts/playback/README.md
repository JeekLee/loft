# playback — 재생 큐와 타임라인

같은 공간의 사람들이 큐에 곡을 넣고 함께 듣는 기능입니다. playback이 결정하는 것:

- 현재 재생 중인 곡과 다음 곡
- 작업실 기본 playlist
- 부스 공연에 쓰는 곡의 시작·종료 시각

![작업실 공간과 함께 듣는 player·재생 큐](../../../../docs/assets/readme/studio.webp)

## 도메인 모델

주요 클래스: [PlaybackChannel](playback-domain/src/main/java/com/jeeklee/loft/playback/domain/model/channel/PlaybackChannel.java) · [Timeline](playback-domain/src/main/java/com/jeeklee/loft/playback/domain/model/channel/Timeline.java) · [QueueItem](playback-domain/src/main/java/com/jeeklee/loft/playback/domain/model/channel/QueueItem.java) · [NowPlaying](playback-domain/src/main/java/com/jeeklee/loft/playback/domain/model/channel/NowPlaying.java) · [ListenerDelay](playback-domain/src/main/java/com/jeeklee/loft/playback/domain/model/channel/ListenerDelay.java).

다이어그램의 연결선은 포함 관계와 ID 참조이며 DB FK가 아닙니다.

```mermaid
classDiagram
    PlaybackChannel --> Timeline : 채널 상태 전이
    PlaybackChannel o-- QueueItem
    Timeline --> NowPlaying
    Timeline --> ListenerDelay
    class PlaybackChannel {
        ChannelId id
        QueuePolicy queuePolicy
        List~QueueItem~ items
    }
    class Timeline {
        boolean occupied
        NowPlaying nowPlaying
        Cursor playlistCursor
    }
    class QueueItem {
        ItemSource source
        Lane lane
        boolean perform
    }
```

불변식:

- 대기 큐는 최대 50곡, 사용자당 최대 5곡
- 큐와 playlist는 lane으로 구분
- 비어 있던 공간에 사람이 들어오면 다음 곡 시작
- 다음 곡 시작 시각은 서버 시각과 lead time으로 계산

status enum이 아니라 `nowPlaying`·`occupied` 값으로 나타나는 재생 흐름입니다.

```mermaid
stateDiagram-v2
[*] --> Idle
Idle --> Playing : 공간 점유 + 다음 곡 있음
Playing --> Playing : 곡 종료 또는 skip + 다음 곡
Playing --> Idle : 공간 비움 또는 다음 곡 없음
```

## HTTP API

공개 operation 목록입니다. 파라미터·응답·오류 형식은 [OpenAPI](../../runnable/server/openapi/loft-api.json)와 `playback-api`의 API interface에 있습니다. `/api/admin/**`는 관리자 전용입니다.

| Method | Path | 설명 | 호출자 | operationId |
|---|---|---|---|---|
| `GET` | `/api/admin/hall-playlist` | 홀 playlist 조회 | admin | `getHallPlaylist` |
| `POST` | `/api/admin/hall-playlist` | 홀 playlist 추가 | admin | `addToHallPlaylist` |
| `PUT` | `/api/admin/hall-playlist/delay` | 홀 재생 지연 설정 | admin | `setHallDelay` |
| `GET` | `/api/admin/hall-playlist/soundcloud/resolve` | 홀 SoundCloud 링크 확인 | admin | `resolveHallSoundCloud` |
| `DELETE` | `/api/admin/hall-playlist/{itemId}` | 홀 playlist 제거 | admin | `removeFromHallPlaylist` |
| `PUT` | `/api/admin/hall-playlist/{itemId}/position` | 홀 playlist 순서·위치 변경 | admin | `moveInHallPlaylist` |
| `GET` | `/api/admin/studio-playlists` | 작업실 playlist 조회 | admin | `getAdminStudioPlaylists` |
| `GET` | `/api/playback/items/{itemId}/media` | 재생 음원 URL 조회 | user | `getItemMedia` |
| `GET` | `/api/studios/{studioId}/playback` | 작업실 재생 상태 조회 | user | `getStudioPlayback` |
| `PUT` | `/api/studios/{studioId}/playback/delay` | 작업실 재생 지연 설정 | user | `setStudioDelay` |
| `PUT` | `/api/studios/{studioId}/playback/queue-policy` | 작업실 큐 권한 설정 | user | `setStudioQueuePolicy` |
| `POST` | `/api/studios/{studioId}/playback/skip` | 현재 곡 건너뛰기 | user | `skipPlaying` |
| `GET` | `/api/studios/{studioId}/playlist` | 작업실 playlist 조회 | user | `getStudioPlaylist` |
| `POST` | `/api/studios/{studioId}/playlist` | 작업실 playlist 추가 | user | `addToStudioPlaylist` |
| `GET` | `/api/studios/{studioId}/playlist/soundcloud/resolve` | 작업실 playlist 링크 확인 | user | `resolveStudioPlaylistSoundCloud` |
| `DELETE` | `/api/studios/{studioId}/playlist/{itemId}` | 작업실 playlist 제거 | user | `removeFromStudioPlaylist` |
| `PUT` | `/api/studios/{studioId}/playlist/{itemId}/position` | 작업실 playlist 순서·위치 변경 | user | `moveInStudioPlaylist` |
| `POST` | `/api/studios/{studioId}/queue` | 작업실 큐 추가 | user | `addToQueue` |
| `GET` | `/api/studios/{studioId}/queue/soundcloud/resolve` | 작업실 큐 SoundCloud 링크 확인 | user | `resolveStudioSoundCloud` |
| `DELETE` | `/api/studios/{studioId}/queue/{itemId}` | 작업실 큐 제거 | user | `removeFromQueue` |
| `PUT` | `/api/studios/{studioId}/queue/{itemId}/position` | 작업실 큐 순서·위치 변경 | user | `moveInQueue` |

호출자의 `user`는 ACCESS token으로 인증된 사용자, `TEMP`는 온보딩 중인 사용자입니다. 소유권이나 입장 여부 같은 권한은 operation마다 따로 검사합니다.

## WebSocket 메시지

`RequestPlayback`, `PerformMarginReport`를 받고, version이 붙은 전체 `PlaybackState`를 보냅니다. stage·neon 변경은 world API로 요청합니다.

| 방향 | 메시지 | 설명 |
|---|---|---|
| 수신 | `RequestPlayback` | 현재 재생 상태 요청 |
| 수신 | `PerformMarginReport` | 청중의 수신 여유·지연 측정 전달 |
| 송신 | `PlaybackState` | version이 있는 전체 재생 상태 |

메시지 정의는 [protocol](../../../../packages/protocol/README.md), transport는 [support/realtime](../../shared/support/realtime/README.md)에 있습니다.

## 이벤트

다른 context와 주고받는 integration event입니다. 전달 방식은 세 가지입니다.

- sync in-process: 같은 프로세스에서 consumer를 직접 호출. 재시작 후 재전달 없음
- best effort: 메모리 queue
- outbox: DB에 저장하고 실패 시 재시도

발행하는 이벤트는 없습니다.

| 구독 이벤트 | 전달 | consumer |
|---|---|---|
| `world.baseline-queued` | sync in-process | [playback.baseline-queued](playback-api/src/main/java/com/jeeklee/loft/playback/api/event/PlaybackWorldEvents.java) |
| `world.space-occupancy-changed` | sync in-process | [playback.space-occupancy-changed](playback-api/src/main/java/com/jeeklee/loft/playback/api/event/PlaybackWorldEvents.java) |

전달 보장과 계약 검증은 [support/event](../../shared/support/event/README.md)와 [ADR-0051](../../../../docs/adr/0051-name-based-integration-events.md)에 정리했습니다.

## 설계

### Timeline

`Timeline`이 서버 시각을 기준으로 재생·종료·다음 곡을 결정합니다. world는 곡을 다시 정하지 않고 무대와 공간 표시만 반영합니다. 채널 lock 안에서 커밋된 view를 만들기 때문에 push 순서가 저장 순서를 앞지르지 않습니다. ([ADR-0015](../../../../docs/adr/0015-playback-timeline-in-playback-bc.md))

### 대기 큐와 기본 playlist

방문자가 넣는 큐와 반복 재생되는 기본 playlist를 lane으로 나눕니다. playlist cursor를 저장해 두므로 큐가 비면 이전 순서에서 이어 재생하고, 재생 중에 새 항목이 임의로 끼어들지 않습니다. ([ADR-0025](../../../../docs/adr/0025-studio-default-playlist.md))

### SoundCloud와 업로드 MP3

SoundCloud 곡은 외부 player로, 업로드 MP3는 media URL로 직접 재생합니다. 부스 공연은 오디오 정렬에 필요한 입력을 얻기 위해 업로드 음원만 지원합니다. ([ADR-0018](../../../../docs/adr/0018-soundcloud-source.md))

## 모듈 구조

| 모듈 | 역할 |
|---|---|
| [playback-api](playback-api) | Controller·WebSocket handler·event listener, primitive 타입의 internal API. 자기 app을 호출 |
| [playback-app](playback-app) | Use case, transaction, inbound/outbound port |
| [playback-domain](playback-domain) | Domain model과 불변식 |
| [playback-infra](playback-infra) | Persistence, 외부 서비스, 다른 BC 호출을 맡는 outbound adapter |

모듈 간 의존 규칙은 [Context Map](../../../../docs/CONTEXT_MAP.md)을 따릅니다.

## 주요 클래스

1. [PlaybackController](playback-api/src/main/java/com/jeeklee/loft/playback/api/controller/PlaybackController.java)
2. [PlaybackChannel](playback-domain/src/main/java/com/jeeklee/loft/playback/domain/model/channel/PlaybackChannel.java)
3. [Timeline](playback-domain/src/main/java/com/jeeklee/loft/playback/domain/model/channel/Timeline.java)
4. [PlaybackChannelTransactions](playback-app/src/main/java/com/jeeklee/loft/playback/application/service/PlaybackChannelTransactions.java)
5. [PlaybackRequests](playback-api/src/main/java/com/jeeklee/loft/playback/api/realtime/PlaybackRequests.java)

빌드와 테스트 명령은 [Server README](../../README.md)에 있습니다.
