# 인프라

개발용 PostgreSQL·Redis·LiveKit과 실행·검증 스크립트를 관리합니다. 로컬에서 코드를 둘러보는 방법은 [개발 안내](../docs/development.md), 미디어 경로는 [LiveKit 안내](livekit/README.md)를 참조하세요.

## 활성 기능과 호환 설정

음성, 공연, 쪽지, 작업실 모임과 네온은 항상 제공합니다([ADR-0042](../docs/adr/0042-launched-feature-flags-removed.md)). LiveKit 설정은 서버 시작 때 검사합니다. 이전 네온 kill switch는 제거되어 동작 변경에는 코드 수정이 필요합니다.

운영 Compose의 다섯 `LOFT_FEATURES_*` 변수는 rollback image `30729f68`, `1617c099`, `50366065`와의 호환을 위해 남아 있습니다. 새 image는 무시하며 배포·smoke는 flag 출력값을 요구하지 않습니다. 해당 rollback image를 정리할 때까지 유지합니다.

## 인증과 Redis

현재 인증은 identity가 발급한 JWT ACCESS·TEMP cookie와 Redis의 opaque refresh family를 사용합니다([ADR-0053](../docs/adr/0053-jwt-verification-and-identity-issuance.md)). JDBC session 테이블은 rollback 호환을 위해 남아 있으며 현재 HTTP 인증 저장소가 아닙니다.

Redis에는 독립된 hex `LOFT_REDIS_PASSWORD`를 설정합니다. 개발 Compose는 loopback에만 port를 열고 운영 Compose는 Redis host port를 열지 않습니다. persistence는 사용하지 않으므로 재시작하면 refresh·OAuth 상태가 사라집니다. health 구분·메모리 예산·rollback은 [Redis runbook](../docs/runbooks/redis.md), DB 복구는 [DB runbook](../docs/runbooks/db-backup-restore.md)을 참조하세요.
