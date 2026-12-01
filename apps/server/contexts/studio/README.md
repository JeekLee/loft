# studio — 작업실과 모임

사용자가 자기 작업실을 신청하고 분양받아 이름·디자인·문을 꾸미는 기능을 담당합니다. 누가 들어올 수 있는지, 어떤 공지와 모임을 열지도 이 context에서 결정합니다.

![작업실 소유자의 디자인 선택 화면](../../../../docs/assets/readme/management.webp)

## 도메인 모델

주요 모델: [Studio](studio-domain/src/main/java/com/jeeklee/loft/studio/domain/model/studio/Studio.java) · [FloorSlot](studio-domain/src/main/java/com/jeeklee/loft/studio/domain/model/studio/FloorSlot.java) · [StudioApplication](studio-domain/src/main/java/com/jeeklee/loft/studio/domain/model/application/StudioApplication.java) · [StudioAnnouncement](studio-domain/src/main/java/com/jeeklee/loft/studio/domain/model/announcement/StudioAnnouncement.java) · [StudioEvent](studio-domain/src/main/java/com/jeeklee/loft/studio/domain/model/event/StudioEvent.java). 아래 연결은 모델의 포함·ID 참조 관계이며 DB 외래 키를 뜻하지 않습니다.

```mermaid
classDiagram
    Studio *-- FloorSlot
    StudioApplication --> Studio : 승인 후 할당
    StudioAnnouncement --> Studio : studioId
    StudioEvent --> Studio : venue
    class Studio {
        MemberId owner
        FloorSlot location
        StudioStatus status
        long lockVersion
    }
    class StudioApplication {
        ApplicationStatus status
    }
    class StudioAnnouncement {
        Instant startsAt
        Instant endsAt
        long version
    }
    class StudioEvent {
        StudioVenue venue
        StudioEventSchedule schedule
    }
```

주요 불변식: 활성 작업실의 소유자와 층·slot은 각각 유일해야 합니다. 반납·회수는 기존 할당을 종료하고 나중의 재할당은 새 ID를 만듭니다. 잠금 상태가 바뀌면 `lockVersion`이 증가해 오래된 입장 허가를 거부합니다.

신청 상태와 승인 뒤 별도 할당의 수명을 함께 보여 줍니다.

```mermaid
stateDiagram-v2
[*] --> PENDING : 신청
PENDING --> REJECTED : 관리자 거절
PENDING --> APPROVED : 관리자 승인
APPROVED --> ALLOCATED : Studio 생성
ALLOCATED --> RETURNED : 소유자 반납
ALLOCATED --> REVOKED : 관리자 회수
```

## HTTP 계약

[OpenAPI](../../runnable/server/openapi/loft-api.json)의 공개 operation 요약입니다. 파라미터·응답·오류는 해당 계약과 `studio-api`의 API interface에서 확인합니다. `/api/admin/**`는 관리자용입니다.

