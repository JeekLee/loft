# Concurrency support

한 사용자의 용량 제한이나 친구 관계 변경처럼 여러 DB row에 걸친 규칙은 동시에 실행되면 깨질 수 있습니다. 이 모듈은 PostgreSQL transaction-scoped advisory lock을 제공해 같은 논리 자원의 변경을 같은 DB 트랜잭션 안에서 직렬화합니다. annotation은 kernel에 두고 실제 AOP·DB 접근은 여기에서 구현합니다.

## 트랜잭션 안에서 잠그기

잠금을 잡는 순서와 해제 시점을 보여 줍니다.

```mermaid
sequenceDiagram
    participant Caller as BC caller
    participant Tx as Transaction interceptor
    participant A as AdvisoryLockAspect
    participant DB as PostgreSQL
    participant Use as Use case
    Caller->>Tx: @Transactional method
    Tx->>DB: begin
    Tx->>A: @AdvisoryLock
    A->>DB: pg_advisory_xact_lock(hash)
    A->>Use: proceed
    Use-->>Tx: result / exception
    Tx->>DB: commit / rollback (자동 lock 해제)
```

[AdvisoryLockConfiguration](src/main/java/com/jeeklee/loft/shared/support/concurrency/AdvisoryLockConfiguration.java)은 transaction interceptor가 lock aspect보다 먼저 진입하도록 order를 정합니다. [PgAdvisoryLocks](src/main/java/com/jeeklee/loft/shared/support/concurrency/PgAdvisoryLocks.java)는 실제 transaction이 없으면 실패합니다. 잠금만을 위한 별도 transaction이나 수동 unlock을 만들지 않습니다.

## Namespace와 다중 잠금 순서

| Namespace | 논리 자원 |
|---|---|
| `UPLOAD_OWNER` | 사용자별 업로드·용량 변경 |
| `SOCIAL` | 친구 관계 변경의 전역 순서 |
| `BLOCK` | 사용자별 차단 변경 |
| `MESSAGE_USER` | 메시지 사용자별 변경 |
| `NOTIFICATION_USER` | 알림 사용자별 쓰기·읽음·삭제 fence |
| `STUDIO_EVENT` | 작업실 모임 관련 변경 |

`namespace.value() + ":" + key`를 PostgreSQL `hashtextextended`로 signed bigint에 대응시킵니다. `lockAll`은 중복 hash를 제거하고 **계산된 signed bigint의 오름차순**으로 획득합니다. 입력 UUID나 문자열의 정렬만으로 대체하지 않습니다. 여러 번 나누어 lock을 잡는 호출자도 일관된 순서를 지켜야 하며 이것만으로 모든 DB deadlock을 없애지는 않습니다.

## Context가 사용하는 방법

다음은 social의 실제 선언입니다([BlockTransactions](../../../contexts/social/social-app/src/main/java/com/jeeklee/loft/social/application/service/BlockTransactions.java) 발췌). app은 kernel annotation만 사용하고 support 구현은 infra·runnable이 조립합니다.

```java
@Transactional
@AdvisoryLock(namespace = LockNamespace.BLOCK, key = "#blocker.value()")
public void block(UserId blocker, UserId blocked) {
```

다중 키가 필요하면 infra adapter에서 `PgAdvisoryLocks.lockAll(namespace, keys)`를 사용합니다. aspect와 직접 호출은 같은 hash 규칙을 사용하므로 같은 자원에 대해 서로 다른 잠금 체계를 만들지 않습니다.

## 보장과 한계

같은 PostgreSQL을 쓰며 같은 namespace·key를 따르는 transaction 사이에서만 효력이 있습니다. 외부 object 저장·LiveKit 호출을 원자적으로 만들지 않으며, 긴 네트워크 작업을 lock 안에 넣으면 다른 요청도 기다리게 됩니다. lock 충돌이 줄어드는 대신 같은 자원의 변경은 대기하므로 잠금 범위를 명확히 정해야 합니다.

[AdvisoryLockIT](src/test/java/com/jeeklee/loft/shared/support/concurrency/AdvisoryLockIT.java)가 실제 PostgreSQL의 동일·상이 key, 다중 잠금 순서와 commit/rollback 해제를 확인합니다. [AdvisoryLockArchitectureTest](../../../runnable/server/src/test/java/com/jeeklee/loft/architecture/AdvisoryLockArchitectureTest.java)는 kernel 선언과 지원 구현의 배치를 검사합니다. 서버에서 `./gradlew :shared:support:concurrency:integrationTest`를 실행합니다(Docker 필요).

[ADR-0038](../../../../../docs/adr/0038-declarative-transactions-and-advisory-locks.md) · [ADR-0043](../../../../../docs/adr/0043-shared-layout-setting-vs-support.md) · [Shared README](../../README.md)
