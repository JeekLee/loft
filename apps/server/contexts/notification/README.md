# notification — 알림함

친구 신청·쪽지·작업실 결과·친구 공연 소식을 알림함에 저장합니다. 읽음 상태와 수신 설정을 관리하고, 알림이 바뀌면 열려 있는 탭에 push합니다.

![작업실 결과·친구·쪽지 알림](../../../../docs/assets/readme/notifications.webp)

## 도메인 모델

주요 클래스: [Notification](notification-domain/src/main/java/com/jeeklee/loft/notification/domain/model/notification/Notification.java) · [NotificationId](notification-domain/src/main/java/com/jeeklee/loft/notification/domain/model/notification/NotificationId.java) · [NotificationKind](notification-domain/src/main/java/com/jeeklee/loft/notification/domain/model/notification/NotificationKind.java) · [NotificationPayload](notification-domain/src/main/java/com/jeeklee/loft/notification/domain/model/notification/NotificationPayload.java).

다이어그램의 연결선은 포함 관계와 ID 참조이며 DB FK가 아닙니다.

```mermaid
classDiagram
    Notification *-- NotificationId
    Notification --> NotificationKind
    Notification *-- NotificationPayload
    class Notification {
        UserId recipient
        NotificationKind kind
        String dedupeKey
        Instant readAt
    }
```

불변식:

- 알림 kind와 payload 타입이 일치해야 함
- 읽지 않은 쪽지 알림은 같은 대화끼리 합칠 수 있음. 읽음 경계를 넘어 늦게 온 이벤트는 따로 판단
- 중복 전달 receipt와 recipient lock으로 count 증가와 읽음 처리의 경합을 막음

## HTTP API

공개 operation 목록입니다. 파라미터·응답·오류 형식은 [OpenAPI](../../runnable/server/openapi/loft-api.json)와 `notification-api`의 API interface에 있습니다. `/api/admin/**`는 관리자 전용입니다.

| Method | Path | 설명 | 호출자 | operationId |
|---|---|---|---|---|
| `GET` | `/api/me/notification-preferences` | 알림 설정 조회 | user | `getNotificationPreferences` |
| `PUT` | `/api/me/notification-preferences` | 알림 설정 변경 | user | `updateNotificationPreferences` |
| `GET` | `/api/me/notifications` | 알림함 조회 | user | `getNotifications` |
| `POST` | `/api/me/notifications/read` | 알림함 읽음 처리 | user | `readNotifications` |

호출자의 `user`는 ACCESS token으로 인증된 사용자, `TEMP`는 온보딩 중인 사용자입니다. 소유권이나 입장 여부 같은 권한은 operation마다 따로 검사합니다.

## WebSocket 메시지

`NotificationsChanged`로 전체 항목과 unread count를 보냅니다. 조회·읽음·설정은 HTTP로 처리하고, inbound WebSocket 메시지는 없습니다.

| 방향 | 메시지 | 설명 |
|---|---|---|
| 송신 | `NotificationsChanged` | 알림 항목 전체와 unread count |

메시지 정의는 [protocol](../../../../packages/protocol/README.md), transport는 [support/realtime](../../shared/support/realtime/README.md)에 있습니다.

## 이벤트

다른 context와 주고받는 integration event입니다. 전달 방식은 세 가지입니다.

- sync in-process: 같은 프로세스에서 consumer를 직접 호출. 재시작 후 재전달 없음
- best effort: 메모리 queue
- outbox: DB에 저장하고 실패 시 재시도

| 발행 이벤트 | 시점 | 전달 | consumer ID |
|---|---|---|---|
| `notification.view-changed` | 알림 view 변경 커밋 후 | sync in-process | `notification.view-push` |

