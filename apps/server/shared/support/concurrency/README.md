# Concurrency support

사용자별 업로드 용량 제한이나 친구 관계 변경처럼 여러 DB row에 걸친 규칙은 동시에 실행되면 깨질 수 있습니다. 이 module은 PostgreSQL transaction-scoped advisory lock으로 같은 논리 자원에 대한 변경을 직렬화합니다. annotation은 kernel에 있고, AOP와 DB 호출은 여기서 구현합니다.

## Lock 획득과 해제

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

[AdvisoryLockConfiguration](src/main/java/com/jeeklee/loft/shared/support/concurrency/AdvisoryLockConfiguration.java)에서 transaction interceptor가 lock aspect보다 먼저 실행되도록 order를 지정합니다. [PgAdvisoryLocks](src/main/java/com/jeeklee/loft/shared/support/concurrency/PgAdvisoryLocks.java)는 진행 중인 transaction이 없으면 실패합니다. lock만을 위한 별도 transaction이나 수동 unlock은 없습니다.

## Namespace와 lock 순서

| Namespace | 논리 자원 |
|---|---|
| `UPLOAD_OWNER` | 사용자별 업로드·용량 변경 |
| `SOCIAL` | 친구 관계 변경의 전역 순서 |
| `BLOCK` | 사용자별 차단 변경 |
| `MESSAGE_USER` | 메시지 사용자별 변경 |
| `NOTIFICATION_USER` | 알림 사용자별 쓰기·읽음·삭제 fence |
| `STUDIO_EVENT` | 작업실 모임 관련 변경 |

`namespace.value() + ":" + key`를 PostgreSQL `hashtextextended`로 signed bigint로 변환합니다. `lockAll`은 중복 hash를 제거한 뒤 계산된 signed bigint의 오름차순으로 lock을 잡습니다. 입력 UUID나 문자열 정렬 순서와는 다릅니다. lock을 여러 번에 나눠 잡는 호출자도 같은 순서를 지켜야 합니다. 이것만으로 모든 DB deadlock이 없어지지는 않습니다.

## 사용 예

social의 실제 코드입니다([BlockTransactions](../../../contexts/social/social-app/src/main/java/com/jeeklee/loft/social/application/service/BlockTransactions.java) 일부). app은 kernel annotation만 쓰고, support 구현은 infra·runnable에서 조립합니다.

```java
@Transactional
@AdvisoryLock(namespace = LockNamespace.BLOCK, key = "#blocker.value()")
public void block(UserId blocker, UserId blocked) {
```

key가 여러 개면 infra adapter에서 `PgAdvisoryLocks.lockAll(namespace, keys)`를 호출합니다. aspect와 직접 호출이 같은 hash 규칙을 쓰므로 같은 자원에 두 가지 lock 방식이 생기지 않습니다.

## 한계

- 같은 PostgreSQL에서 같은 namespace·key를 쓰는 transaction 사이에서만 유효
- 외부 object 저장이나 LiveKit 호출을 원자적으로 만들지 않음
- lock 안에서 긴 네트워크 작업을 하면 다른 요청도 대기

같은 자원의 변경은 순서대로 대기하므로 lock 범위를 명확히 정해야 합니다.

[AdvisoryLockIT](src/test/java/com/jeeklee/loft/shared/support/concurrency/AdvisoryLockIT.java)는 실제 PostgreSQL에서 같은 key·다른 key, 다중 lock 순서, commit/rollback 시 해제를 테스트합니다. [AdvisoryLockArchitectureTest](../../../runnable/server/src/test/java/com/jeeklee/loft/architecture/AdvisoryLockArchitectureTest.java)는 kernel 선언과 support 구현의 위치를 검사합니다. `apps/server`에서 `./gradlew :shared:support:concurrency:integrationTest`로 실행합니다(Docker 필요).

[ADR-0038](../../../../../docs/adr/0038-declarative-transactions-and-advisory-locks.md) · [ADR-0043](../../../../../docs/adr/0043-shared-layout-setting-vs-support.md) · [Shared README](../../README.md)
