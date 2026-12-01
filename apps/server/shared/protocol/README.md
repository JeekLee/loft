# Java wire protocol

`packages/protocol/proto`의 loft.v1 메시지로 Java protobuf class를 생성합니다. 서버와 웹이 같은 proto 정의를 쓰며, 이 module에는 비즈니스 로직을 넣지 않습니다.

## 사용 범위

Gradle protobuf plugin과 protoc로 생성합니다. 생성된 Java 코드는 build/generated 아래에 있고 직접 수정하거나 format하지 않습니다. 허용된 BC api의 realtime mapper, world outbound infra, 공통 transport에서 사용합니다.

생성 설정: [build.gradle.kts](build.gradle.kts)

## ADR과 테스트

[ADR-0004](../../../../docs/adr/0004-protobuf-websocket-protocol.md) · [ADR-0052](../../../../docs/adr/0052-realtime-transport-and-envelope-registry.md). 허용 의존 전체는 [Context Map](../../../../docs/CONTEXT_MAP.md)과 [Shared README](../README.md)를 따릅니다.

`apps/server`에서 `./gradlew :shared:protocol:build`로 Java 생성과 컴파일을 확인합니다. wire 동작은 [TypeScript protocol 테스트](../../../../packages/protocol/README.md)와 실제 WebSocket integration test에서도 검증합니다.
