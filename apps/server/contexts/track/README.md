# track — 곡·업로드·가방

사용자가 올린 음악과 커버, 가방에 모아 둔 곡과 폴더를 담당합니다. 곡을 소유·정리하는 일은 여기서 처리하고 실제 재생 순서는 playback에 맡깁니다.

![곡과 폴더를 정리하는 가방](../../../../docs/assets/readme/library.webp)

## 도메인 모델

주요 모델: [UploadTrack](track-domain/src/main/java/com/jeeklee/loft/track/domain/model/track/UploadTrack.java) · [SoundCloudTrack](track-domain/src/main/java/com/jeeklee/loft/track/domain/model/track/SoundCloudTrack.java) · [Library](track-domain/src/main/java/com/jeeklee/loft/track/domain/model/library/Library.java) · [LibraryTrack](track-domain/src/main/java/com/jeeklee/loft/track/domain/model/library/LibraryTrack.java) · [LibraryFolder](track-domain/src/main/java/com/jeeklee/loft/track/domain/model/library/LibraryFolder.java). 아래 연결은 모델의 포함·ID 참조 관계이며 DB 외래 키를 뜻하지 않습니다.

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

주요 불변식: 업로드 MP3는 1바이트 이상 20MiB 이하이며 음원 자체는 교체하지 않습니다. 제목·커버는 바꿀 수 있습니다. 폴더 구조와 곡의 폴더 소속을 분리하고 곡의 source에 따라 업로드·SoundCloud 참조를 구분합니다.

업로드의 작업 흐름이며 영속 status enum을 뜻하지 않습니다.

```mermaid
stateDiagram-v2
[*] --> Validate : MP3 수신
Validate --> Store : 크기와 오디오 정보 확인
Store --> Saved : object 저장과 DB 기록
Saved --> Saved : 제목 또는 커버 변경
Saved --> RemovalQueued : 삭제
RemovalQueued --> [*] : object 정리
```

## HTTP 계약

[OpenAPI](../../runnable/server/openapi/loft-api.json)의 공개 operation 요약입니다. 파라미터·응답·오류는 해당 계약과 `track-api`의 API interface에서 확인합니다. `/api/admin/**`는 관리자용입니다.

| 메서드 | 경로 | 목적 | 호출자 | operationId |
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

소유권·입장 여부 등 추가 업무 권한은 각 operation에서 검사합니다. `user`는 ACCESS 인증 사용자, `TEMP`는 온보딩 중인 사용자입니다.

## 실시간 메시지

자체 WS 메시지는 없습니다. 큐에 반영한 뒤 playback이 재생 상태를 송신합니다.

이 context가 등록한 protobuf inbound route와 자체 outbound 메시지는 없습니다.

wire 정의는 [protocol](../../../../packages/protocol/README.md), 공통 transport는 [support/realtime](../../shared/support/realtime/README.md)를 참조합니다.

## 이벤트

producer가 발행하는 cross-context 사실을 정리합니다. sync in-process는 같은 프로세스에서 직접 호출하며 재시작 후 재전달하지 않습니다. best effort는 메모리 queue를, outbox는 DB 저장과 재시도를 사용합니다.

이 context가 발행하는 name 기반 integration event는 없습니다.

| 소비하는 사실 | 전달 | 소비자 · 코드 |
|---|---|---|
| `identity.user-deleted-cleanup` | sync in-process | [track.user-deleted](track-api/src/main/java/com/jeeklee/loft/track/api/event/TrackAccountDeletionCleanup.java) |

상세 보장과 계약 검증은 [support/event](../../shared/support/event/README.md) 및 [ADR-0051](../../../../docs/adr/0051-name-based-integration-events.md)을 참조하세요.

## 설계 포인트

### 곡과 재생 요청의 분리

Track 계층은 업로드·SoundCloud source를 나타내고 LibraryTrack은 사용자의 가방 항목입니다. 큐 편집과 재생 권한은 playback 포트로 위임하므로 가방에 저장하는 일과 재생하는 일이 섞이지 않습니다. ([ADR-0039](../../../../docs/adr/0039-track-bounded-context.md))

### DB 밖 object의 수명

DB rollback은 이미 쓴 파일을 되돌리지 못합니다. 공유 storage의 write journal과 removal queue를 사용해 남은 object를 정리하고 삭제 작업을 재시도합니다. 원자적 네트워크 저장을 가장하지 않는 선택입니다. ([ADR-0035](../../../../docs/adr/0035-upload-dissolved-tracks-and-storage.md))

### 폴더 소속과 곡의 정체성

곡을 폴더별로 복제하지 않고 항목과 membership을 나눕니다. 같은 곡을 여러 폴더에서 정리할 수 있으며 폴더 이동·이름 충돌·하위 관계의 규칙은 Library가 검사합니다. ([ADR-0036](../../../../docs/adr/0036-track-hierarchy-and-library-track.md))

## 하위 모듈

| 모듈 | 책임 |
|---|---|
| [track-api](track-api) | HTTP·실시간·이벤트 입력, primitive 내부 API, 자기 app 호출 |
| [track-app](track-app) | 유스케이스·트랜잭션·입출력 포트 |
| [track-domain](track-domain) | 모델·불변식·도메인 규칙 |
| [track-infra](track-infra) | 저장·외부 서비스·다른 BC 호출·출력 adapter |

의존 규칙은 [Context Map](../../../../docs/CONTEXT_MAP.md)을 따릅니다.

## 코드 읽기 시작점

1. [LibraryController](track-api/src/main/java/com/jeeklee/loft/track/api/controller/LibraryController.java)
2. [Library](track-domain/src/main/java/com/jeeklee/loft/track/domain/model/library/Library.java)
3. [UploadTrack](track-domain/src/main/java/com/jeeklee/loft/track/domain/model/track/UploadTrack.java)
4. [UploadTrackTransactions](track-app/src/main/java/com/jeeklee/loft/track/application/service/UploadTrackTransactions.java)
5. [LibraryRepositoryImpl](track-infra/src/main/java/com/jeeklee/loft/track/infrastructure/repository/LibraryRepositoryImpl.java)

빌드·검증은 [Server README](../../README.md)을 참조하세요.
