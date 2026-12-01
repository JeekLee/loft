# notification — 알림함과 읽음

사용자는 친구 신청·쪽지·작업실 결과·친구 공연 소식을 알림함에서 확인합니다. 이 context는 알림을 모아 저장하고 읽음 상태와 수신 설정을 관리하며 열린 탭에 변경을 전달합니다.

![작업실 결과·친구·쪽지 알림](../../../../docs/assets/readme/notifications.webp)

## 도메인 모델

주요 모델: [Notification](notification-domain/src/main/java/com/jeeklee/loft/notification/domain/model/notification/Notification.java) · [NotificationId](notification-domain/src/main/java/com/jeeklee/loft/notification/domain/model/notification/NotificationId.java) · [NotificationKind](notification-domain/src/main/java/com/jeeklee/loft/notification/domain/model/notification/NotificationKind.java) · [NotificationPayload](notification-domain/src/main/java/com/jeeklee/loft/notification/domain/model/notification/NotificationPayload.java). 아래 연결은 모델의 포함·ID 참조 관계이며 DB 외래 키를 뜻하지 않습니다.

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

주요 불변식: 알림 kind와 payload 종류가 맞아야 합니다. 읽지 않은 쪽지는 같은 대화의 알림에 합칠 수 있고 읽음 경계를 넘는 지연 이벤트는 별도로 판단합니다. 중복 전달 receipt와 recipient 잠금이 수량 증가·읽음 경쟁을 다룹니다.

## HTTP 계약

[OpenAPI](../../runnable/server/openapi/loft-api.json)의 공개 operation 요약입니다. 파라미터·응답·오류는 해당 계약과 `notification-api`의 API interface에서 확인합니다. `/api/admin/**`는 관리자용입니다.

| 메서드 | 경로 | 목적 | 호출자 | operationId |
|---|---|---|---|---|
| `GET` | `/api/me/notification-preferences` | 알림 설정 조회 | user | `getNotificationPreferences` |
| `PUT` | `/api/me/notification-preferences` | 알림 설정 변경 | user | `updateNotificationPreferences` |
| `GET` | `/api/me/notifications` | 알림함 조회 | user | `getNotifications` |
| `POST` | `/api/me/notifications/read` | 알림함 읽음 처리 | user | `readNotifications` |

소유권·입장 여부 등 추가 업무 권한은 각 operation에서 검사합니다. `user`는 ACCESS 인증 사용자, `TEMP`는 온보딩 중인 사용자입니다.

## 실시간 메시지

`NotificationsChanged`에 전체 항목과 unread count를 실어 보냅니다. 조회·읽음·설정은 HTTP로 처리하며 전용 inbound WS 요청은 없습니다.

| 방향 | protobuf 메시지 | 의미 |
|---|---|---|
| 송신 | `NotificationsChanged` | 알림 항목 전체와 unread count |

wire 정의는 [protocol](../../../../packages/protocol/README.md), 공통 transport는 [support/realtime](../../shared/support/realtime/README.md)를 참조합니다.

## 이벤트

producer가 발행하는 cross-context 사실을 정리합니다. sync in-process는 같은 프로세스에서 직접 호출하며 재시작 후 재전달하지 않습니다. best effort는 메모리 queue를, outbox는 DB 저장과 재시도를 사용합니다.

| 이름 | 발행 시점 | 전달 | 소비자 ID |
|---|---|---|---|
| `notification.view-changed` | 알림 view 변경 커밋 후 | sync in-process | `notification.view-push` |

| 소비하는 사실 | 전달 | 소비자 · 코드 |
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

상세 보장과 계약 검증은 [support/event](../../shared/support/event/README.md) 및 [ADR-0051](../../../../docs/adr/0051-name-based-integration-events.md)을 참조하세요.

## 설계 포인트

### 다른 이름도 같은 줄에 세우기

notification.business group은 대화별 message-sent와 conversation-read의 순서를 함께 검사합니다. 하나의 handler가 FAILED이면 같은 key의 뒤 항목이 기다리지만 다른 사용자·대화는 계속 처리할 수 있습니다. ([ADR-0051](../../../../docs/adr/0051-name-based-integration-events.md))

### 읽음보다 늦게 온 사실

이벤트 발행과 소비 사이에 사용자가 알림을 읽을 수 있습니다. producer transaction snapshot과 읽음 경계를 저장해 지연 메시지가 읽은 알림을 잘못 미읽음으로 바꾸거나 수량을 중복 증가시키지 않게 합니다. ([ADR-0051](../../../../docs/adr/0051-name-based-integration-events.md))

### 공연 소식은 현재 상태 중심

공연 사실은 재시작 뒤 replay하지 않는 best effort입니다. social presence 시도가 끝난 뒤 알림을 만들며 epoch·버전과 boot sweep으로 끝난 공연 알림을 정리합니다. ([ADR-0031](../../../../docs/adr/0031-friend-perform-alerts.md))

## 하위 모듈

| 모듈 | 책임 |
|---|---|
| [notification-api](notification-api) | HTTP·실시간·이벤트 입력, primitive 내부 API, 자기 app 호출 |
| [notification-app](notification-app) | 유스케이스·트랜잭션·입출력 포트 |
| [notification-domain](notification-domain) | 모델·불변식·도메인 규칙 |
| [notification-infra](notification-infra) | 저장·외부 서비스·다른 BC 호출·출력 adapter |

의존 규칙은 [Context Map](../../../../docs/CONTEXT_MAP.md)을 따릅니다.

## 코드 읽기 시작점

1. [NotificationsController](notification-api/src/main/java/com/jeeklee/loft/notification/api/controller/NotificationsController.java)
2. [BusinessNotificationEvents](notification-api/src/main/java/com/jeeklee/loft/notification/api/event/BusinessNotificationEvents.java)
3. [BusinessNotifications](notification-app/src/main/java/com/jeeklee/loft/notification/application/service/BusinessNotifications.java)
4. [Notification](notification-domain/src/main/java/com/jeeklee/loft/notification/domain/model/notification/Notification.java)
5. [NotificationChangePushes](notification-infra/src/main/java/com/jeeklee/loft/notification/infrastructure/external/realtime/NotificationChangePushes.java)

빌드·검증은 [Server README](../../README.md)을 참조하세요.
