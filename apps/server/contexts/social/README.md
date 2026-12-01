# social — 관계와 개인 대화

친구를 맺고 작업실을 방문하거나 개인 쪽지를 주고받는 기능을 담당합니다. 사용자는 친구·쪽지 수신 범위를 정하고 다른 사용자를 차단할 수 있습니다.

![가상 친구와 나누는 쪽지](../../../../docs/assets/readme/social.webp)

## 도메인 모델

주요 모델: [FriendRequest](social-domain/src/main/java/com/jeeklee/loft/social/domain/model/request/FriendRequest.java) · [Conversation](social-domain/src/main/java/com/jeeklee/loft/social/domain/model/conversation/Conversation.java) · [ConversationPair](social-domain/src/main/java/com/jeeklee/loft/social/domain/model/conversation/ConversationPair.java) · [Message](social-domain/src/main/java/com/jeeklee/loft/social/domain/model/message/Message.java) · [Block](social-domain/src/main/java/com/jeeklee/loft/social/domain/model/block/Block.java). 아래 연결은 모델의 포함·ID 참조 관계이며 DB 외래 키를 뜻하지 않습니다.

```mermaid
classDiagram
    Conversation *-- ConversationPair
    Conversation --> Message : conversationId
    FriendRequest --> UserId : requester / addressee
    Block --> UserId : blocker / blocked
    class FriendRequest {
        UserId requester
        UserId addressee
        Status status
    }
    class Conversation {
        ConversationPair pair
        MessageId lastMessageId
    }
    class Message {
        MessageBody body
    }
    class Block {
        UserId blocker
        UserId blocked
    }
```

주요 불변식: 하나의 순서 없는 사용자 쌍에 대화 하나만 존재하며 최초 송신 때 생성합니다. 신청 방향과 차단 방향은 별도로 보존합니다. 친구 관계 변경과 신청 정리는 기존 전역 social 잠금으로 직렬화합니다.

신청 record와 관계 생성·삭제의 흐름입니다. 수락은 신청의 ACCEPTED enum 저장이 아니라 관계 생성으로 이어집니다.

```mermaid
stateDiagram-v2
[*] --> PENDING : 친구 신청
PENDING --> DECLINED : 거절
PENDING --> FriendRelation : 수락 또는 상호 신청
PENDING --> [*] : 취소
FriendRelation --> [*] : 친구 해제
```

## HTTP 계약

[OpenAPI](../../runnable/server/openapi/loft-api.json)의 공개 operation 요약입니다. 파라미터·응답·오류는 해당 계약과 `social-api`의 API interface에서 확인합니다. `/api/admin/**`는 관리자용입니다.

| 메서드 | 경로 | 목적 | 호출자 | operationId |
|---|---|---|---|---|
| `GET` | `/api/friends` | 친구 조회 | user | `getFriends` |
| `POST` | `/api/friends/requests` | 친구 신청 | user | `requestFriend` |
| `DELETE` | `/api/friends/requests/{userId}` | 친구 신청 취소 | user | `cancelFriendRequest` |
| `POST` | `/api/friends/requests/{userId}/accept` | 친구 신청 수락 | user | `acceptFriendRequest` |
| `POST` | `/api/friends/requests/{userId}/decline` | 친구 신청 거절 | user | `declineFriendRequest` |
| `DELETE` | `/api/friends/{userId}` | 친구 관계 해제 | user | `unfriend` |
| `GET` | `/api/me/blocks` | 차단 목록 조회 | user | `listBlocks` |
| `DELETE` | `/api/me/blocks/{userId}` | 차단 해제 | user | `unblockUser` |
| `PUT` | `/api/me/blocks/{userId}` | 차단 등록 | user | `blockUser` |
| `GET` | `/api/me/conversations` | 대화 조회 | user | `getConversations` |
| `GET` | `/api/me/conversations/with/{userId}` | 대화 조회 | user | `getConversationWithUser` |
| `GET` | `/api/me/conversations/{id}/messages` | 대화 쪽지 조회 | user | `getConversationMessages` |
| `POST` | `/api/me/conversations/{id}/read` | 대화 읽음 처리 | user | `readConversation` |
| `GET` | `/api/me/friend-settings` | 친구 설정 조회 | user | `getFriendSettings` |
| `PUT` | `/api/me/friend-settings` | 친구 설정 설정 | user | `putFriendSettings` |
| `GET` | `/api/me/message-settings` | 쪽지 설정 조회 | user | `getMessageSettings` |
| `PUT` | `/api/me/message-settings` | 쪽지 설정 설정 | user | `putMessageSettings` |
| `POST` | `/api/me/messages` | 쪽지 보내기 | user | `sendMessage` |
| `POST` | `/api/me/messages/{id}/report` | 쪽지 신고 | user | `reportMessage` |
| `GET` | `/api/messages/recipients` | 쪽지 수신자 검색 | user | `findMessageRecipient` |

