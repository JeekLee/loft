# track — 곡·업로드·가방

업로드한 음악과 커버, 가방(library)에 모은 곡과 폴더를 담당합니다. 곡의 소유와 정리까지만 하고, 재생 순서는 playback이 정합니다.

![곡과 폴더를 정리하는 가방](../../../../docs/assets/readme/library.webp)

## 도메인 모델

주요 클래스: [UploadTrack](track-domain/src/main/java/com/jeeklee/loft/track/domain/model/track/UploadTrack.java) · [SoundCloudTrack](track-domain/src/main/java/com/jeeklee/loft/track/domain/model/track/SoundCloudTrack.java) · [Library](track-domain/src/main/java/com/jeeklee/loft/track/domain/model/library/Library.java) · [LibraryTrack](track-domain/src/main/java/com/jeeklee/loft/track/domain/model/library/LibraryTrack.java) · [LibraryFolder](track-domain/src/main/java/com/jeeklee/loft/track/domain/model/library/LibraryFolder.java).

다이어그램의 연결선은 포함 관계와 ID 참조이며 DB FK가 아닙니다.

```mermaid
classDiagram
    Library o-- LibraryEntry
    LibraryEntry --> LibraryTrack : 항목 view
    Library o-- LibraryFolder
    LibraryTrack --> UploadTrack : upload 참조
    LibraryTrack --> SoundCloudTrack : SoundCloud 참조
    class Library {
        List~LibraryFolder~ folders
        List~LibraryEntry~ items
    }
    class UploadTrack {
        TrackId id
        MemberId owner
        long sizeBytes
    }
    class LibraryTrack {
        LibraryTrackId id
    }
    class LibraryFolder {
        UUID parentId
    }
```

불변식:

- 업로드 MP3는 1바이트 이상 20MiB 이하. 음원은 교체 불가, 제목·커버는 수정 가능
- 폴더 구조와 곡의 폴더 소속은 분리
- 곡의 source로 업로드와 SoundCloud 참조를 구분

업로드 처리 흐름입니다. DB에 저장하는 status enum은 아닙니다.

```mermaid
stateDiagram-v2
[*] --> Validate : MP3 수신
Validate --> Store : 크기와 오디오 정보 확인
Store --> Saved : object 저장과 DB 기록
Saved --> Saved : 제목 또는 커버 변경
Saved --> RemovalQueued : 삭제
RemovalQueued --> [*] : object 정리
```

## HTTP API

공개 operation 목록입니다. 파라미터·응답·오류 형식은 [OpenAPI](../../runnable/server/openapi/loft-api.json)와 `track-api`의 API interface에 있습니다. `/api/admin/**`는 관리자 전용입니다.

| Method | Path | 설명 | 호출자 | operationId |
|---|---|---|---|---|
| `GET` | `/api/library` | 가방 조회 | user | `getLibrary` |
| `POST` | `/api/library/folders` | 가방 폴더 생성 | user | `createLibraryFolder` |
| `DELETE` | `/api/library/folders/{id}` | 가방 폴더 삭제 | user | `deleteLibraryFolder` |
| `PATCH` | `/api/library/folders/{id}` | 가방 폴더 이름 변경 | user | `renameLibraryFolder` |
| `POST` | `/api/library/folders/{id}/move` | 가방 폴더 순서·위치 변경 | user | `moveLibraryFolder` |
| `POST` | `/api/library/items/enqueue-batch` | 가방 여러 곡 큐에 추가 | user | `enqueueLibraryBatch` |
| `POST` | `/api/library/items/soundcloud` | 가방 SoundCloud 곡 저장 | user | `saveLibrarySoundCloud` |
| `POST` | `/api/library/items/upload` | 가방 업로드 곡 저장 | user | `saveLibraryUpload` |
| `DELETE` | `/api/library/items/{id}` | 가방 곡 삭제 | user | `deleteLibraryItem` |
| `POST` | `/api/library/items/{id}/enqueue` | 가방 곡 큐에 추가 | user | `enqueueLibraryItem` |
| `PUT` | `/api/library/items/{id}/folders` | 가방 폴더 소속 교체 | user | `replaceLibraryMemberships` |
| `DELETE` | `/api/library/items/{id}/folders/{folderId}` | 가방 폴더 소속 제거 | user | `removeLibraryMembership` |
| `POST` | `/api/library/soundcloud/resolve` | 가방 SoundCloud 곡 링크 확인 | user | `resolveLibrarySoundCloud` |
| `GET` | `/api/me/uploads` | 업로드 음원 목록 조회 | user | `listMyUploads` |
| `POST` | `/api/uploads` | 업로드 음원 생성 | user | `createUpload` |
| `DELETE` | `/api/uploads/{id}` | 업로드 음원 삭제 | user | `deleteUpload` |
| `PATCH` | `/api/uploads/{id}` | 업로드 음원 변경 | user | `updateUpload` |
| `PUT` | `/api/uploads/{id}/cover` | 음원 커버 교체 | user | `replaceUploadCover` |