| 메서드 | 경로 | 목적 | 호출자 | operationId |
|---|---|---|---|---|
| `GET` | `/api/admin/gatherings` | 모임 관리 목록 조회 | admin | `adminList` |
| `POST` | `/api/admin/gatherings` | 모임 생성 | admin | `createAdmin` |
| `GET` | `/api/admin/gatherings/counts` | 모임 상태별 수 조회 | admin | `counts` |
| `GET` | `/api/admin/gatherings/past` | 모임 지난 목록 조회 | admin | `adminPast` |
| `GET` | `/api/admin/gatherings/venues` | 모임 장소 조회 | admin | `venues` |
| `PUT` | `/api/admin/gatherings/{id}` | 모임 편집 | admin | `editAdmin` |
| `POST` | `/api/admin/gatherings/{id}/cancel` | 모임 취소 | admin | `cancelAdmin` |
| `POST` | `/api/admin/gatherings/{id}/end` | 모임 종료 | admin | `endAdmin` |
| `POST` | `/api/admin/gatherings/{id}/takedown` | 모임 게시 중단 | admin | `takedown` |
| `GET` | `/api/admin/studio-announcements` | 작업실별 공지 요약 조회 | admin | `adminAnnouncementSummaries` |
| `GET` | `/api/admin/studio-applications` | 작업실 신청 목록 조회 | admin | `listStudioApplications` |
| `POST` | `/api/admin/studio-applications/{id}/approve` | 작업실 신청 승인 | admin | `approveStudioApplication` |
| `POST` | `/api/admin/studio-applications/{id}/reject` | 작업실 신청 거절 | admin | `rejectStudioApplication` |
| `GET` | `/api/admin/studios` | 작업실 목록 조회 | admin | `listAdminStudios` |
| `PUT` | `/api/admin/studios/{id}/design` | 작업실 디자인 설정 | admin | `adminPutStudioDesign` |
| `DELETE` | `/api/admin/studios/{id}/door-photo` | 문 사진 삭제 | admin | `adminDeleteDoorPhoto` |
| `POST` | `/api/admin/studios/{id}/revoke` | 작업실 회수 | admin | `revokeStudio` |
| `GET` | `/api/admin/studios/{studioId}/announcements` | 작업실 공지 목록 조회 | admin | `adminAnnouncementList` |
| `POST` | `/api/admin/studios/{studioId}/announcements` | 작업실 공지 작성 | admin | `adminAnnouncementCreate` |
| `PUT` | `/api/admin/studios/{studioId}/announcements/{id}` | 작업실 공지 편집 | admin | `adminAnnouncementEdit` |
| `POST` | `/api/admin/studios/{studioId}/announcements/{id}/take-down` | 작업실 공지 게시 중단 | admin | `adminAnnouncementTakeDown` |
| `GET` | `/api/admin/studios/{studioId}/gatherings` | 작업실 모임 검토 | admin | `moderation` |
| `GET` | `/api/gatherings` | 모임 공개 목록 조회 | user | `publicList` |
| `GET` | `/api/gatherings/{id}` | 모임 상세 조회 | user | `one` |
| `GET` | `/api/me/studio` | 작업실 조회 | user | `getMyStudio` |
| `GET` | `/api/me/studio/announcements` | 작업실 공지 목록 조회 | user | `myAnnouncementList` |
| `POST` | `/api/me/studio/announcements` | 작업실 공지 작성 | user | `myAnnouncementCreate` |
| `PUT` | `/api/me/studio/announcements/{id}` | 작업실 공지 편집 | user | `myAnnouncementEdit` |
| `POST` | `/api/me/studio/announcements/{id}/take-down` | 작업실 공지 게시 중단 | user | `myAnnouncementTakeDown` |
| `PUT` | `/api/me/studio/design` | 작업실 디자인 설정 | user | `putStudioDesign` |
| `PUT` | `/api/me/studio/door-intro` | 문 소개 설정 | user | `putDoorIntro` |
| `DELETE` | `/api/me/studio/door-photo` | 문 사진 삭제 | user | `deleteDoorPhoto` |
| `PUT` | `/api/me/studio/door-photo` | 문 사진 설정 | user | `putDoorPhoto` |
| `PUT` | `/api/me/studio/door-plate` | 문 명패 설정 | user | `putDoorPlate` |
| `GET` | `/api/me/studio/gatherings` | 모임 내 목록 조회 | user | `mine` |
| `POST` | `/api/me/studio/gatherings` | 모임 생성 | user | `createMine` |
| `GET` | `/api/me/studio/gatherings/past` | 모임 지난 목록 조회 | user | `myPast` |
| `PUT` | `/api/me/studio/gatherings/{id}` | 모임 편집 | user | `editMine` |
| `POST` | `/api/me/studio/gatherings/{id}/cancel` | 모임 취소 | user | `cancelMine` |
| `POST` | `/api/me/studio/gatherings/{id}/end` | 모임 종료 | user | `endMine` |
| `DELETE` | `/api/me/studio/lock` | 작업실 잠금 해제 | user | `unlockMyStudio` |
| `PUT` | `/api/me/studio/lock` | 작업실 잠금 | user | `lockMyStudio` |
| `PUT` | `/api/me/studio/name` | 작업실 이름 변경 | user | `renameMyStudio` |
| `GET` | `/api/me/studio/regulars` | 단골 조회 | user | `getStudioRegulars` |
| `POST` | `/api/me/studio/regulars` | 단골 추가 | user | `addStudioRegular` |
| `DELETE` | `/api/me/studio/regulars/{userId}` | 단골 제거 | user | `removeStudioRegular` |
| `POST` | `/api/me/studio/return` | 작업실 반납 | user | `returnMyStudio` |
| `POST` | `/api/studio-applications` | 작업실 신청 | user | `applyForStudio` |
| `GET` | `/api/studios/{id}` | 작업실 조회 | user | `getStudioInfo` |
| `GET` | `/api/studios/{id}/door-photo` | 문 사진 조회 | user | `getDoorPhoto` |
| `GET` | `/api/studios/{studioId}/announcements` | 작업실 공지 목록 조회 | user | `studioAnnouncements` |
| `GET` | `/api/studios/{studioId}/easel` | 작업실 조회 | user | `studioEasel` |
| `GET` | `/api/studios/{studioId}/gatherings` | 작업실 모임 목록 조회 | user | `studioList` |

소유권·입장 여부 등 추가 업무 권한은 각 operation에서 검사합니다. `user`는 ACCESS 인증 사용자, `TEMP`는 온보딩 중인 사용자입니다.

## 실시간 메시지

`StudioAnnouncementsChanged`, `GatheringsChanged` invalidation hint를 전송합니다. 입장·방문·문 상태의 world 메시지는 world가 소유합니다. 공지·모임 상세의 기준은 REST입니다.

| 방향 | protobuf 메시지 | 의미 |
|---|---|---|
| 송신 | `StudioAnnouncementsChanged` | 공지 상세를 REST로 다시 읽는 힌트 |
| 송신 | `GatheringsChanged` | 모임 목록 갱신 힌트 |

wire 정의는 [protocol](../../../../packages/protocol/README.md), 공통 transport는 [support/realtime](../../shared/support/realtime/README.md)를 참조합니다.

## 이벤트