소유권·입장 여부 등 추가 업무 권한은 각 operation에서 검사합니다. `user`는 ACCESS 인증 사용자, `TEMP`는 온보딩 중인 사용자입니다.

## 실시간 메시지

`FriendsChanged`, `MessagesChanged`를 커밋 이후 해당 사용자 탭에 보냅니다. 전용 inbound WS 요청은 없으며 변경은 HTTP로 수행합니다.

| 방향 | protobuf 메시지 | 의미 |
|---|---|---|
| 송신 | `FriendsChanged` | 친구 목록·신청 상태 갱신 |
| 송신 | `MessagesChanged` | 대화·쪽지·읽음·가림 변경 |

wire 정의는 [protocol](../../../../packages/protocol/README.md), 공통 transport는 [support/realtime](../../shared/support/realtime/README.md)를 참조합니다.

## 이벤트

producer가 발행하는 cross-context 사실을 정리합니다. sync in-process는 같은 프로세스에서 직접 호출하며 재시작 후 재전달하지 않습니다. best effort는 메모리 queue를, outbox는 DB 저장과 재시도를 사용합니다.

| 이름 | 발행 시점 | 전달 | 소비자 ID |
|---|---|---|---|
| `social.friend-request-sent` | 친구 신청과 같은 DB 트랜잭션 | outbox | `notification.friend-request-sent` |
| `social.friend-request-accepted` | 친구 수락과 같은 DB 트랜잭션 | outbox | `notification.friend-request-accepted` |
| `social.friend-request-closed` | 신청 종료와 같은 DB 트랜잭션 | outbox | `notification.friend-request-closed` |
| `social.friendship-ended` | 친구 관계 종료와 같은 DB 트랜잭션 | outbox | `notification.friendship-ended` |
| `social.message-sent` | 쪽지 저장과 같은 DB 트랜잭션 | outbox | `notification.message-sent` |
| `social.conversation-read` | 대화 읽음과 같은 DB 트랜잭션 | outbox | `notification.conversation-read` |
| `social.messages-redacted` | 쪽지 내용 가림과 같은 DB 트랜잭션 | outbox | `notification.messages-redacted` |
| `social.messages-forgotten` | 쪽지 탈퇴 정리와 같은 DB 트랜잭션 | outbox | `notification.messages-forgotten` |
| `social.friends-changed` | 친구 화면 변경 커밋 후 | sync in-process | `social.friends-push` |
| `social.messages-changed` | 쪽지 화면 변경 커밋 후 | sync in-process | `social.messages-push` |
| `social.user-blocked` | 차단 저장 커밋 후 | sync in-process | `world.user-blocked` |
| `social.user-unblocked` | 차단 해제 커밋 후 | sync in-process | `world.user-unblocked` |

