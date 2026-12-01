# bulletin — 홀 게시판

홀 게시판 공지를 담당합니다. 관리자는 공지를 작성·수정·삭제하고, 사용자는 마지막으로 확인한 시각을 기준으로 새 공지를 구분합니다.

![홀 게시판의 가상 공지](../../../../docs/assets/readme/board.webp)

## 도메인 모델

주요 클래스: [Notice](bulletin-domain/src/main/java/com/jeeklee/loft/bulletin/domain/model/notice/Notice.java) · [NoticeId](bulletin-domain/src/main/java/com/jeeklee/loft/bulletin/domain/model/notice/NoticeId.java) · [NoticeReader](bulletin-domain/src/main/java/com/jeeklee/loft/bulletin/domain/model/reader/NoticeReader.java) · [NoticeBody](bulletin-domain/src/main/java/com/jeeklee/loft/bulletin/domain/model/notice/NoticeBody.java).

다이어그램의 연결선은 포함 관계와 ID 참조이며 DB FK가 아닙니다.

```mermaid
classDiagram
    Notice *-- NoticeId
    Notice *-- NoticeBody
    NoticeReader --> Notice : 확인 기준 시각
    class Notice {
        NoticeTitle title
        NoticeBody body
        boolean pinned
        Instant createdAt
    }
    class NoticeReader {
        Instant lastSeenAt
    }
```

불변식:

- 공지를 수정해도 생성 시각은 그대로. 이미 읽은 공지가 새 공지로 다시 표시되지 않음
- 작성자가 탈퇴해도 공지는 남고 작성자 참조만 정리

## HTTP API

공개 operation 목록입니다. 파라미터·응답·오류 형식은 [OpenAPI](../../runnable/server/openapi/loft-api.json)와 `bulletin-api`의 API interface에 있습니다. `/api/admin/**`는 관리자 전용입니다.

| Method | Path | 설명 | 호출자 | operationId |
|---|---|---|---|---|
| `GET` | `/api/admin/notices` | 홀 공지 목록 조회 | admin | `listAdminNotices` |
| `POST` | `/api/admin/notices` | 홀 공지 생성 | admin | `createNotice` |
| `DELETE` | `/api/admin/notices/{id}` | 홀 공지 삭제 | admin | `deleteNotice` |
| `PUT` | `/api/admin/notices/{id}` | 홀 공지 편집 | admin | `editNotice` |
| `GET` | `/api/notices` | 홀 공지 목록 조회 | user | `listNotices` |
| `POST` | `/api/notices/seen` | 홀 공지 확인 처리 | user | `markNoticesSeen` |

호출자의 `user`는 ACCESS token으로 인증된 사용자, `TEMP`는 온보딩 중인 사용자입니다. 소유권이나 입장 여부 같은 권한은 operation마다 따로 검사합니다.

## WebSocket 메시지

자체 WebSocket 메시지는 없습니다. 웹은 REST로 목록과 unread 상태를 조회합니다.

메시지 정의는 [protocol](../../../../packages/protocol/README.md), transport는 [support/realtime](../../shared/support/realtime/README.md)에 있습니다.

## 이벤트

다른 context와 주고받는 integration event입니다. 전달 방식은 세 가지입니다.

- sync in-process: 같은 프로세스에서 consumer를 직접 호출. 재시작 후 재전달 없음
- best effort: 메모리 queue
- outbox: DB에 저장하고 실패 시 재시도

발행하는 이벤트는 없습니다.

| 구독 이벤트 | 전달 | consumer |
|---|---|---|
| `identity.user-deleted-before-sessions` | sync in-process | [bulletin.user-deleted](bulletin-api/src/main/java/com/jeeklee/loft/bulletin/api/event/BulletinAccountDeletionCleanup.java) |

전달 보장과 계약 검증은 [support/event](../../shared/support/event/README.md)와 [ADR-0051](../../../../docs/adr/0051-name-based-integration-events.md)에 정리했습니다.

## 설계

### bulletin과 notification 분리

홀 공지는 bulletin이, 개인 알림은 notification이 소유합니다. 공지마다 사용자별 읽음 row를 만들지 않고, 마지막 확인 시각을 저장해 공지 생성 시각과 비교합니다. ([ADR-0020](../../../../docs/adr/0020-bulletin-bc.md))

### 공지 수정과 생성 시각

`Notice.edit`은 `createdAt`을 바꾸지 않습니다. 내용을 고쳐도 모든 사용자에게 다시 unread로 보이지 않으므로, 중요한 새 소식은 새 공지로 올려야 합니다. 작성자가 탈퇴해도 공지 내용은 남습니다. ([ADR-0020](../../../../docs/adr/0020-bulletin-bc.md))

## 모듈 구조

| 모듈 | 역할 |
|---|---|
| [bulletin-api](bulletin-api) | Controller·WebSocket handler·event listener, primitive 타입의 internal API. 자기 app을 호출 |
| [bulletin-app](bulletin-app) | Use case, transaction, inbound/outbound port |
| [bulletin-domain](bulletin-domain) | Domain model과 불변식 |
| [bulletin-infra](bulletin-infra) | Persistence, 외부 서비스, 다른 BC 호출을 맡는 outbound adapter |

모듈 간 의존 규칙은 [Context Map](../../../../docs/CONTEXT_MAP.md)을 따릅니다.

## 주요 클래스

1. [NoticeController](bulletin-api/src/main/java/com/jeeklee/loft/bulletin/api/controller/NoticeController.java)
2. [Notice](bulletin-domain/src/main/java/com/jeeklee/loft/bulletin/domain/model/notice/Notice.java)
3. [NoticeReaderService](bulletin-app/src/main/java/com/jeeklee/loft/bulletin/application/service/NoticeReaderService.java)
4. [NoticeAdminService](bulletin-app/src/main/java/com/jeeklee/loft/bulletin/application/service/NoticeAdminService.java)
5. [BulletinAccountDeletionCleanup](bulletin-api/src/main/java/com/jeeklee/loft/bulletin/api/event/BulletinAccountDeletionCleanup.java)

빌드와 테스트 명령은 [Server README](../../README.md)에 있습니다.
