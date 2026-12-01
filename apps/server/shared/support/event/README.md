# Named integration events

context 간 이벤트를 producer의 Java class 대신 event name, schema version, JSON으로 주고받습니다.

- producer: 자기 app port를 호출하고, infra가 `IntegrationEventPublisher`로 발행
- consumer: 자기 `api.event`에 `@IntegrationEventListener`와 필요한 필드만 가진 record를 선언

이 module은 BC나 protobuf에 의존하지 않습니다.

## 전달 방식

| 방식 | 저장·실행 | 사용 예 |
|---|---|---|
| Durable `publish` / `publishAll` | 기존 business transaction에 outbox·delivery 저장, 커밋 후 독립 delivery transaction | social/studio → notification business fact, identity account-deleted |
| `publishBestEffort` | bounded 메모리 queue, transaction 안에서는 커밋 후 실행, 재시작 replay 없음 | world stage 이벤트 |
| `InProcessIntegrationEvents` | 등록된 name/JSON listener를 같은 호출 흐름에서 동기 실행 | profile·directory·block·push의 기존 Spring bridge |

## Durable delivery

```mermaid
flowchart LR
    P["Producer transaction"] --> E[(event + deliveries)]
    E --> C["claim · lease / fence"]
    C --> T["REQUIRES_NEW delivery transaction"]
    T --> R["receipt + handler + COMPLETED"]
    T -->|rollback| Retry["backoff → RETRY / FAILED"]
    Retry --> C
```

- `publish`는 MANDATORY transaction에서만 호출할 수 있습니다. event와 fanout row가 업무 변경과 같이 커밋됩니다.
- dispatcher는 after-commit wakeup과 250 ms polling으로 동작합니다.
- claim은 `FOR UPDATE SKIP LOCKED`, lease, fencing token을 쓰고, handler 실행 중에는 delivery row lock을 잡습니다.
- receipt, consumer의 DB 작업, 완료 표시가 한 transaction으로 커밋됩니다.
- 재시도는 jitter backoff로 최대 12회입니다. FAILED row는 삭제하지 않습니다.
- 외부 side effect의 exactly-once는 보장하지 않습니다.

sequence는 event name과 상관없이 ordering key 단위로 매깁니다. 기본 FIFO는 consumer 단위이고, 같은 `group`에 속한 consumer들은 같은 key의 앞 delivery가 끝날 때까지 기다립니다. `notification.business` group이 쪽지 송신·읽음, 친구 관계, 작업실 결과의 순서를 지킵니다. 한 key에서 FAILED가 나면 그 뒤가 막히지만 다른 key와 consumer는 계속 진행합니다.

best effort의 `after`는 같은 name/version 안에서 먼저 끝나야 하는 consumer를 지정합니다. world stage 이벤트는 social presence 처리가 끝난 뒤 notification을 호출합니다. 동기 bridge는 기존의 before/after commit, fallback, 실패 전파 정책을 그대로 따릅니다. best effort와 동기 방식에는 durable receipt나 crash 후 replay가 없습니다.

## 계약 검사와 운영

[testFixtures contract checker](src/testFixtures/java/com/jeeklee/loft/shared/support/event/contract/IntegrationEventContracts.java)는 producer manifest와 consumer record를 비교하고, 실제 decoder로 sample을 읽어 봅니다. consumer ID는 DB에 저장되는 식별자라 이름이나 group을 다른 handler에 다시 쓰지 않습니다. breaking schema 변경에는 새 version과 backlog drain이 필요합니다.

`loft.events.*`에서 dispatcher, lease, backoff, retention을 설정합니다.

- FAILED, 등록되지 않은 consumer, 오래된 pending은 health/readiness에 반영
- 모두 완료된 event/delivery는 기본 7일 후 정리. receipt는 관련 event가 정리된 뒤 30일 후 정리
- FAILED와 pending은 자동 삭제하지 않음
- redelivery는 기존 event/consumer를 그대로 쓰는 내부 audited operation. HTTP endpoint 없음

코드: [src/main](src/main) · [Gradle](build.gradle.kts). 테스트는 `apps/server`에서 `./gradlew :shared:support:event:test :shared:support:event:integrationTest`로 실행합니다(Docker 필요). runnable의 일반 integration test는 DB cleanup과 poller가 충돌하지 않도록 dispatcher를 꺼 두고, durable delivery 테스트에서만 명시적으로 켭니다.

