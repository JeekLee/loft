# Shared modules

BC들이 함께 쓰는 선언, 기술 설정, 실행 지원을 모읍니다. 공유 모듈은 BC를 참조하지 않습니다. 업무 모델을 공통 타입으로 끌어올리기 전에 각 BC의 언어와 호출 포트를 유지합니다([ADR-0043](../../../docs/adr/0043-shared-layout-setting-vs-support.md)).

| 모듈 | 내용 | 사용자 |
|---|---|---|
| [kernel](kernel/README.md) | ID·오류·annotation·lock namespace | 모든 BC 계층 |
| [protocol](protocol/README.md) | loft.v1 protobuf → Java 생성 | 허용된 API·world infra·realtime transport |
| [setting/database](setting/database/README.md) | Flyway migration·DB 설정 기준 | infra·다른 setting·support |
| [setting/redis](setting/redis/README.md) | Redis 연결·별도 health | BC infra·runnable |
| [setting/storage](setting/storage/README.md) | local/OCI objects·URL·정리 queue | BC infra·runnable |
| [support/concurrency](support/concurrency/README.md) | PostgreSQL advisory locks | BC infra·runnable |
| [support/event](support/event/README.md) | named events·outbox·consumer registry | BC API·infra·runnable |
| [support/realtime](support/realtime/README.md) | WebSocket·routing·연결과 송신 queue | BC API·infra·runnable |
| [support/security](support/security/README.md) | JWT 검증·CSRF·authority·보안 hook | BC API·runnable |

스토리지는 현재 `shared/setting/storage`에 있습니다. domain/app은 kernel과 자기 모델·포트를 사용하며 공유 기술 구현을 직접 참조하지 않습니다. support/security → support/realtime의 hook 연결과 support/realtime → protocol은 명시적인 예외입니다. 정확한 모듈별 허용 목록은 [Context Map](../../../docs/CONTEXT_MAP.md), 검증은 [Server README](../README.md)를 참조합니다.
