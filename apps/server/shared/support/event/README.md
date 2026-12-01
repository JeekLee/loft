# Named integration events

producer의 Java class를 공유하지 않고 event name·schema version·JSON으로 연결합니다. producer는 자기 app 포트를 호출하고 infra가 `IntegrationEventPublisher`로 발행합니다. 소비자는 자기 `api.event`의 `@IntegrationEventListener`와 독립 subset record를 등록합니다. BC나 protobuf에 의존하지 않습니다.

## 세 가지 전달 경로

| 경로 | 저장·실행 | 사용 예 |
|---|---|---|
| Durable `publish` / `publishAll` | 기존 business transaction에 outbox·delivery 저장, 커밋 후 독립 delivery transaction | social/studio → notification business fact, identity account-deleted |
| `publishBestEffort` | bounded 메모리 queue, transaction 안에서는 커밋 후 실행, 재시작 replay 없음 | world stage 사실 |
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

`publish`는 MANDATORY transaction입니다. event와 fanout row가 업무 변경과 함께 커밋됩니다. dispatcher는 after-commit wakeup과 250 ms poll을 사용합니다. claim은 `FOR UPDATE SKIP LOCKED`, lease와 fencing token을 사용하고 handler 실행은 delivery row lock으로 보호합니다. receipt·소비자 DB 작업·완료 표시는 한 transaction에 참여합니다. 기본 재시도는 jitter backoff, 최대 12회이며 FAILED는 보존합니다. 외부 side effect의 exactly once는 보장하지 않습니다.

ordering key는 모든 event name에 걸쳐 sequence를 배정합니다. 기본 FIFO는 consumer별이며 같은 `group`에 속한 여러 named consumer는 한 key의 앞선 delivery가 완료될 때까지 기다립니다. `notification.business`가 쪽지 송신·읽음과 친구 관계·작업실 결과의 순서를 보존합니다. 한 key의 FAILED는 뒤를 막지만 다른 key와 consumer는 진행할 수 있습니다.

best effort의 `after`는 같은 name/version의 consumer 선행 조건입니다. world stage 처리에서 social presence가 끝난 뒤 notification을 호출합니다. 동기 bridge는 원래의 before/after commit·fallback·실패 전파 정책을 유지합니다. 이 경로들에 durable receipt나 crash replay를 가정하지 않습니다.

## 계약·운영

[testFixtures contract checker](src/testFixtures/java/com/jeeklee/loft/shared/support/event/contract/IntegrationEventContracts.java)는 producer manifest와 consumer subset을 비교하고 실제 decoder로 sample을 읽습니다. consumer ID는 영속 식별자입니다. 이름·group을 재할당하지 않으며 breaking schema는 새 version과 backlog drain이 필요합니다.

`loft.events.*`가 dispatcher, lease, backoff, retention을 설정합니다. FAILED·미해결 consumer·오래된 pending은 health/readiness에 영향을 줍니다. 완전히 완료된 event/delivery는 기본 7일, receipt는 관련 retained event가 사라진 뒤 30일 기준으로 정리합니다. FAILED·pending은 자동 삭제하지 않습니다. redelivery는 기존 event/consumer를 유지하는 내부 audited operation이며 HTTP endpoint는 없습니다.

코드: [src/main](src/main) · [Gradle](build.gradle.kts). 서버에서 `./gradlew :shared:support:event:test :shared:support:event:integrationTest`를 실행합니다(Docker 필요). 일반 runnable integration tests는 DB cleanup과 poller의 충돌을 피하도록 dispatcher를 기본 비활성화하며 durable delivery 테스트만 명시적으로 켭니다.

상세 계약·11개 business fact catalog·rollback 제약은 [ADR-0051](../../../../../docs/adr/0051-name-based-integration-events.md), 입력 소유권은 [ADR-0052](../../../../../docs/adr/0052-realtime-transport-and-envelope-registry.md), 전체 모듈 경계는 [Shared README](../../README.md)를 참조합니다.

