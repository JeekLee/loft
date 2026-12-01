# Realtime support

공간·음악·개인 알림은 같은 WebSocket을 사용하지만 각 기능의 의미는 서로 다릅니다. 이 모듈은 `/ws` 연결, binary protobuf envelope 분배, 사용자별 연결 registry와 송신 직렬화를 담당하고, 업무 입력은 각 BC API에 넘깁니다.

## 연결 수명과 입력 경계

연결을 열 때와 각 frame을 받을 때 어떤 검사가 이어지는지 보여 줍니다.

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

[RealtimeWebSocketHandler](src/main/java/com/jeeklee/loft/shared/support/realtime/RealtimeWebSocketHandler.java)는 먼저 연결을 등록하고 다시 로그인 상태를 검사합니다. handshake와 등록 사이의 logout·삭제를 놓치는 틈을 줄이기 위한 순서입니다. 입력 예산은 decode 전에 쓰며 잘못된 binary·text·빈 body에는 `COM-400`을 직접 응답합니다. Ping/Pong은 transport가 소유합니다.

## Route registry에 연결하기

[RealtimeRoutes](src/main/java/com/jeeklee/loft/shared/support/realtime/RealtimeRoutes.java)는 시작할 때 만든 불변 dispatch table입니다. 같은 body의 중복 등록, Ping 소유권 침범, 빠진 body는 시작 과정에서 실패시킵니다. 새 protobuf 입력이 어느 BC에도 연결되지 않은 채 배포되는 것을 막습니다.

다음은 playback의 실제 route 등록 부분입니다. mapper는 primitive 입력으로 바꾸어 자기 app을 호출합니다([PlaybackRequests](../../../contexts/playback/playback-api/src/main/java/com/jeeklee/loft/playback/api/realtime/PlaybackRequests.java) 발췌).

```java
routes.register(ClientMessage.BodyCase.REQUEST_PLAYBACK, (socket, message) -> playback.accept(socket))
        .register(
                ClientMessage.BodyCase.PERFORM_MARGIN_REPORT,
                (socket, message) -> margins.accept(socket, message.getPerformMarginReport()));
```

## 송신 queue와 느린 연결

소켓 하나에 여러 스레드가 동시에 쓰지 않도록 `RealtimeConnections`가 실제 송신을 직렬화합니다. [RealtimeSendQueue](src/main/java/com/jeeklee/loft/shared/support/realtime/RealtimeSendQueue.java)는 FIFO와 비동기 drain을 제공하지만 **상한·drop·snapshot 복구 정책은 호출 adapter가 소유**합니다. 큐 자체를 무제한 durable buffer로 취급하지 않습니다.

world outbound는 뒤처진 연결의 공간 변경을 버리고 새 snapshot으로 복구합니다. 더 심하게 정체되면 연결을 닫습니다. 공통 송신에도 시간·byte budget이 있으므로 느린 탭이 전체 actor의 I/O를 막지 않도록 분리합니다. [RealtimeOutboundRegistry](src/main/java/com/jeeklee/loft/shared/support/realtime/RealtimeOutboundRegistry.java)는 사용자별 모든 인증 탭을 추적해 아직 world에 join하지 않은 탭에도 개인 push를 전달합니다.

## Close code

| Code | 의미 | 웹의 다음 동작 |
|---|---|---|
| `4000` | 의도한 페이지 이탈 | world의 짧은 leave grace |
| `4401` | logout·계정 삭제 등 로그인 무효 | 자동 재접속 중단·인증 확인 |
| `4409` | 다른 탭이 world 참가를 대체 | 재접속 경쟁 중단 |
| `4410` | ACCESS 만료 | 공유 refresh coordinator 갱신 후 재접속 |
| `4500` | 송신 정체·overflow | backoff 뒤 연결·snapshot 복구 |
| `1008` / `1013` | frame 예산 위반 / actor 과부하 | 정책 backoff |

## Close code의 의미

