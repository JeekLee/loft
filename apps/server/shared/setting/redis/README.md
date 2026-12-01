# Redis settings

Redis connection factory, template, health 설정입니다. 인증 정책과 refresh family 규칙은 identity에 있고, 이 module은 연결 설정만 합니다.

## 사용 범위

BC infra와 runnable에서만 사용합니다. 비밀번호와 timeout은 `loft.redis` 설정에서 읽습니다. refresh와 OAuth 임시 상태는 휘발성이라 Redis를 재시작하면 다시 로그인해야 합니다. Redis health는 aggregate liveness와 분리되어 있습니다.

코드: [src/main/java/com/jeeklee/loft/shared/setting/redis](src/main/java/com/jeeklee/loft/shared/setting/redis) · [Gradle 설정](build.gradle.kts)

## ADR과 테스트

[ADR-0043](../../../../../docs/adr/0043-shared-layout-setting-vs-support.md) · [ADR-0048](../../../../../docs/adr/0048-redis-for-auth-state.md) · [ADR-0053](../../../../../docs/adr/0053-jwt-verification-and-identity-issuance.md). 허용 의존 전체는 [Context Map](../../../../../docs/CONTEXT_MAP.md)과 [Shared README](../../README.md)를 따릅니다.

`apps/server`에서 `./gradlew :shared:setting:redis:test`로 단위 테스트를 실행합니다. DB와 실제 adapter를 쓰는 integration test는 Docker를 띄우고 서버의 `integrationTest`로 실행합니다.