| 구독 이벤트 | 전달 | consumer |
|---|---|---|
| `identity.user-deleted-cleanup` | sync in-process | [notification.user-deleted](notification-api/src/main/java/com/jeeklee/loft/notification/api/event/NotificationAccountDeletionCleanup.java) |
| `world.stage-began` | best effort | [notification.stage-began](notification-api/src/main/java/com/jeeklee/loft/notification/api/event/PerformNotificationSource.java) |
| `world.stage-ended` | best effort | [notification.stage-ended](notification-api/src/main/java/com/jeeklee/loft/notification/api/event/PerformNotificationSource.java) |
| `social.friend-request-sent` | outbox | [notification.friend-request-sent](notification-api/src/main/java/com/jeeklee/loft/notification/api/event/BusinessNotificationEvents.java) |
| `social.friend-request-accepted` | outbox | [notification.friend-request-accepted](notification-api/src/main/java/com/jeeklee/loft/notification/api/event/BusinessNotificationEvents.java) |
| `social.friend-request-closed` | outbox | [notification.friend-request-closed](notification-api/src/main/java/com/jeeklee/loft/notification/api/event/BusinessNotificationEvents.java) |
| `social.friendship-ended` | outbox | [notification.friendship-ended](notification-api/src/main/java/com/jeeklee/loft/notification/api/event/BusinessNotificationEvents.java) |
| `social.message-sent` | outbox | [notification.message-sent](notification-api/src/main/java/com/jeeklee/loft/notification/api/event/BusinessNotificationEvents.java) |
| `social.conversation-read` | outbox | [notification.conversation-read](notification-api/src/main/java/com/jeeklee/loft/notification/api/event/BusinessNotificationEvents.java) |
| `social.messages-forgotten` | outbox | [notification.messages-forgotten](notification-api/src/main/java/com/jeeklee/loft/notification/api/event/BusinessNotificationEvents.java) |
| `social.messages-redacted` | outbox | [notification.messages-redacted](notification-api/src/main/java/com/jeeklee/loft/notification/api/event/BusinessNotificationEvents.java) |
| `studio.application-approved` | outbox | [notification.application-approved](notification-api/src/main/java/com/jeeklee/loft/notification/api/event/BusinessNotificationEvents.java) |
| `studio.application-rejected` | outbox | [notification.application-rejected](notification-api/src/main/java/com/jeeklee/loft/notification/api/event/BusinessNotificationEvents.java) |
| `studio.revoked` | outbox | [notification.studio-revoked](notification-api/src/main/java/com/jeeklee/loft/notification/api/event/BusinessNotificationEvents.java) |
| `notification.view-changed` | sync in-process | [notification.view-push](notification-api/src/main/java/com/jeeklee/loft/notification/api/event/NotificationPushEvents.java) |

전달 보장과 계약 검증은 [support/event](../../shared/support/event/README.md)와 [ADR-0051](../../../../docs/adr/0051-name-based-integration-events.md)에 정리했습니다.

## 설계

### Consumer group과 처리 순서

`notification.business` consumer group은 대화별로 `message-sent`와 `conversation-read`의 순서를 함께 맞춥니다. handler 하나가 FAILED가 되면 같은 key의 뒤 항목은 대기하지만, 다른 사용자·대화는 계속 처리됩니다. ([ADR-0051](../../../../docs/adr/0051-name-based-integration-events.md))

### 읽은 뒤에 도착한 이벤트

이벤트 발행과 소비 사이에 사용자가 알림을 읽을 수 있습니다. producer transaction snapshot과 읽음 경계를 저장해 두고, 늦게 온 메시지가 읽은 알림을 unread로 되돌리거나 count를 두 번 올리지 않게 합니다. ([ADR-0051](../../../../docs/adr/0051-name-based-integration-events.md))

### 친구 공연 알림

공연 이벤트는 재시작 후 replay하지 않는 best effort입니다. social presence 처리를 시도한 뒤 알림을 만들고, epoch·version과 boot sweep으로 끝난 공연의 알림을 정리합니다. ([ADR-0031](../../../../docs/adr/0031-friend-perform-alerts.md))

## 모듈 구조

| 모듈 | 역할 |
|---|---|
| [notification-api](notification-api) | Controller·WebSocket handler·event listener, primitive 타입의 internal API. 자기 app을 호출 |
| [notification-app](notification-app) | Use case, transaction, inbound/outbound port |
| [notification-domain](notification-domain) | Domain model과 불변식 |
| [notification-infra](notification-infra) | Persistence, 외부 서비스, 다른 BC 호출을 맡는 outbound adapter |

모듈 간 의존 규칙은 [Context Map](../../../../docs/CONTEXT_MAP.md)을 따릅니다.

## 주요 클래스

1. [NotificationsController](notification-api/src/main/java/com/jeeklee/loft/notification/api/controller/NotificationsController.java)
2. [BusinessNotificationEvents](notification-api/src/main/java/com/jeeklee/loft/notification/api/event/BusinessNotificationEvents.java)
3. [BusinessNotifications](notification-app/src/main/java/com/jeeklee/loft/notification/application/service/BusinessNotifications.java)
4. [Notification](notification-domain/src/main/java/com/jeeklee/loft/notification/domain/model/notification/Notification.java)
5. [NotificationChangePushes](notification-infra/src/main/java/com/jeeklee/loft/notification/infrastructure/external/realtime/NotificationChangePushes.java)

빌드와 테스트 명령은 [Server README](../../README.md)에 있습니다.