| Code | 원인 | 웹의 반응 |
|---|---|---|
| `4410` | ACCESS 만료 | coordinator 갱신 후 재연결 |
| `4401` | logout·계정 삭제 등 인증 종료 | 자동 재접속 중단·계정 재확인 |
| `4409` | 같은 계정의 다른 탭이 공간 입장 | 중단하고 사용자가 이 탭 사용을 선택 |
| `4500` | 송신 시간·buffer 한도 초과 | backoff 재연결·snapshot 복구 |
| `1008` | 지속적인 inbound 예산 초과 | 정책 backoff 유지 |
| `1013` | actor mailbox 과부하 | backoff 재연결 |
| `4000` | 명시적 page leave | 짧은 leave grace 적용 |

## 보장과 테스트

queue FIFO는 한 소켓의 송신 순서를 보존합니다. 네트워크 단절을 넘어 모든 frame을 전달하거나 재시작 후 replay하는 보장은 없으며 snapshot과 BC별 version이 복구의 기준입니다. world queue의 resync와 공통 socket overflow는 다른 단계입니다. 공통 overflow 뒤에는 snapshot 재송신만 시도하지 않고 반드시 연결을 닫습니다.

[RealtimeRoutesTest](src/test/java/com/jeeklee/loft/shared/support/realtime/RealtimeRoutesTest.java)는 중복·누락 route를, [AuthSocketHelpersTest](src/test/java/com/jeeklee/loft/shared/support/realtime/AuthSocketHelpersTest.java)는 인증 만료와 등록 경합의 hook을 검사합니다. runnable의 [RealtimeWebSocketIT](../../../runnable/server/src/test/java/com/jeeklee/loft/api/realtime/RealtimeWebSocketIT.java)가 실제 upgrade·frame 처리를 조립합니다. 서버 디렉터리에서 `./gradlew :shared:support:realtime:test`를 실행하며 전체 integrationTest에는 Docker가 필요합니다.

[ADR-0052](../../../../../docs/adr/0052-realtime-transport-and-envelope-registry.md) · [ADR-0053](../../../../../docs/adr/0053-jwt-verification-and-identity-issuance.md) · [Shared README](../../README.md)

## 보장과 검증

전송 순서는 한 연결의 queue 안에서 보존합니다. DB 영속화나 재시작 replay는 제공하지 않습니다. floor·room sequence와 snapshot의 업무 의미는 world, 전체 playback version은 playback이 소유합니다. 로그인 재검사는 security hook으로 연결하며 BC를 직접 import하지 않습니다.

[RealtimeRoutesTest](src/test/java/com/jeeklee/loft/shared/support/realtime/RealtimeRoutesTest.java)는 route 소유권·완전성을, [AuthSocketHelpersTest](src/test/java/com/jeeklee/loft/shared/support/realtime/AuthSocketHelpersTest.java)는 인증 만료 도우미를 확인합니다. runnable의 [RealtimeConnectionsTest](../../../runnable/server/src/test/java/com/jeeklee/loft/api/realtime/RealtimeConnectionsTest.java), [RealtimeWebSocketIT](../../../runnable/server/src/test/java/com/jeeklee/loft/api/realtime/RealtimeWebSocketIT.java), [RealtimeBeanCompositionTest](../../../runnable/server/src/test/java/com/jeeklee/loft/architecture/RealtimeBeanCompositionTest.java)는 연결·전송·실제 조립을 검증합니다. 웹의 `socket-client.test.ts`는 close code와 갱신·재접속을 확인합니다.

서버에서 `./gradlew :shared:support:realtime:test`를 실행합니다. 실제 socket 통합 검증에는 Docker가 필요합니다. [ADR-0043](../../../../../docs/adr/0043-shared-layout-setting-vs-support.md) · [ADR-0052](../../../../../docs/adr/0052-realtime-transport-and-envelope-registry.md) · [ADR-0053](../../../../../docs/adr/0053-jwt-verification-and-identity-issuance.md) · [Shared README](../../README.md)
