# playback — 공유 재생과 타임라인

같은 공간의 사람들이 곡을 큐에 넣고 함께 듣는 기능을 담당합니다. 지금 재생 중인 곡과 다음 차례, 작업실 기본 playlist, 부스 공연에 쓰는 곡의 시작·종료 시간을 결정합니다.

![작업실 공간과 함께 듣는 player·재생 큐](../../../../docs/assets/readme/studio.webp)

## 도메인 모델

주요 모델: [PlaybackChannel](playback-domain/src/main/java/com/jeeklee/loft/playback/domain/model/channel/PlaybackChannel.java) · [Timeline](playback-domain/src/main/java/com/jeeklee/loft/playback/domain/model/channel/Timeline.java) · [QueueItem](playback-domain/src/main/java/com/jeeklee/loft/playback/domain/model/channel/QueueItem.java) · [NowPlaying](playback-domain/src/main/java/com/jeeklee/loft/playback/domain/model/channel/NowPlaying.java) · [ListenerDelay](playback-domain/src/main/java/com/jeeklee/loft/playback/domain/model/channel/ListenerDelay.java). 아래 연결은 모델의 포함·ID 참조 관계이며 DB 외래 키를 뜻하지 않습니다.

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

주요 불변식: 대기 큐는 최대 50곡, 사용자별 최대 5곡입니다. 큐와 playlist lane을 구분하고 비어 있던 공간에 사람이 들어오면 다음 곡을 시작합니다. 다음 곡의 시작은 서버 시각과 lead time을 기준으로 정합니다.

별도 status enum이 아니라 nowPlaying·occupied에서 드러나는 재생 흐름입니다.

```mermaid
stateDiagram-v2
[*] --> Idle
Idle --> Playing : 공간 점유 + 다음 곡 있음
Playing --> Playing : 곡 종료 또는 skip + 다음 곡
Playing --> Idle : 공간 비움 또는 다음 곡 없음
```

## HTTP 계약

[OpenAPI](../../runnable/server/openapi/loft-api.json)의 공개 operation 요약입니다. 파라미터·응답·오류는 해당 계약과 `playback-api`의 API interface에서 확인합니다. `/api/admin/**`는 관리자용입니다.

| 메서드 | 경로 | 목적 | 호출자 | operationId |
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

소유권·입장 여부 등 추가 업무 권한은 각 operation에서 검사합니다. `user`는 ACCESS 인증 사용자, `TEMP`는 온보딩 중인 사용자입니다.

## 실시간 메시지

`RequestPlayback`, `PerformMarginReport`를 처리하고 version이 있는 전체 `PlaybackState`를 전송합니다. stage·neon 반영은 world API를 통해 요청합니다.

| 방향 | protobuf 메시지 | 의미 |
|---|---|---|
| 수신 | `RequestPlayback` | 현재 재생 상태 요청 |
| 수신 | `PerformMarginReport` | 청중의 수신 여유·지연 측정 전달 |
| 송신 | `PlaybackState` | version이 있는 전체 재생 상태 |

wire 정의는 [protocol](../../../../packages/protocol/README.md), 공통 transport는 [support/realtime](../../shared/support/realtime/README.md)를 참조합니다.

## 이벤트

producer가 발행하는 cross-context 사실을 정리합니다. sync in-process는 같은 프로세스에서 직접 호출하며 재시작 후 재전달하지 않습니다. best effort는 메모리 queue를, outbox는 DB 저장과 재시도를 사용합니다.

이 context가 발행하는 name 기반 integration event는 없습니다.

| 소비하는 사실 | 전달 | 소비자 · 코드 |
|---|---|---|
| `world.baseline-queued` | sync in-process | [playback.baseline-queued](playback-api/src/main/java/com/jeeklee/loft/playback/api/event/PlaybackWorldEvents.java) |
| `world.space-occupancy-changed` | sync in-process | [playback.space-occupancy-changed](playback-api/src/main/java/com/jeeklee/loft/playback/api/event/PlaybackWorldEvents.java) |

상세 보장과 계약 검증은 [support/event](../../shared/support/event/README.md) 및 [ADR-0051](../../../../docs/adr/0051-name-based-integration-events.md)을 참조하세요.

## 설계 포인트

### 곡 순서의 한 소유자

Timeline이 서버 시각을 기준으로 재생·종료·다음 곡을 결정합니다. world는 곡을 다시 결정하지 않고 무대와 공간 표시만 반영합니다. 채널 잠금 안에서 커밋 view를 만들어 push 순서가 저장 순서를 앞지르지 않게 합니다. ([ADR-0015](../../../../docs/adr/0015-playback-timeline-in-playback-bc.md))

### 대기 큐와 기본 playlist

방문자가 넣는 큐와 반복되는 기본 playlist를 lane으로 구분합니다. playlist cursor를 남겨 큐가 비면 기존 순서에서 이어가며 재생 도중 새 항목이 임의로 끼어들지 않게 합니다. ([ADR-0025](../../../../docs/adr/0025-studio-default-playlist.md))

### 출처에 따른 재생 경로

SoundCloud는 외부 player, 업로드 MP3는 직접 media URL을 사용합니다. 부스 공연은 업로드 음원 경로에 한정해 오디오 정렬에 필요한 입력을 확보합니다. ([ADR-0018](../../../../docs/adr/0018-soundcloud-source.md))

## 하위 모듈

| 모듈 | 책임 |
|---|---|
| [playback-api](playback-api) | HTTP·실시간·이벤트 입력, primitive 내부 API, 자기 app 호출 |
| [playback-app](playback-app) | 유스케이스·트랜잭션·입출력 포트 |
| [playback-domain](playback-domain) | 모델·불변식·도메인 규칙 |
| [playback-infra](playback-infra) | 저장·외부 서비스·다른 BC 호출·출력 adapter |

의존 규칙은 [Context Map](../../../../docs/CONTEXT_MAP.md)을 따릅니다.

## 코드 읽기 시작점

1. [PlaybackController](playback-api/src/main/java/com/jeeklee/loft/playback/api/controller/PlaybackController.java)
2. [PlaybackChannel](playback-domain/src/main/java/com/jeeklee/loft/playback/domain/model/channel/PlaybackChannel.java)
3. [Timeline](playback-domain/src/main/java/com/jeeklee/loft/playback/domain/model/channel/Timeline.java)
4. [PlaybackChannelTransactions](playback-app/src/main/java/com/jeeklee/loft/playback/application/service/PlaybackChannelTransactions.java)
5. [PlaybackRequests](playback-api/src/main/java/com/jeeklee/loft/playback/api/realtime/PlaybackRequests.java)

빌드·검증은 [Server README](../../README.md)을 참조하세요.
