# Shared kernel

BC가 함께 쓰는 작은 언어입니다. UUID 생성, 공통 오류 코드·예외, enum 보조 함수, `@CheckReturnValue`, `@RateLimited`, `@AdvisoryLock` 선언과 lock namespace를 둡니다. BC 모델이나 저장 adapter를 넣지 않습니다.

## 책임과 사용 경계

모든 BC 계층이 참조할 수 있습니다. DB 잠금의 실제 실행은 support/concurrency, 권한 검증은 support/security에 둡니다.

코드: [src/main/java/com/jeeklee/loft/shared](src/main/java/com/jeeklee/loft/shared) · [Gradle 설정](build.gradle.kts)

## 설계와 검증

[ADR-0011](../../../../docs/adr/0011-per-bc-modules-connectors-pattern.md) · [ADR-0038](../../../../docs/adr/0038-declarative-transactions-and-advisory-locks.md) · [ADR-0043](../../../../docs/adr/0043-shared-layout-setting-vs-support.md). 전체 허용 의존은 [Context Map](../../../../docs/CONTEXT_MAP.md)과 [Shared README](../README.md)를 따릅니다.

서버 디렉터리에서 `./gradlew :shared:kernel:test`로 단위 테스트를 실행합니다. DB·실제 adapter 통합 검증은 Docker를 준비하고 서버의 `integrationTest`를 사용합니다. protocol 생성 모듈은 `./gradlew :shared:protocol:build`로 검증합니다.
