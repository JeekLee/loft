# infra

개발용 PostgreSQL·Redis·LiveKit Compose와 실행·검증 스크립트가 있습니다. 로컬 실행은 [개발 가이드](../docs/development.md), 미디어 경로는 [LiveKit 문서](livekit/README.md)를 참고합니다.

## Feature flag 호환 변수

음성, 공연, 쪽지, 작업실 모임, 네온은 항상 켜져 있습니다([ADR-0042](../docs/adr/0042-launched-feature-flags-removed.md)). LiveKit 설정은 서버 시작 시 검사합니다. 네온 kill switch는 제거했기 때문에 동작을 바꾸려면 코드를 수정해야 합니다.

운영 Compose에 남아 있는 `LOFT_FEATURES_*` 변수 다섯 개는 rollback image `30729f68`, `1617c099`, `50366065` 호환용입니다. 새 image는 이 값을 무시하고, 배포·smoke 스크립트도 flag 값을 요구하지 않습니다. 해당 rollback image를 정리할 때까지 유지합니다.

## 인증과 Redis

인증은 identity가 발급한 JWT ACCESS·TEMP cookie와 Redis의 opaque refresh family를 사용합니다([ADR-0053](../docs/adr/0053-jwt-verification-and-identity-issuance.md)). JDBC session 테이블은 rollback 호환용으로만 남아 있고, HTTP 인증에는 쓰지 않습니다.

Redis에는 별도의 hex `LOFT_REDIS_PASSWORD`를 설정합니다. 개발 Compose는 loopback에만 port를 열고, 운영 Compose는 Redis host port를 열지 않습니다. persistence를 끄고 운영하므로 재시작하면 refresh·OAuth 상태가 사라집니다. health 구분, 메모리 예산, rollback은 [Redis runbook](../docs/runbooks/redis.md)에, DB 복구는 [DB runbook](../docs/runbooks/db-backup-restore.md)에 있습니다.
