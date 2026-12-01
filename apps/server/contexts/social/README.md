# social — 친구·쪽지·차단

친구 맺기, 친구 작업실 방문, 개인 쪽지를 담당합니다. 사용자는 친구 신청·쪽지 수신 범위를 정하고 다른 사용자를 차단할 수 있습니다.

![가상 친구와 나누는 쪽지](../../../../docs/assets/readme/social.webp)

## 도메인 모델

주요 클래스: [FriendRequest](social-domain/src/main/java/com/jeeklee/loft/social/domain/model/request/FriendRequest.java) · [Conversation](social-domain/src/main/java/com/jeeklee/loft/social/domain/model/conversation/Conversation.java) · [ConversationPair](social-domain/src/main/java/com/jeeklee/loft/social/domain/model/conversation/ConversationPair.java) · [Message](social-domain/src/main/java/com/jeeklee/loft/social/domain/model/message/Message.java) · [Block](social-domain/src/main/java/com/jeeklee/loft/social/domain/model/block/Block.java).

다이어그램의 연결선은 포함 관계와 ID 참조이며 DB FK가 아닙니다.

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

불변식:

- 순서 없는 사용자 쌍마다 대화는 하나. 첫 메시지를 보낼 때 생성
- 친구 신청 방향과 차단 방향은 각각 보존
- 친구 관계 변경과 신청 정리는 기존 전역 social lock으로 직렬화

친구 신청 record와 친구 관계의 생성·삭제 흐름입니다. 수락하면 신청에 ACCEPTED를 저장하는 대신 친구 관계를 만듭니다.

```mermaid
stateDiagram-v2
[*] --> PENDING : 친구 신청
PENDING --> DECLINED : 거절
PENDING --> FriendRelation : 수락 또는 상호 신청
PENDING --> [*] : 취소
FriendRelation --> [*] : 친구 해제
```

## HTTP API

공개 operation 목록입니다. 파라미터·응답·오류 형식은 [OpenAPI](../../runnable/server/openapi/loft-api.json)와 `social-api`의 API interface에 있습니다. `/api/admin/**`는 관리자 전용입니다.

| Method | Path | 설명 | 호출자 | operationId |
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

호출자의 `user`는 ACCESS token으로 인증된 사용자, `TEMP`는 온보딩 중인 사용자입니다. 소유권이나 입장 여부 같은 권한은 operation마다 따로 검사합니다.

## WebSocket 메시지

커밋 후 해당 사용자의 탭에 `FriendsChanged`, `MessagesChanged`를 보냅니다. inbound WebSocket 메시지는 없고, 변경은 모두 HTTP로 합니다.

| 방향 | 메시지 | 설명 |
|---|---|---|
| 송신 | `FriendsChanged` | 친구 목록·신청 상태 갱신 |
| 송신 | `MessagesChanged` | 대화·쪽지·읽음·가림 변경 |

메시지 정의는 [protocol](../../../../packages/protocol/README.md), transport는 [support/realtime](../../shared/support/realtime/README.md)에 있습니다.

## 이벤트

다른 context와 주고받는 integration event입니다. 전달 방식은 세 가지입니다.

- sync in-process: 같은 프로세스에서 consumer를 직접 호출. 재시작 후 재전달 없음
- best effort: 메모리 queue
- outbox: DB에 저장하고 실패 시 재시도

| 발행 이벤트 | 시점 | 전달 | consumer ID |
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

| 구독 이벤트 | 전달 | consumer |
|---|---|---|
| `identity.user-deleted-cleanup` | sync in-process | [social.blocks-deleted](social-api/src/main/java/com/jeeklee/loft/social/api/event/BlockAccountDeletionCleanup.java) |
| `identity.user-deleted-cleanup` | sync in-process | [social.account-deleted](social-api/src/main/java/com/jeeklee/loft/social/api/event/SocialAccountDeletionCleanup.java) |
| `identity.user-deleted-cleanup` | sync in-process | [social.messages-deleted](social-api/src/main/java/com/jeeklee/loft/social/api/event/MessageAccountDeletionCleanup.java) |
| `social.friends-changed` | sync in-process | [social.friends-push](social-api/src/main/java/com/jeeklee/loft/social/api/event/SocialPushEvents.java) |
| `social.messages-changed` | sync in-process | [social.messages-push](social-api/src/main/java/com/jeeklee/loft/social/api/event/SocialPushEvents.java) |
| `world.stage-began` | best effort | [social.stage-began](social-api/src/main/java/com/jeeklee/loft/social/api/event/PerformPresenceListener.java) |
| `world.stage-ended` | best effort | [social.stage-ended](social-api/src/main/java/com/jeeklee/loft/social/api/event/PerformPresenceListener.java) |

전달 보장과 계약 검증은 [support/event](../../shared/support/event/README.md)와 [ADR-0051](../../../../docs/adr/0051-name-based-integration-events.md)에 정리했습니다.

## 설계

### 친구·쪽지·차단을 한 context에 둔 이유

친구·쪽지·차단은 서로의 정책을 자주 확인하므로 social 하나에 둡니다. 차단은 양방향 효과를 world에 전달하지만, 상대 아바타 자체를 숨기지는 않습니다. ([ADR-0033](../../../../docs/adr/0033-social-absorbs-message-and-blocks.md))

### Outbox와 알림 실패

관계·쪽지 변경과 outbox 기록을 한 트랜잭션에 저장합니다. 알림 생성이 실패해도 원래 송신은 rollback하지 않고 delivery만 재시도합니다. 대화별 송신·읽음 순서와 친구 관계 전체의 순서는 따로 보장합니다. ([ADR-0051](../../../../docs/adr/0051-name-based-integration-events.md))

### 대화 lifecycle

사용자 쌍의 대화는 첫 송신 때 만들고, 메시지·읽음·알림의 경계를 나눕니다. 탈퇴나 redaction 후 늦게 도착한 이벤트가 삭제된 내용을 되살리지 않도록 notification도 별도 fence를 씁니다. ([ADR-0030](../../../../docs/adr/0030-message-bc.md))

## 모듈 구조

| 모듈 | 역할 |
|---|---|
| [social-api](social-api) | Controller·WebSocket handler·event listener, primitive 타입의 internal API. 자기 app을 호출 |
| [social-app](social-app) | Use case, transaction, inbound/outbound port |
| [social-domain](social-domain) | Domain model과 불변식 |
| [social-infra](social-infra) | Persistence, 외부 서비스, 다른 BC 호출을 맡는 outbound adapter |

모듈 간 의존 규칙은 [Context Map](../../../../docs/CONTEXT_MAP.md)을 따릅니다.

## 주요 클래스

1. [FriendsController](social-api/src/main/java/com/jeeklee/loft/social/api/controller/FriendsController.java)
2. [SocialTransactions](social-app/src/main/java/com/jeeklee/loft/social/application/service/SocialTransactions.java)
3. [MessageService](social-app/src/main/java/com/jeeklee/loft/social/application/service/MessageService.java)
4. [OutboxIntegrationEvents](social-infra/src/main/java/com/jeeklee/loft/social/infrastructure/external/event/OutboxIntegrationEvents.java)
5. [SocialPushEvents](social-api/src/main/java/com/jeeklee/loft/social/api/event/SocialPushEvents.java)

빌드와 테스트 명령은 [Server README](../../README.md)에 있습니다.
