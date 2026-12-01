# @loft/protocol

Loft의 binary WebSocket 계약입니다. [proto/loft/v1](proto/loft/v1)에 원본을 두고 Buf로 TypeScript, 서버 Gradle protobuf plugin으로 Java를 생성합니다. HTTP 계약은 별도 OpenAPI가 담당합니다.

## Envelope와 소유권

한 binary frame은 하나의 `ClientMessage` 또는 `ServerMessage`입니다. `Scope`는 world·floor·studio 범위를, `seq`는 층·방별 변경 순서를 나타냅니다. 직접 응답과 version 기반 전체 상태는 `seq=0`을 쓰며 gap 검사에서 제외합니다. snapshot에는 별도의 현재 기준 sequence가 있습니다. 세부 규칙은 [server.proto](proto/loft/v1/server.proto)에 적혀 있습니다.

| 정의 | 주 소유자 |
|---|---|
| world·studio 이동 / snapshot / presence / stage / audible set / neon | world |
| playback 요청·margin·전체 상태 | playback |
| friends·messages 변경 | social |
| notification 변경 | notification |
| announcements·gatherings invalidation | studio |
| Ping/Pong·공통 Error·envelope routing | support/realtime |

파일 이름이 BC 소유권을 뜻하지는 않습니다. 예를 들어 `VoiceAudibleSet`은 world가 계산하고 전송합니다. handler와 outbound mapper는 각 BC README에서 확인합니다.

## 생성과 검증

저장소 루트에서:

```sh
corepack pnpm --filter @loft/protocol generate
corepack pnpm --filter @loft/protocol lint
corepack pnpm --filter @loft/protocol typecheck
corepack pnpm --filter @loft/protocol test
```

[buf.gen.yaml](buf.gen.yaml)은 로컬 `protoc-gen-es`로 `gen/ts`에 출력합니다. [src/index.ts](src/index.ts)가 생성 계약과 공통 helper를 export합니다. 서버에서는 `cd apps/server && ./gradlew :shared:protocol:build`로 같은 proto를 생성·검증합니다. 생성 파일을 직접 고치지 않고 proto와 양쪽 결과를 함께 검토합니다. 삭제한 필드 번호·이름은 `reserved`로 남기며 번호를 재사용하지 않습니다.

[ADR-0004](../../docs/adr/0004-protobuf-websocket-protocol.md) · [ADR-0052](../../docs/adr/0052-realtime-transport-and-envelope-registry.md) · [Java 생성 모듈](../../apps/server/shared/protocol/README.md)
