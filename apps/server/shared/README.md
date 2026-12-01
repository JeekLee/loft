# Shared modules

여러 BC가 함께 쓰는 선언, 기술 설정, 공통 구현을 모아 둔 module입니다. shared module은 BC를 참조하지 않습니다. 업무 모델을 공통 타입으로 끌어올리지 않고, 각 BC의 용어와 port를 그대로 유지합니다([ADR-0043](../../../docs/adr/0043-shared-layout-setting-vs-support.md)).

| 모듈 | 내용 | 사용하는 곳 |
|---|---|---|
| [kernel](kernel/README.md) | ID, 오류, annotation, lock namespace | 모든 BC layer |
| [protocol](protocol/README.md) | loft.v1 protobuf → Java 코드 생성 | 허용된 api, world infra, realtime transport |
| [setting/database](setting/database/README.md) | Flyway migration, DB 설정 | infra, 다른 setting, support |
| [setting/redis](setting/redis/README.md) | Redis 연결, 별도 health | BC infra, runnable |
| [setting/storage](setting/storage/README.md) | local/OCI object, URL, 정리 queue | BC infra, runnable |
| [support/concurrency](support/concurrency/README.md) | PostgreSQL advisory lock | BC infra, runnable |
| [support/event](support/event/README.md) | named event, outbox, consumer registry | BC api, infra, runnable |
| [support/realtime](support/realtime/README.md) | WebSocket, routing, 연결과 송신 queue | BC api, infra, runnable |
| [support/security](support/security/README.md) | JWT 검증, CSRF, authority, security hook | BC api, runnable |

storage는 현재 `shared/setting/storage`에 있습니다. domain/app은 kernel과 자기 model·port만 쓰고 shared의 기술 구현을 직접 참조하지 않습니다. 예외는 두 가지입니다: support/security → support/realtime의 hook 연결, support/realtime → protocol. module별 허용 의존은 [Context Map](../../../docs/CONTEXT_MAP.md)에, 검사 방법은 [Server README](../README.md)에 있습니다.