| 소비하는 사실 | 전달 | 소비자 · 코드 |
|---|---|---|
| `identity.user-deleted-cleanup` | sync in-process | [social.blocks-deleted](social-api/src/main/java/com/jeeklee/loft/social/api/event/BlockAccountDeletionCleanup.java) |
| `identity.user-deleted-cleanup` | sync in-process | [social.account-deleted](social-api/src/main/java/com/jeeklee/loft/social/api/event/SocialAccountDeletionCleanup.java) |
| `identity.user-deleted-cleanup` | sync in-process | [social.messages-deleted](social-api/src/main/java/com/jeeklee/loft/social/api/event/MessageAccountDeletionCleanup.java) |
| `social.friends-changed` | sync in-process | [social.friends-push](social-api/src/main/java/com/jeeklee/loft/social/api/event/SocialPushEvents.java) |
| `social.messages-changed` | sync in-process | [social.messages-push](social-api/src/main/java/com/jeeklee/loft/social/api/event/SocialPushEvents.java) |
| `world.stage-began` | best effort | [social.stage-began](social-api/src/main/java/com/jeeklee/loft/social/api/event/PerformPresenceListener.java) |
| `world.stage-ended` | best effort | [social.stage-ended](social-api/src/main/java/com/jeeklee/loft/social/api/event/PerformPresenceListener.java) |

상세 보장과 계약 검증은 [support/event](../../shared/support/event/README.md) 및 [ADR-0051](../../../../docs/adr/0051-name-based-integration-events.md)을 참조합니다.

## 설계 포인트

### 관계를 한 경계에 모으기

친구·쪽지·차단은 서로의 정책을 자주 확인하므로 social 안에서 다룹니다. 차단의 양방향 효과를 world에 전달하지만 다른 사용자의 아바타 자체를 숨기지는 않습니다. ([ADR-0033](../../../../docs/adr/0033-social-absorbs-message-and-blocks.md))

### 업무 성공과 알림 실패의 분리

관계·쪽지 변경과 outbox 기록을 한 트랜잭션에 저장합니다. 알림 생성 실패는 원래 송신을 되돌리지 않고 delivery를 재시도합니다. 대화별 송신·읽음 순서와 전체 친구 관계 순서를 따로 보존합니다. ([ADR-0051](../../../../docs/adr/0051-name-based-integration-events.md))

### 개인 대화의 수명

사용자 쌍의 대화를 첫 송신에 생성하고 메시지·읽음·알림의 경계를 분리합니다. 탈퇴·redaction 뒤 늦게 도착한 이벤트가 삭제한 내용을 되살리지 않도록 notification도 별도 fence를 사용합니다. ([ADR-0030](../../../../docs/adr/0030-message-bc.md))

## 하위 모듈

| 모듈 | 책임 |
|---|---|
| [social-api](social-api) | HTTP·실시간·이벤트 입력, primitive 내부 API, 자기 app 호출 |
| [social-app](social-app) | 유스케이스·트랜잭션·입출력 포트 |
| [social-domain](social-domain) | 모델·불변식·도메인 규칙 |
| [social-infra](social-infra) | 저장·외부 서비스·다른 BC 호출·출력 adapter |

의존 규칙은 [Context Map](../../../../docs/CONTEXT_MAP.md)을 따릅니다.

## 코드 읽기 시작점

1. [FriendsController](social-api/src/main/java/com/jeeklee/loft/social/api/controller/FriendsController.java)
2. [SocialTransactions](social-app/src/main/java/com/jeeklee/loft/social/application/service/SocialTransactions.java)
3. [MessageService](social-app/src/main/java/com/jeeklee/loft/social/application/service/MessageService.java)
4. [OutboxIntegrationEvents](social-infra/src/main/java/com/jeeklee/loft/social/infrastructure/external/event/OutboxIntegrationEvents.java)
5. [SocialPushEvents](social-api/src/main/java/com/jeeklee/loft/social/api/event/SocialPushEvents.java)

빌드·검증은 [Server README](../../README.md)을 참조합니다.