호출자의 `user`는 ACCESS token으로 인증된 사용자, `TEMP`는 온보딩 중인 사용자입니다. 소유권이나 입장 여부 같은 권한은 operation마다 따로 검사합니다.

## WebSocket 메시지

자체 WebSocket 메시지는 없습니다. 곡을 큐에 넣으면 playback이 재생 상태를 보냅니다.

메시지 정의는 [protocol](../../../../packages/protocol/README.md), transport는 [support/realtime](../../shared/support/realtime/README.md)에 있습니다.

## 이벤트

다른 context와 주고받는 integration event입니다. 전달 방식은 세 가지입니다.

- sync in-process: 같은 프로세스에서 consumer를 직접 호출. 재시작 후 재전달 없음
- best effort: 메모리 queue
- outbox: DB에 저장하고 실패 시 재시도

발행하는 이벤트는 없습니다.

| 구독 이벤트 | 전달 | consumer |
|---|---|---|
| `identity.user-deleted-cleanup` | sync in-process | [track.user-deleted](track-api/src/main/java/com/jeeklee/loft/track/api/event/TrackAccountDeletionCleanup.java) |

전달 보장과 계약 검증은 [support/event](../../shared/support/event/README.md)와 [ADR-0051](../../../../docs/adr/0051-name-based-integration-events.md)에 정리했습니다.

## 설계

### track과 playback 분리

Track 계층은 업로드·SoundCloud source를, `LibraryTrack`은 사용자 가방의 항목을 나타냅니다. 큐 편집과 재생 권한은 playback port에 위임하므로 가방 저장과 재생이 섞이지 않습니다. ([ADR-0039](../../../../docs/adr/0039-track-bounded-context.md))

### Object storage 정리

DB rollback으로는 이미 쓴 파일을 되돌릴 수 없습니다. 공유 storage의 write journal과 removal queue로 남은 object를 정리하고 삭제를 재시도합니다. 네트워크 저장을 원자적인 것처럼 다루지 않습니다. ([ADR-0035](../../../../docs/adr/0035-upload-dissolved-tracks-and-storage.md))

### 폴더와 membership

곡을 폴더마다 복제하지 않고 항목과 membership을 분리합니다. 한 곡을 여러 폴더에 넣을 수 있고, 폴더 이동·이름 충돌·하위 관계 규칙은 `Library`가 검사합니다. ([ADR-0036](../../../../docs/adr/0036-track-hierarchy-and-library-track.md))

## 모듈 구조

| 모듈 | 역할 |
|---|---|
| [track-api](track-api) | Controller·WebSocket handler·event listener, primitive 타입의 internal API. 자기 app을 호출 |
| [track-app](track-app) | Use case, transaction, inbound/outbound port |
| [track-domain](track-domain) | Domain model과 불변식 |
| [track-infra](track-infra) | Persistence, 외부 서비스, 다른 BC 호출을 맡는 outbound adapter |

모듈 간 의존 규칙은 [Context Map](../../../../docs/CONTEXT_MAP.md)을 따릅니다.

## 주요 클래스

1. [LibraryController](track-api/src/main/java/com/jeeklee/loft/track/api/controller/LibraryController.java)
2. [Library](track-domain/src/main/java/com/jeeklee/loft/track/domain/model/library/Library.java)
3. [UploadTrack](track-domain/src/main/java/com/jeeklee/loft/track/domain/model/track/UploadTrack.java)
4. [UploadTrackTransactions](track-app/src/main/java/com/jeeklee/loft/track/application/service/UploadTrackTransactions.java)
5. [LibraryRepositoryImpl](track-infra/src/main/java/com/jeeklee/loft/track/infrastructure/repository/LibraryRepositoryImpl.java)

빌드와 테스트 명령은 [Server README](../../README.md)에 있습니다.