producer가 발행하는 cross-context 사실을 정리합니다. sync in-process는 같은 프로세스에서 직접 호출하며 재시작 후 재전달하지 않습니다. best effort는 메모리 queue를, outbox는 DB 저장과 재시도를 사용합니다.

| 이름 | 발행 시점 | 전달 | 소비자 ID |
|---|---|---|---|
| `studio.directory-changed` | 작업실 정보 변경 커밋 후 | sync in-process | `world.directory-changed` |
| `studio.directory-closed` | 작업실 할당 종료 커밋 후 | sync in-process | `world.directory-closed` |
| `studio.floor-added` | 새 층 생성 커밋 후 | sync in-process | `world.floor-added` |
| `studio.announcements-changed` | 공지 변경 커밋 후 | sync in-process | `studio.announcements-push` |
| `studio.gatherings-changed` | 모임 변경 커밋 후 | sync in-process | `studio.gatherings-push` |
| `studio.application-approved` | 분양 승인과 같은 DB 트랜잭션 | outbox | `notification.application-approved` |
| `studio.application-rejected` | 분양 거절과 같은 DB 트랜잭션 | outbox | `notification.application-rejected` |
| `studio.revoked` | 작업실 회수와 같은 DB 트랜잭션 | outbox | `notification.studio-revoked` |

| 소비하는 사실 | 전달 | 소비자 · 코드 |
|---|---|---|
| `identity.user-deleted-cleanup` | sync in-process | [studio.events-owner-deleted](studio-api/src/main/java/com/jeeklee/loft/studio/api/event/StudioEventLifecycle.java) |
| `identity.user-deleted-cleanup` | sync in-process | [studio.application-deleted](studio-api/src/main/java/com/jeeklee/loft/studio/api/event/StudioApplicationDeletionCleanup.java) |
| `identity.user-deleted-cleanup` | sync in-process | [studio.member-deleted](studio-api/src/main/java/com/jeeklee/loft/studio/api/event/StudioMemberCleanup.java) |
| `studio.announcements-changed` | sync in-process | [studio.announcements-push](studio-api/src/main/java/com/jeeklee/loft/studio/api/event/StudioPushEvents.java) |
| `studio.gatherings-changed` | sync in-process | [studio.gatherings-push](studio-api/src/main/java/com/jeeklee/loft/studio/api/event/StudioPushEvents.java) |
| `identity.user-deleting` | sync in-process | [studio.owner-deleting](studio-api/src/main/java/com/jeeklee/loft/studio/api/event/StudioOwnerDeletionCleanup.java) |

상세 보장과 계약 검증은 [support/event](../../shared/support/event/README.md) 및 [ADR-0051](../../../../docs/adr/0051-name-based-integration-events.md)을 참조하세요.

## 설계 포인트

### 공간 상태와 소유권의 분리

작업실 이름·소유권·입장 정책은 DB의 studio가, 현재 참가자와 좌표는 world actor가 소유합니다. DB 커밋 뒤 directory 사실을 보내 world의 문·목록을 갱신하며 projection 재시도·재조정으로 차이를 줄입니다. ([ADR-0013](../../../../docs/adr/0013-studio-as-room-of-world-actor.md))

### 디자인 선택과 원자적 재배치

studio는 선택 가능한 디자인과 권한을 관리하고 world가 지도 전환과 참가자 재배치를 담당합니다. 같은 상태를 두 context에서 동시에 수정하지 않도록 역할을 나눕니다. ([ADR-0026](../../../../docs/adr/0026-studio-designs.md))

### 할당 결과 알림의 순서

승인·거절·회수는 대상 소유자별 durable stream으로 보냅니다. 공지·모임 목록의 화면 갱신은 상세 REST를 다시 읽으라는 가벼운 힌트로 유지합니다. ([ADR-0051](../../../../docs/adr/0051-name-based-integration-events.md))

## 하위 모듈

| 모듈 | 책임 |
|---|---|
| [studio-api](studio-api) | HTTP·실시간·이벤트 입력, primitive 내부 API, 자기 app 호출 |
| [studio-app](studio-app) | 유스케이스·트랜잭션·입출력 포트 |
| [studio-domain](studio-domain) | 모델·불변식·도메인 규칙 |
| [studio-infra](studio-infra) | 저장·외부 서비스·다른 BC 호출·출력 adapter |

의존 규칙은 [Context Map](../../../../docs/CONTEXT_MAP.md)을 따릅니다.

## 코드 읽기 시작점

1. [MyStudioController](studio-api/src/main/java/com/jeeklee/loft/studio/api/controller/MyStudioController.java)
2. [Studio](studio-domain/src/main/java/com/jeeklee/loft/studio/domain/model/studio/Studio.java)
3. [StudioAllocationService](studio-app/src/main/java/com/jeeklee/loft/studio/application/service/StudioAllocationService.java)
4. [DirectoryEvents](studio-api/src/main/java/com/jeeklee/loft/studio/api/event/DirectoryEvents.java)
5. [StudioEventService](studio-app/src/main/java/com/jeeklee/loft/studio/application/service/StudioEventService.java)

빌드·검증은 [Server README](../../README.md)을 참조하세요.
