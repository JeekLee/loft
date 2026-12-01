# Java wire protocol

`packages/protocol/proto`의 loft.v1 메시지를 Java protobuf class로 생성합니다. 서버와 웹이 같은 wire 원본을 사용하며 이 모듈에 비즈니스 정책을 넣지 않습니다.

## 책임과 사용 경계

Gradle protobuf plugin과 protoc를 사용합니다. 생성 Java는 build/generated 아래에 있으며 수동 편집·format 대상에서 제외합니다. BC API의 허용된 realtime mapper, world outbound infra와 공통 transport가 계약을 사용합니다.

코드: [build.gradle.kts](build.gradle.kts) · [Gradle 설정](build.gradle.kts)

## 설계와 검증

[ADR-0004](../../../../docs/adr/0004-protobuf-websocket-protocol.md) · [ADR-0052](../../../../docs/adr/0052-realtime-transport-and-envelope-registry.md). 전체 허용 의존은 [Context Map](../../../../docs/CONTEXT_MAP.md)과 [Shared README](../README.md)를 따릅니다.

서버 디렉터리에서 `./gradlew :shared:protocol:test`로 단위 테스트를 실행합니다. DB·실제 adapter 통합 검증은 Docker를 준비하고 서버의 `integrationTest`를 사용합니다. protocol 생성 모듈은 `./gradlew :shared:protocol:build`로 검증합니다.
