# Redis settings

Redis 연결 factory·template과 health 구성을 제공합니다. 인증 정책이나 토큰 family 규칙은 identity가 소유하며 이 모듈은 연결 설정만 담당합니다.

## 책임과 사용 경계

BC infra와 runnable만 사용합니다. 비밀번호·timeout은 loft.redis 설정에서 읽습니다. refresh와 OAuth 임시 상태는 휘발성이며 Redis 재시작 후 다시 로그인합니다. Redis health는 aggregate liveness와 분리합니다.

코드: [src/main/java/com/jeeklee/loft/shared/setting/redis](src/main/java/com/jeeklee/loft/shared/setting/redis) · [Gradle 설정](build.gradle.kts)

## 설계와 검증

[ADR-0043](../../../../../docs/adr/0043-shared-layout-setting-vs-support.md) · [ADR-0048](../../../../../docs/adr/0048-redis-for-auth-state.md) · [ADR-0053](../../../../../docs/adr/0053-jwt-verification-and-identity-issuance.md). 전체 허용 의존은 [Context Map](../../../../../docs/CONTEXT_MAP.md)과 [Shared README](../../README.md)를 따릅니다.

서버 디렉터리에서 `./gradlew :shared:setting:redis:test`로 단위 테스트를 실행합니다. DB·실제 adapter 통합 검증은 Docker를 준비하고 서버의 `integrationTest`를 사용합니다. protocol 생성 모듈은 `./gradlew :shared:protocol:build`로 검증합니다.
