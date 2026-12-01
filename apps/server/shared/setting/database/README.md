# Database settings

전역 Flyway migration history와 데이터베이스 설정의 기준입니다. `loft` schema에 BC 테이블, 공유 storage journal, outbox와 delivery·receipt 테이블을 함께 관리합니다.

## 책임과 사용 경계

BC별 JPA entity/repository scan은 각 infra가 소유합니다. 과거 migration을 수정하지 않고 새 version을 추가합니다. schema 생성은 Flyway, JPA는 validate를 사용합니다.

코드: [src/main/resources/db/migration](src/main/resources/db/migration) · [Gradle 설정](build.gradle.kts)

## 설계와 검증

[ADR-0038](../../../../../docs/adr/0038-declarative-transactions-and-advisory-locks.md) · [ADR-0043](../../../../../docs/adr/0043-shared-layout-setting-vs-support.md) · [ADR-0051](../../../../../docs/adr/0051-name-based-integration-events.md). 전체 허용 의존은 [Context Map](../../../../../docs/CONTEXT_MAP.md)과 [Shared README](../../README.md)를 따릅니다.

서버 디렉터리에서 `./gradlew :shared:setting:database:test`로 단위 테스트를 실행합니다. DB·실제 adapter 통합 검증은 Docker를 준비하고 서버의 `integrationTest`를 사용합니다. protocol 생성 모듈은 `./gradlew :shared:protocol:build`로 검증합니다.
