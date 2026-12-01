# Database settings

전역 Flyway migration history와 DB 설정입니다. `loft` schema 하나에 BC 테이블, shared storage journal, outbox와 delivery·receipt 테이블이 함께 있습니다.

## 사용 범위

BC별 JPA entity/repository scan 설정은 각 infra에 있습니다. 이미 적용된 migration은 수정하지 않고 새 version을 추가합니다. schema는 Flyway가 만들고, JPA는 validate만 합니다.

코드: [src/main/resources/db/migration](src/main/resources/db/migration) · [Gradle 설정](build.gradle.kts)

## ADR과 테스트

[ADR-0038](../../../../../docs/adr/0038-declarative-transactions-and-advisory-locks.md) · [ADR-0043](../../../../../docs/adr/0043-shared-layout-setting-vs-support.md) · [ADR-0051](../../../../../docs/adr/0051-name-based-integration-events.md). 허용 의존 전체는 [Context Map](../../../../../docs/CONTEXT_MAP.md)과 [Shared README](../../README.md)를 따릅니다.

migration 적용과 호환성은 Docker를 띄운 상태에서 `apps/server`의 `./gradlew :runnable:server:integrationTest`로 검증합니다. 이 module에는 Java 단위 테스트가 없습니다.
