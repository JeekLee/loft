# Shared kernel

모든 BC가 공유하는 최소한의 타입과 선언입니다.

- UUID 생성
- 공통 오류 코드와 예외
- enum helper
- `@CheckReturnValue`, `@RateLimited`, `@AdvisoryLock` 선언과 lock namespace

BC 모델이나 persistence adapter는 넣지 않습니다.

## 사용 범위

모든 BC layer에서 참조할 수 있습니다. DB lock을 실제로 거는 코드는 support/concurrency에, 권한 검증은 support/security에 있습니다.

코드: [src/main/java/com/jeeklee/loft/shared](src/main/java/com/jeeklee/loft/shared) · [Gradle 설정](build.gradle.kts)

## ADR과 테스트

[ADR-0011](../../../../docs/adr/0011-per-bc-modules-connectors-pattern.md) · [ADR-0038](../../../../docs/adr/0038-declarative-transactions-and-advisory-locks.md) · [ADR-0043](../../../../docs/adr/0043-shared-layout-setting-vs-support.md). 허용 의존 전체는 [Context Map](../../../../docs/CONTEXT_MAP.md)과 [Shared README](../README.md)를 따릅니다.

`apps/server`에서 `./gradlew :shared:kernel:test`로 단위 테스트를 실행합니다. `SharedKernelClasspathTest`는 kernel classpath 경계를 검사하며 DB adapter는 실행하지 않습니다.