계약 상세, business event 11개 목록, rollback 제약은 [ADR-0051](../../../../../docs/adr/0051-name-based-integration-events.md)에, 입력 소유권은 [ADR-0052](../../../../../docs/adr/0052-realtime-transport-and-envelope-registry.md)에, module 경계는 [Shared README](../../README.md)에 있습니다.

## Consumer group FIFO

같은 대화의 쪽지 송신과 읽음은 이벤트 이름이 달라도 순서가 지켜져야 합니다. group은 여러 handler를 하나의 ordering domain으로 묶습니다. 같은 key의 앞 delivery가 완료되어야 뒤 delivery를 claim할 수 있습니다.

```mermaid
flowchart LR
    S["social.message-sent · seq 1"] --> G["notification.business / conversation key"]
    R["social.conversation-read · seq 2"] --> G
    G --> D1["sent delivery"]
    D1 -->|COMPLETED| D2["read delivery"]
    D1 -->|"RETRY / FAILED"| Wait["같은 key 뒤 항목 대기"]
    Other["다른 key"] --> Independent["독립 진행"]
```

group이 consumer ID를 대신하지는 않습니다. handler마다 고유 ID와 name/version이 있고 receipt도 handler별로 남습니다. 이미 저장된 consumer의 이름이나 group을 바꾸면 등록이 거부됩니다. [EventStore](src/main/java/com/jeeklee/loft/shared/support/event/EventStore.java)의 claim query가 앞선 미완료 delivery를 확인합니다.

## Delivery 상태와 재시도

lease는 claim의 유효 기간이고, fencing token은 lease가 만료된 worker가 새 claim을 완료한 것처럼 쓰지 못하게 막는 식별자입니다.

```mermaid
stateDiagram-v2
    [*] --> PENDING : 업무 transaction commit
    PENDING --> IN_FLIGHT : claim + lease
    RETRY --> IN_FLIGHT : next_attempt_at 도달
    IN_FLIGHT --> COMPLETED : receipt + 업무 + 완료 commit
    IN_FLIGHT --> RETRY : 실패 또는 만료 복구
    IN_FLIGHT --> FAILED : 시도 한도
    FAILED --> RETRY : 감사 기록을 남긴 수동 redelivery
```

handler transaction은 delivery row lock과 fence를 확인한 뒤 receipt, 업무 쓰기, 완료 표시를 한 번에 커밋합니다. 실패하면 rollback하고, 짧은 별도 transaction에서 다음 시도 시각을 기록합니다. row lock을 잡고 실행 중인 handler는 lease가 지났다는 이유만으로 다른 worker가 가져가지 않습니다. 등록되지 않은 consumer나 지원하지 않는 retained schema도 FAILED와 readiness에 반영됩니다.

## 사용 예

notification consumer의 실제 등록 코드입니다([BusinessNotificationEvents](../../../contexts/notification/notification-api/src/main/java/com/jeeklee/loft/notification/api/event/BusinessNotificationEvents.java) 일부).

```java
@IntegrationEventListener(
        value = "social.friend-request-sent",
        consumer = "notification.friend-request-sent",
        group = "notification.business")
public void onRequest(Request e, DeliveryContext context) {
```

producer app은 자기 port를 호출하고, infra가 `IntegrationEventPublisher.publish`를 호출합니다. durable 발행은 진행 중인 transaction 안에서만 가능하고, 새 consumer는 등록 이후 발행된 이벤트부터 받습니다. consumer가 DB 쓰기를 다른 transaction이나 datasource로 분리하거나 외부 요청을 직접 보내면 receipt와 원자적으로 묶이지 않습니다. 외부 호출이 필요하면 eventId로 식별되는 로컬 job을 저장하고 따로 실행해야 합니다.

## 테스트

[ConsumerGroupTest](src/test/java/com/jeeklee/loft/shared/support/event/ConsumerGroupTest.java)는 이름이 다른 이벤트 간 FIFO와 격리를, [EventStoreIT](src/test/java/com/jeeklee/loft/shared/support/event/EventStoreIT.java)는 DB claim·receipt·lease·redelivery를, [EventDispatcherTest](src/test/java/com/jeeklee/loft/shared/support/event/EventDispatcherTest.java)는 실행과 재시도 경로를 테스트합니다. [StagePrerequisiteTest](src/test/java/com/jeeklee/loft/shared/support/event/StagePrerequisiteTest.java)는 best effort에서 선행 consumer가 먼저 끝나는지 검증합니다. runnable의 [IntegrationEventContractTest](../../../runnable/server/src/test/java/com/jeeklee/loft/architecture/IntegrationEventContractTest.java)는 모든 production listener의 record schema를 producer manifest와 비교합니다.
