# Realtime support

공간, 음악, 개인 알림이 WebSocket 하나를 같이 씁니다. 이 module은 transport만 맡고, 메시지 처리는 각 BC api에 넘깁니다.

- `/ws` 연결
- binary protobuf envelope routing
- 사용자별 connection registry
- 소켓별 송신 직렬화

## Connection lifecycle

연결을 열 때와 frame을 받을 때 거치는 검사입니다.

```mermaid
flowchart LR
    Handshake["origin + ACCESS cookie handshake"] --> Register["인증 연결 등록"]
    Register --> Check["등록 직후 로그인 재검사"]
    Check --> Open["BC lifecycle.opened"]
    Open --> Guard["frame 만료 guard / inbound budget"]
    Guard --> Decode[ClientMessage decode]
    Decode --> Ping["Ping → Pong"]
    Decode --> Routes[RealtimeRoutes]
    Routes --> BC["world / playback API"]
    Open --> Close["timer / logout / peer close"]
    Close --> Cleanup["registry 제거 + lifecycle.closed"]
```

[RealtimeWebSocketHandler](src/main/java/com/jeeklee/loft/shared/support/realtime/RealtimeWebSocketHandler.java)는 연결을 먼저 등록한 뒤 로그인 상태를 다시 검사합니다. handshake와 등록 사이에 일어난 logout이나 계정 삭제를 놓치지 않기 위해서입니다. inbound budget은 decode 전에 차감하고, 잘못된 binary·text나 빈 body에는 바로 `COM-400`을 응답합니다. Ping/Pong은 transport에서 처리합니다.

## Route 등록

[RealtimeRoutes](src/main/java/com/jeeklee/loft/shared/support/realtime/RealtimeRoutes.java)는 애플리케이션 시작 시 만드는 immutable dispatch table입니다. 같은 body를 중복 등록하거나, Ping을 등록하거나, 등록되지 않은 body가 있으면 시작이 실패합니다. 새 protobuf 메시지가 처리하는 BC 없이 배포되는 일을 막습니다.

playback의 실제 route 등록 코드입니다. mapper가 메시지를 primitive 값으로 바꿔 자기 app을 호출합니다([PlaybackRequests](../../../contexts/playback/playback-api/src/main/java/com/jeeklee/loft/playback/api/realtime/PlaybackRequests.java) 일부).

```java
routes.register(ClientMessage.BodyCase.REQUEST_PLAYBACK, (socket, message) -> playback.accept(socket))
        .register(
                ClientMessage.BodyCase.PERFORM_MARGIN_REPORT,
                (socket, message) -> margins.accept(socket, message.getPerformMarginReport()));
```

## 송신 queue와 slow consumer

여러 thread가 한 소켓에 동시에 쓰지 않도록 `RealtimeConnections`가 송신을 직렬화합니다. [RealtimeSendQueue](src/main/java/com/jeeklee/loft/shared/support/realtime/RealtimeSendQueue.java)는 FIFO와 비동기 drain만 제공합니다. 상한, drop, snapshot 복구 정책은 호출하는 adapter가 정합니다. queue를 무제한 durable buffer로 쓰지 않습니다.

world outbound는 뒤처진 연결에 쌓인 공간 변경을 버리고 새 snapshot으로 복구합니다. 더 밀리면 연결을 닫습니다. 공통 송신에도 시간·byte budget이 있어서 느린 탭 하나가 actor 전체의 I/O를 막지 않습니다. [RealtimeOutboundRegistry](src/main/java/com/jeeklee/loft/shared/support/realtime/RealtimeOutboundRegistry.java)는 사용자별로 인증된 탭을 모두 추적하므로, 아직 world에 join하지 않은 탭에도 개인 push가 갑니다.

## Close code

| Code | 원인 | 웹 동작 |
|---|---|---|
| `4410` | ACCESS 만료 | coordinator 갱신 후 재연결 |
| `4401` | logout·계정 삭제 등 인증 종료 | 자동 재접속 중단·계정 재확인 |
| `4409` | 같은 계정의 다른 탭이 공간 입장 | 중단하고 사용자가 이 탭 사용을 선택 |
| `4500` | 송신 시간·buffer 한도 초과 | backoff 재연결·snapshot 복구 |
| `1008` | 지속적인 inbound 예산 초과 | 정책 backoff 유지 |
| `1013` | actor mailbox 과부하 | backoff 재연결 |
| `4000` | 명시적 page leave | 짧은 leave grace 적용 |

## 보장 범위와 테스트

queue FIFO는 한 소켓 안의 송신 순서만 보장합니다. 연결이 끊긴 동안의 frame 전달이나 재시작 후 replay는 없고, 복구는 snapshot과 context별 version으로 합니다. floor·room sequence와 snapshot의 의미는 world가, playback version은 playback이 정합니다. world queue의 resync와 공통 socket overflow는 별개 단계입니다. 공통 overflow가 나면 snapshot 재전송으로 끝내지 않고 반드시 연결을 닫습니다.

[RealtimeRoutesTest](src/test/java/com/jeeklee/loft/shared/support/realtime/RealtimeRoutesTest.java)는 route 중복·누락을, [AuthSocketHelpersTest](src/test/java/com/jeeklee/loft/shared/support/realtime/AuthSocketHelpersTest.java)는 인증 만료와 등록 경합 hook을 테스트합니다. runnable의 [RealtimeWebSocketIT](../../../runnable/server/src/test/java/com/jeeklee/loft/api/realtime/RealtimeWebSocketIT.java)는 실제 upgrade와 frame 처리를 검증합니다. [RealtimeConnectionsTest](../../../runnable/server/src/test/java/com/jeeklee/loft/api/realtime/RealtimeConnectionsTest.java)와 [RealtimeBeanCompositionTest](../../../runnable/server/src/test/java/com/jeeklee/loft/architecture/RealtimeBeanCompositionTest.java)는 connection 관리와 bean 조립을 확인합니다. `apps/server`에서 `./gradlew :shared:support:realtime:test`로 실행하며, 전체 integrationTest에는 Docker가 필요합니다.

[ADR-0052](../../../../../docs/adr/0052-realtime-transport-and-envelope-registry.md) · [ADR-0053](../../../../../docs/adr/0053-jwt-verification-and-identity-issuance.md) · [Shared README](../../README.md)
