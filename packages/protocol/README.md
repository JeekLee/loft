# @loft/protocol

Loft의 binary WebSocket 메시지 정의입니다. [proto/loft/v1](proto/loft/v1)의 proto 파일에서 Buf로 TypeScript를, 서버의 Gradle protobuf plugin으로 Java를 생성합니다. HTTP API는 OpenAPI로 따로 관리합니다.

## Envelope와 메시지 소유

binary frame 하나가 `ClientMessage` 또는 `ServerMessage` 하나입니다.

- `Scope`: world·floor·studio 범위
- `seq`: 층·방별 변경 순서. 직접 응답과 version 기반 전체 상태는 `seq=0`이며 gap 검사에서 제외
- snapshot은 현재 기준 sequence를 따로 가짐

자세한 규칙은 [server.proto](proto/loft/v1/server.proto)의 주석에 있습니다.

| 메시지 | 소유 context |
|---|---|
| world·studio 이동 / snapshot / presence / stage / audible set / neon | world |
| playback 요청·margin·전체 상태 | playback |
| friends·messages 변경 | social |
| notification 변경 | notification |
| announcements·gatherings invalidation | studio |
| Ping/Pong·공통 Error·envelope routing | support/realtime |

파일 이름과 소유 BC는 다를 수 있습니다. 예를 들어 `VoiceAudibleSet`은 world가 계산하고 보냅니다. handler와 outbound mapper는 각 BC README에 있습니다.

## 코드 생성과 테스트

저장소 루트에서 실행합니다.

```sh
corepack pnpm --filter @loft/protocol generate
corepack pnpm --filter @loft/protocol lint
corepack pnpm --filter @loft/protocol typecheck
corepack pnpm --filter @loft/protocol test
```

[buf.gen.yaml](buf.gen.yaml)은 로컬 `protoc-gen-es`로 `gen/ts`에 코드를 생성합니다. [src/index.ts](src/index.ts)가 생성된 타입과 공통 helper를 export합니다. 서버 쪽은 `cd apps/server && ./gradlew :shared:protocol:build`로 같은 proto에서 생성하고 빌드합니다.

- 생성 파일은 직접 수정하지 않고, proto와 양쪽 생성 결과를 같이 리뷰
- 삭제한 필드의 번호·이름은 `reserved`로 남기고 번호를 재사용하지 않음

[ADR-0004](../../docs/adr/0004-protobuf-websocket-protocol.md) · [ADR-0052](../../docs/adr/0052-realtime-transport-and-envelope-registry.md) · [Java 코드 생성 module](../../apps/server/shared/protocol/README.md)
