# bulletin — 공용 게시판

사용자가 홀 게시판을 열어 공지를 읽는 기능을 담당합니다. 관리자는 공지를 작성·수정·삭제하고 사용자는 마지막으로 확인한 시각을 기준으로 새 소식을 구분합니다.

![홀 게시판의 가상 공지](../../../../docs/assets/readme/board.webp)

## 도메인 모델

주요 모델: [Notice](bulletin-domain/src/main/java/com/jeeklee/loft/bulletin/domain/model/notice/Notice.java) · [NoticeId](bulletin-domain/src/main/java/com/jeeklee/loft/bulletin/domain/model/notice/NoticeId.java) · [NoticeReader](bulletin-domain/src/main/java/com/jeeklee/loft/bulletin/domain/model/reader/NoticeReader.java) · [NoticeBody](bulletin-domain/src/main/java/com/jeeklee/loft/bulletin/domain/model/notice/NoticeBody.java). 아래 연결은 모델의 포함·ID 참조 관계이며 DB 외래 키를 뜻하지 않습니다.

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
        Instant seenAt
    }
```

주요 불변식: 공지 수정은 생성 시각을 보존하므로 이미 읽은 공지를 새 공지로 다시 표시하지 않습니다. 작성자가 탈퇴해도 공지는 남고 작성자 참조를 정리합니다.

## HTTP 계약

[OpenAPI](../../runnable/server/openapi/loft-api.json)의 공개 operation 요약입니다. 파라미터·응답·오류는 해당 계약과 `bulletin-api`의 API interface에서 확인합니다. `/api/admin/**`는 관리자용입니다.

| 메서드 | 경로 | 목적 | 호출자 | operationId |
|---|---|---|---|---|
| `GET` | `/api/admin/notices` | 홀 공지 목록 조회 | admin | `listAdminNotices` |
| `POST` | `/api/admin/notices` | 홀 공지 생성 | admin | `createNotice` |
| `DELETE` | `/api/admin/notices/{id}` | 홀 공지 삭제 | admin | `deleteNotice` |
| `PUT` | `/api/admin/notices/{id}` | 홀 공지 편집 | admin | `editNotice` |
| `GET` | `/api/notices` | 홀 공지 목록 조회 | user | `listNotices` |
| `POST` | `/api/notices/seen` | 홀 공지 확인 처리 | user | `markNoticesSeen` |

소유권·입장 여부 등 추가 업무 권한은 각 operation에서 검사합니다. `user`는 ACCESS 인증 사용자, `TEMP`는 온보딩 중인 사용자입니다.

## 실시간 메시지

자체 WS 메시지는 없습니다. 웹은 REST 목록과 unread 상태를 조회합니다.

이 context가 등록한 protobuf inbound route와 자체 outbound 메시지는 없습니다.

wire 정의는 [protocol](../../../../packages/protocol/README.md), 공통 transport는 [support/realtime](../../shared/support/realtime/README.md)를 참조합니다.

## 이벤트

producer가 발행하는 cross-context 사실을 정리합니다. sync in-process는 같은 프로세스에서 직접 호출하며 재시작 후 재전달하지 않습니다. best effort는 메모리 queue를, outbox는 DB 저장과 재시도를 사용합니다.

이 context가 발행하는 name 기반 integration event는 없습니다.

| 소비하는 사실 | 전달 | 소비자 · 코드 |
|---|---|---|
| `identity.user-deleted-before-sessions` | sync in-process | [bulletin.user-deleted](bulletin-api/src/main/java/com/jeeklee/loft/bulletin/api/event/BulletinAccountDeletionCleanup.java) |

상세 보장과 계약 검증은 [support/event](../../shared/support/event/README.md) 및 [ADR-0051](../../../../docs/adr/0051-name-based-integration-events.md)을 참조하세요.

## 설계 포인트

### 게시판과 알림함의 분리

홀 공지는 bulletin, 개인 알림은 notification이 소유합니다. 공지마다 개인 읽음 행을 만들기보다 마지막 확인 시각을 보관하고 공지 생성 시각과 비교합니다. ([ADR-0020](../../../../docs/adr/0020-bulletin-bc.md))

### 수정해도 다시 새 공지가 되지 않기

Notice.edit은 createdAt을 보존합니다. 내용을 고친 공지를 모두에게 다시 미읽음으로 만들지 않는 대신 중요한 새 소식은 새 공지로 작성해야 합니다. 작성자 탈퇴 뒤에도 공지 내용은 보존합니다. ([ADR-0020](../../../../docs/adr/0020-bulletin-bc.md))

## 하위 모듈

| 모듈 | 책임 |
|---|---|
| [bulletin-api](bulletin-api) | HTTP·실시간·이벤트 입력, primitive 내부 API, 자기 app 호출 |
| [bulletin-app](bulletin-app) | 유스케이스·트랜잭션·입출력 포트 |
| [bulletin-domain](bulletin-domain) | 모델·불변식·도메인 규칙 |
| [bulletin-infra](bulletin-infra) | 저장·외부 서비스·다른 BC 호출·출력 adapter |

의존 규칙은 [Context Map](../../../../docs/CONTEXT_MAP.md)을 따릅니다.

## 코드 읽기 시작점

1. [NoticeController](bulletin-api/src/main/java/com/jeeklee/loft/bulletin/api/controller/NoticeController.java)
2. [Notice](bulletin-domain/src/main/java/com/jeeklee/loft/bulletin/domain/model/notice/Notice.java)
3. [NoticeReaderService](bulletin-app/src/main/java/com/jeeklee/loft/bulletin/application/service/NoticeReaderService.java)
4. [NoticeAdminService](bulletin-app/src/main/java/com/jeeklee/loft/bulletin/application/service/NoticeAdminService.java)
5. [BulletinAccountDeletionCleanup](bulletin-api/src/main/java/com/jeeklee/loft/bulletin/api/event/BulletinAccountDeletionCleanup.java)

빌드·검증은 [Server README](../../README.md)을 참조하세요.