## Consumer group의 FIFO

같은 대화의 쪽지 송신과 읽음은 이벤트 이름이 달라도 순서를 보존해야 합니다. group은 여러 named handler를 하나의 ordering domain으로 묶습니다. 다음은 같은 key의 앞 delivery가 완료되어야 뒤 delivery를 claim할 수 있는 구조입니다.

```mermaid
flowchart LR
    S["social.message-sent · seq 1"] --> G["notification.business / conversation key"]
    R["social.conversation-read · seq 2"] --> G
    G --> D1["sent delivery"]
    D1 -->|COMPLETED| D2["read delivery"]
    D1 -->|"RETRY / FAILED"| Wait["같은 key 뒤 항목 대기"]
    Other["다른 key"] --> Independent["독립 진행"]
```

group은 consumer ID를 대체하지 않습니다. 각 handler는 고유 ID와 name/version을 유지하고 receipt도 그대로 사용합니다. 이미 저장한 consumer의 이름·group을 임의로 바꾸면 등록을 거부합니다. [EventStore](src/main/java/com/jeeklee/loft/shared/support/event/EventStore.java)의 claim query가 이전 미완료 delivery를 확인합니다.

## 실패·재시도 수명

전달 상태는 다음처럼 움직입니다. lease는 작업 claim의 유효 기간이고 fencing token은 오래된 worker가 새 claim을 완료한 것처럼 쓰지 못하게 하는 식별자입니다.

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

handler transaction은 delivery row lock과 fence를 확인하고 receipt·업무 쓰기·완료를 함께 커밋합니다. 실패하면 그 transaction을 rollback한 뒤 별도 짧은 transaction에서 다음 시각을 기록합니다. 실제 실행 중 row lock을 가진 handler는 lease가 지났다는 이유만으로 중복 회수하지 않습니다. 등록되지 않은 소비자·지원하지 않는 retained schema도 FAILED와 readiness에 영향을 줍니다.

## Context가 연결하는 방법

다음은 실제 notification consumer의 등록 부분입니다([BusinessNotificationEvents](../../../contexts/notification/notification-api/src/main/java/com/jeeklee/loft/notification/api/event/BusinessNotificationEvents.java) 발췌).

```java
@IntegrationEventListener(
        value = "social.friend-request-sent",
        consumer = "notification.friend-request-sent",
        group = "notification.business")
public void onRequest(Request e, DeliveryContext context) {
```

producer app은 자기 포트를 호출하고 infra가 `IntegrationEventPublisher.publish`를 사용합니다. durable 발행에는 기존 transaction이 필요하며 새 소비자는 등록 이후의 새 발행부터 받습니다. consumer가 DB 쓰기를 다른 transaction·datasource로 분리하거나 직접 외부 요청을 보내면 receipt와 원자적이지 않습니다. 외부 효과는 eventId로 식별한 로컬 job을 저장한 뒤 따로 실행하는 방식이 필요합니다.

## 테스트의 출발점

[ConsumerGroupTest](src/test/java/com/jeeklee/loft/shared/support/event/ConsumerGroupTest.java)는 cross-name FIFO와 격리, [EventStoreIT](src/test/java/com/jeeklee/loft/shared/support/event/EventStoreIT.java)는 DB claim·receipt·lease·redelivery, [EventDispatcherTest](src/test/java/com/jeeklee/loft/shared/support/event/EventDispatcherTest.java)는 실행·재시도 경로를 확인합니다. [StagePrerequisiteTest](src/test/java/com/jeeklee/loft/shared/support/event/StagePrerequisiteTest.java)는 best-effort 선행 소비자의 완료 순서를 검증합니다. runnable의 [IntegrationEventContractTest](../../../runnable/server/src/test/java/com/jeeklee/loft/architecture/IntegrationEventContractTest.java)가 모든 production listener의 subset schema를 producer manifest와 비교합니다.
