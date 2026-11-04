# V1 시제품: LiveKit 구독 강제

M3 음성(이슈 #114)에서 "듣는 사람 L 은 가청 집합 S 안의 발화자만 구독할 수 있다"를 **서버(SFU)** 가 강제할 수 있는지 LiveKit `v1.13.11` 에서 직접 확인한 결과다. Ruling R5 의 판단 근거다. 실험 스크립트는 `docs/spikes/V1-livekit-subscription/` 에 있고 빌드에 들어가지 않는다.

## 1. 질문

1. 서버가 "L 은 S 안의 발화자만 구독"을 강제할 수 있는가? 후보:
   - RoomService `UpdateParticipant` 의 권한(`can_subscribe`, `can_subscribe_metrics`, …)
   - RoomService `UpdateSubscriptions`(서버가 구독·구독 해제를 강제)
   - 발화자 쪽 트랙 구독 권한(`UpdateSubscriptionPermissions`). 서버가 정할 수 있는가?
   - v1.13 의 다른 트랙·참가자 단위 ACL
2. 서버 조치 뒤에도 S 밖의 클라이언트가 스스로 구독할 수 있는가? `can_subscribe=false` 인 클라이언트를 서버가 구독시킬 수 있는가?
3. V4·V6 에 필요한 것: 구독하지 않은 발화자의 `ActiveSpeakersChanged`·음량을 받는가? 같은 identity 로 다시 들어오면 이전 연결이 밀려나는가? TTL 10분 토큰은 어떻게 갱신되는가?

## 2. 결론 요약 (권고)

**(a) SFU 강제, 발화자 쪽 구독 권한으로.** 서버 API 로는 짝 단위 강제가 안 되지만, 발화자 클라이언트가 거는 `setTrackSubscriptionPermissions` 는 **SFU 가 강제**하고 서버의 `UpdateSubscriptions` 로도 뚫리지 않는다. 엿듣는 쪽은 듣는 사람이고, 지켜야 할 것은 발화자의 소리다. 그러니 권한을 거는 쪽이 보호받는 쪽이라 변조된 클라이언트가 피해를 줄 수 없다(자기 소리를 공개할 뿐이다).

- 듣기 규칙이 **대칭**이면(거리, 같은 방, 상호 차단: 모두 대칭) "내가 들을 수 있는 사람" = "내 소리를 들어도 되는 사람"이다. 그래서 클라이언트는 `VoiceAudibleSet` 하나로 두 가지를 한다: S 만 구독하고, 내 트랙을 S 에게만 허용한다. 서버가 LiveKit API 를 부를 필요가 없다.
- 순서(클라이언트): ① 방에 연결 ② **마이크를 켜기 전에** `setTrackSubscriptionPermissions(false, [])` (아무도 안 됨) ③ `VoiceAudibleSet` 를 받을 때마다(`version` 이 더 클 때만) `setTrackSubscriptionPermissions(false, S.map(id => ({ participantIdentity: id, allowAll: true })))` 와 S 기준 구독·해제 ④ 그 뒤 마이크 켜기. 권한은 identity 단위 `allowAll` 이라 마이크를 껐다 켜서 트랙이 바뀌어도 그대로 적용된다(E10b).
- fail closed(Ruling R19): 월드 소켓이 끊기면, (재)입장 뒤 첫 `VoiceAudibleSet` 전에는, LiveKit 전체 재연결 때는 `setTrackSubscriptionPermissions(false, [])` + 모두 구독 해제. 새 집합이 와야 다시 연다. 서버는 소켓이 닫힌 참가자를 그 즉시 모든 듣기 쌍에서 뺀다(KI-024).
- `setTrackSubscriptionPermissions` 를 `await` 하지 않아도 되는 이유(2.23.0 코드 확인): 이 메서드는 **동기**다. 값을 `LocalParticipant` 에 저장하고, 신호가 연결돼 있으면 같은 호출 안에서 `SubscriptionPermission` 요청을 신호 WebSocket 에 넣는다. 신호 채널은 하나의 순서 있는 WebSocket 이라 그 뒤에 부르는 `setMicrophoneEnabled` 의 `AddTrack` 은 항상 권한 **뒤에** 서버에 닿는다. 신호가 끊겨 있으면 값만 저장했다가 다시 연결될 때(`Connected`·`SignalRestarted`·`SignalResumed`) 먼저 보낸다(§5.4b). 그러니 순서만 지키면(권한 → 마이크) 기다릴 것이 없다. SDK 를 올릴 때 이 성질을 다시 확인한다(V6 라이브 e2e).
- 서버 쪽 조건: **가청 관계를 짝 단위로 대칭으로 계산해야 한다**(히스테리시스 상태도 짝 하나에 하나). 비대칭 규칙이 생기면(M6 토크백 등) `VoiceAudibleSet` 에 "내 소리를 들어도 되는 사람" 필드를 따로 추가한다(`voice.proto` 7번).
- 토큰: `canSubscribe=true`, `canPublish=true`, `canPublishSources=[MICROPHONE]`, `canPublishData=false`, **`roomAdmin` 없음**, `canUpdateOwnMetadata=false`. 듣는 사람은 남의 권한을 바꿀 수 없다.
- 남는 위험: (1) 권한 갱신은 위치 → 가청 집합(≤5Hz) → 신호 왕복만큼 늦다. 정상일 때 멀어진 사람이 ~수백 ms 더 들을 수 있다. (1b) **허용 목록이 낡는 창**: 발화자의 허용 목록은 그 발화자의 월드 소켓으로 오는 `VoiceAudibleSet` 로만 바뀐다. 월드 소켓과 LiveKit 은 따로 끊기므로, 발화자의 월드 소켓이 끊겨 유예·재연결 중인데 LiveKit 은 살아 있으면 SFU 는 마지막 목록을 **시간 제한 없이** 지킨다(멀어진 사람이 계속 듣는다). 듣는 사람의 월드 소켓이 끊긴 경우도 다른 사람들의 집합에서 빠질 때까지 같다. 막는 법은 위의 fail closed 두 쪽(R19)이고 KI-024 에 적었다. 그래도 남는 것은 클라이언트가 이 규칙을 어기는 버그다(그 발화자 한 명). (2) 발화자 브라우저가 권한을 늦게 거는 버그가 생기면 그 사이 기본값 "모두 허용" 이 된다. ②가 그것을 막고, 회귀 테스트(라이브 e2e)가 지켜야 한다. (3) 서버가 강제로 끊는 수단은 `UpdateSubscriptions(false)` 뿐인데 클라이언트가 다시 구독할 수 있다(E3). 이 경로는 보조 수단일 뿐 신뢰하지 않는다.
- (b) "클라이언트 신뢰 + 서버 강제 해제" 는 필요 없다. `UpdateSubscriptions(false)` 는 변조된 클라이언트가 곧바로 되돌린다(E3b).

V4·V6 에 넘길 답:

- 구독하지 않은(또는 거부된, `canSubscribe=false` 인) 발화자의 `SpeakersChanged`·음량은 **오지 않는다**(E6, 신호 수준 확인). 말하는 표시는 들리는 사람에게만 생긴다(R10 과 일치, 엿듣기 경로가 아니다).
- 같은 identity 로 다시 들어오면 **이전 연결이 끊긴다**(`Disconnected` reason `2` = `DUPLICATE_IDENTITY`, E7). 탭 두 개는 서로 밀어낸다. 웹은 4409 처럼 이 이유로 끊기면 자동으로 다시 들어가지 않아야 한다.
- 토큰: 서버가 연결 직후, 권한이 바뀔 때, 재연결 때, 그리고 **5분마다** 새 토큰을 내려 준다. 내려 주는 토큰의 TTL 은 원래 토큰과 상관없이 **10분**이고, 클라이언트 SDK 가 재연결에 그것을 쓴다. 원래 토큰이 만료돼도 연결과 재연결(신호 재연결, 전체 재연결)은 문제없다(E8). 새로 `connect` 할 때만 우리 서버의 토큰(TTL 10분)이 필요하다.

## 3. 환경

| 항목 | 값 |
|---|---|
| SFU | `livekit/livekit-server:v1.13.11 --dev`(키 `devkey`/`secret`), host 네트워크, 신호 17880, RTC TCP 17881 / UDP 17882 (`V1-livekit-subscription/lk.yaml`) |
| 클라이언트 | `livekit-client` 2.23.0(브라우저 SDK, 웹이 쓸 것), 헤드리스 Chromium(Playwright 1.64.1), 가짜 마이크(`--use-fake-device-for-media-stream`, 연속 비프) |
| 서버 SDK | `livekit-server-sdk` 2.19.2(Node), `RoomServiceClient` |
| 판정 | 클라이언트 이벤트(`TrackSubscribed`/`Unsubscribed`, `TrackSubscriptionPermissionChanged`, `ParticipantPermissionsChanged`, `Disconnected`) + **수신 RTP 바이트**. E1–E10 은 구독된 트랙의 `receiver.getStats()` 를 읽는다. 이 값은 트랙이 없으면 0 이므로 거부된 쪽(M, N)에서는 "구독된 트랙 없음" 과 같은 뜻이고, 그쪽의 실제 근거는 `not_allowed` 상태와 허용된 쪽의 양성 대조(L 의 바이트)다. §5.4b(E5r)은 SDK 를 거치지 않고 페이지의 **모든 `RTCPeerConnection`** 의 `inbound-rtp`(audio) `bytesReceived` 를 100ms 마다 읽어 (PC, SSRC)별 최댓값을 더한다. 사라진 수신기의 바이트도 남는다. |

`@livekit/rtc-node` 1.2.1 은 `setTrackSubscriptionPermissions` 가 없어서 쓰지 않았다.

## 4. 후보 API 조사 (v1.13.11 / 서버 SDK 2.19.2)

- RoomService 메서드: `CreateRoom`, `ListRooms`, `DeleteRoom`, `UpdateRoomMetadata`, `ListParticipants`, `GetParticipant`, `RemoveParticipant`, `ForwardParticipant`, `MoveParticipant`, `MutePublishedTrack`, `UpdateParticipant`, `UpdateSubscriptions`, `SendData`. **발화자의 트랙 구독 권한을 서버가 정하는 API 는 없다.**
- `ParticipantPermission`: `canSubscribe`, `canPublish`, `canPublishData`, `canPublishSources`, `hidden`, `recorder`, `canUpdateMetadata`, `agent`, `canSubscribeMetrics`, `canManageAgentSession`. 구독은 `canSubscribe` 하나(전부 아니면 없음). 발화자별 목록이 없다. `canSubscribeMetrics` 는 클라이언트 지표 구독이고 소리와 상관없다.
- 발화자별 ACL 은 신호 메시지 `UpdateSubscriptionPermissions`(클라이언트 → 서버)뿐이다. 브라우저 SDK 의 `localParticipant.setTrackSubscriptionPermissions(allParticipantsAllowed, [{ participantIdentity, allowAll, allowedTrackSids }])`.

## 5. 결과

방 하나에 발화자 A, B(가짜 마이크), 듣는 사람 L, M, N, S. 별도 표시가 없으면 `autoSubscribe=false`.

### 5.1 듣는 사람 스스로 구독 (E1)

`publication.setSubscribed(true)` → `TrackSubscribed`, 바이트 6592. `canSubscribe=true` 면 방 안의 누구든 구독할 수 있다(기본값).

### 5.2 서버 `UpdateSubscriptions` (E2, E3)

| 조치 | 결과 |
|---|---|
| `updateSubscriptions(L, [B], true)` (L 은 B 를 원하지 않음) | L 에 `TrackSubscribed B`, 바이트 6570. **서버가 구독시킬 수 있다.** 클라이언트 SDK 의 `publication.isSubscribed` 는 `false` 로 남는다(SDK 는 자기 "원함" 상태만 본다) |
| `updateSubscriptions(L, [A], false)` | L 에 `TrackUnsubscribed A`, 상태 `desired`. 끊긴다 |
| 그 뒤 L 이 `setSubscribed(true)` | **다시 구독됨**(`TrackSubscribed A`, 바이트 6570). 서버 강제 해제는 클라이언트가 되돌린다 |

### 5.3 서버 `UpdateParticipant(canSubscribe=false)` (E4)

| 조치 | 결과 |
|---|---|
| `updateParticipant(L, { permission: { canSubscribe: false } })` | L 에 `ParticipantPermissionsChanged` + 새 토큰, 구독 중이던 A, B 모두 `TrackUnsubscribed`. 바이트 증가 0 |
| L 이 스스로 `setSubscribed(true)` | 상태 `desired` 에 머묾, 바이트 0. **막힌다** |
| 서버 `updateSubscriptions(L, [A, B], true)` | 바이트 0. **서버도 `canSubscribe=false` 를 넘지 못한다** |
| `canSubscribe=true` 로 되돌림 | 서버가 원래 원하던 구독(A, 그리고 서버가 강제했던 B)을 **스스로 다시 붙인다** |

`canSubscribe` 는 SFU 가 강제하지만 전부 아니면 없음이다. "S 만" 을 표현하지 못한다. 쓸모는 "아무도 못 듣는 사람"(가청 집합이 빈 사람)을 막는 것 정도인데, 그것도 발화자 쪽 권한이 이미 막는다.

### 5.4 발화자 쪽 구독 권한 (E5, E10)

| 조치 | 결과 |
|---|---|
| A: `setTrackSubscriptionPermissions(false, [{ participantIdentity: "L", allowAll: true }])`, L·M 이 구독 | L: 구독, 바이트 5922. M: `TrackSubscriptionPermissionChanged A not_allowed`, 상태 `desired`, 바이트 0 |
| 서버 `updateSubscriptions(M, [A], true)` | M 바이트 0. **서버 API 로도 발화자 거부를 뚫지 못한다** |
| A 가 L 을 뺌(`false, []`), L 은 구독 중 | L 에 `not_allowed` → `TrackUnsubscribed`, 바이트 증가 0. 진행 중인 구독도 끊긴다 |
| A 가 L·M 을 다시 허용 | L·M 모두 **스스로 다시 구독**(SDK 가 원함 상태를 기억). 클라이언트가 다시 부를 필요 없음 |
| A 전체 재연결(`simulateScenario("full-reconnect")`) 뒤 M 이 다시 구독 | M 여전히 `not_allowed`, 바이트 0. 권한이 재연결 뒤에도 남는다(재연결 **중** 은 §5.4b 에서 따로 쟀다) |
| **마이크 켜기 전에** A 가 L 만 허용, M 은 `autoSubscribe=true` 로 먼저 들어와 있음 (E10) | M: 처음부터 `not_allowed`, 바이트 0. L: 구독, 바이트 9611. 첫 패킷부터 막힌다 |
| 그 뒤 들어온 N(`autoSubscribe=true`) | `not_allowed`, 바이트 0 |
| A 가 트랙을 내리고 다시 발행(새 트랙 sid) | L 은 새 트랙을 자동으로 구독(바이트 9653), M 은 `not_allowed`. identity 단위 `allowAll` 이 새 트랙에도 적용된다 |

### 5.4b 발화자 전체 재연결 중의 누출 창 (E5r, 리뷰 I2)

§5.4 의 E5e 는 재연결 **뒤에** M 을 다시 구독시켜 쟀기 때문에 재연결 **중의** 순간적인 구독을 놓칠 수 있었다. 그래서 다시 쟀다(`e5r.mjs`).

- 구성: 바깥 사람 O(`autoSubscribe=true`, **한 번도 건드리지 않음**, 처음부터 방에 있음), 허용된 L(`autoSubscribe=true`), 발화자 A 는 연결 → `perms(false, [L])` → 마이크.
- A 가 차례로 `full-reconnect`, `resume-reconnect`, `signal-reconnect`, `full-reconnect` 를 하고, 매번 8초 동안 O 의 모든 PC 수신 바이트를 100ms 마다 읽었다.

| A 의 시나리오 | A 참가자 sid | O 누적 수신 오디오 바이트(모든 PC) | L 누적 |
|---|---|---|---|
| 시작(2초) | `PA_xRY…` | 0 | 14 935 |
| `full-reconnect` | `PA_xRY…` → `PA_E56…`(새 참가자) | 0 | 37 610 |
| `resume-reconnect` | `PA_E56…` → `PA_f3k…`(재개가 실패해 전체 재연결로 넘어감) | 0 | 59 041 |
| `signal-reconnect` | 그대로(`PA_f3k…`) | 0 | 80 177 |
| `full-reconnect` | `PA_f3k…` → `PA_Gog…`(새 참가자) | 0 | 101 855 |

- O 의 **전체** 이벤트 기록에 `subscribed A` 가 한 번도 없다. A 가 새 참가자로 다시 들어올 때마다 `permchanged A not_allowed` 만 있다(4번). 예: A `reconnecting` 331431 → 새 토큰(조인 응답) 331464 → O `not_allowed` 331535 → A `reconnected` 333463(epoch ms 의 끝 6자리). 새 참가자의 권한이 트랙보다 먼저 섰다.
- 왜 그런가(livekit-client 2.23.0 코드): 전체 재연결의 조인 응답이 오면 엔진이 `SignalRestarted` 를 낸다. `LocalParticipant` 는 이 이벤트에서 저장해 둔 권한을 **동기로** 다시 보낸다(`handleReconnected` → `updateTrackSubscriptionPermissions`). 트랙 다시 발행(`Room.handleSignalRestarted` → `republishAllTracks`)은 비동기라서 먼저 트랙을 내리고 `await` 한 뒤에야 `AddTrack` 을 보낸다. 같은 신호 WebSocket 위라 권한이 `AddTrack` 보다 앞선다. 서버 쪽 새 참가자는 기본값 "모두 허용" 으로 시작하지만, 그 기본값으로 발행된 트랙이 생기기 전에 권한이 바뀐다.
- 결론: 이 SDK 버전에서는 재연결 중 누출 창을 재지 못했다(0 바이트). 이 성질은 SDK 의 내부 순서에 기대므로, 웹은 그것만 믿지 않는다. R19 대로 `RoomEvent.Reconnecting` 에서 `setTrackSubscriptionPermissions(false, [])` 를 먼저 걸면, 저장된 값이 "아무도 안 됨" 이 되어 다시 붙은 새 참가자는 아무도 허용하지 않은 채 시작하고, 새 `VoiceAudibleSet` 를 받은 뒤에 연다. 재개(resume)·ICE 재시작은 서버 쪽 참가자와 권한이 그대로라 위험이 더 낮다. SDK 버전을 올릴 때는 V6 라이브 e2e 로 다시 확인한다.

### 5.5 구독하지 않은 발화자의 말하는 표시 (E6)

A 가 말하고(가짜 비프, 중간에 마이크 껐다 켬), L 은 구독 안 함, M 은 A 에게 거부됨, N 은 `canSubscribe=false`, S 는 A 를 구독.

| 듣는 사람 | `ActiveSpeakersChanged` | `A.audioLevel` | 신호 `SpeakersChanged`(엔진 수준) |
|---|---|---|---|
| L (구독 안 함) | 없음 | 계속 0 | 없음 |
| M (거부됨) | 없음 | 계속 0 | — |
| N (`canSubscribe=false`) | 없음 | 계속 0 | — |
| S (구독) | `A, A, "", A, A` | 0.50 … 0.00 … 0.38 | `PA_…=0.42, 0.50, 0.38, 0.50, 0.00, …` |

SDK 가 걸러 낸 것이 아니다. SDK 의 `handleSpeakersChanged` 는 구독 여부를 보지 않는데 엔진에 신호 자체가 오지 않았다(E6b). **서버는 구독한 발화자의 말하기 정보만 보낸다.**

### 5.6 같은 identity (E7)

L 이 들어와 있는 동안 같은 identity `L` 로 새 연결 → 이전 연결이 `Disconnected(reason = 2)`(`DisconnectReason.DUPLICATE_IDENTITY`), 새 연결은 정상, 참가자 목록에는 L 하나.

### 5.7 토큰 (E8, E9)

- 연결 직후 서버가 새 토큰을 내려 준다(`EngineEvent.TokenRefreshed`). TTL 20초로 들어온 연결도 받은 토큰은 `exp - nbf = 600`(10분)이다.
- 권한을 바꾸면(`UpdateParticipant`) 바뀐 권한을 담은 새 토큰이 온다(E4). 재연결해도 서버가 바꾼 권한이 유지된다.
- 원래 토큰이 만료된 뒤(30초 뒤)에도 연결이 살아 있고, `signal-reconnect`·`full-reconnect` 모두 성공한다. 재연결마다 새 토큰(TTL 10분)을 받는다.
- 만료된 토큰으로 **새로** 연결: 만료 29초 뒤는 **받아 준다**, 69초·129초 뒤는 `invalid authorization token: token has invalid claims: token is expired` 로 거절. 서버가 `exp` 에 1분 안쪽의 여유를 둔다. 만료를 정확한 시각으로 믿지 않는다.
- 주기 갱신: 연결해 두기만 해도 서버가 **5분마다** 새 토큰(TTL 10분)을 내려 준다(E9b: 첫 갱신 0초, 다음 300.0초). TTL 10분 안에 항상 갱신되므로 연결 중 만료는 없다.

V4 에 주는 뜻: 웹은 `connect` 할 때만 `POST /api/voice/token` 을 부른다. 연결 중 갱신은 SDK 가 한다. 연결이 완전히 끊겨 `Disconnected` 가 된 뒤 다시 들어갈 때 새 토큰을 받는다.

## 6. 두 방식 비교

| | (a) 발화자 쪽 권한(SFU 강제) | (b) 클라이언트 신뢰 + 서버 강제 해제 |
|---|---|---|
| 변조된 듣는 사람이 먼 사람을 들음 | 불가(E5b, E10) | 가능(E3b): 해제되면 바로 다시 구독 |
| 서버의 LiveKit API 호출 | 없음 | 가청 집합이 바뀔 때마다 `UpdateSubscriptions`(R2: 최대 5Hz × 바뀐 사람) |
| 전제 | 가청 관계가 짝 단위로 대칭 | 없음 |
| 지연 | 발화자가 `VoiceAudibleSet` 를 받아 권한을 거는 시간 | 서버 API 왕복 |

## 7. 하지 않은 것

- 여러 노드(분산 라우팅)와 Redis. 운영도 단일 노드다(ADR-0005).
- 실제 망 지연. 같은 기계에서는 듣는 사람이 `not_allowed` 를 받고 49ms 뒤 `Unsubscribed` 가 왔다(E5c).
- `livekit-cli`(`lk`). 브라우저 SDK 로 실제 웹 경로를 그대로 쓰는 편이 더 직접적이었다.

## 8. 재현 방법

```bash
# SFU (빈 포트, host 네트워크)
docker run -d --name v1-lk-spike --network host \
  -v "$PWD/docs/spikes/V1-livekit-subscription/lk.yaml:/etc/livekit.yaml:ro" \
  livekit/livekit-server:v1.13.11 --dev --config /etc/livekit.yaml

# 스크립트 (Playwright 는 apps/web 의 것, 나머지는 이 폴더에만 설치. 커밋하지 않는다)
cd docs/spikes/V1-livekit-subscription
npm i --no-save livekit-server-sdk@2.19.2 livekit-client@2.23.0
cp node_modules/livekit-client/dist/livekit-client.umd.js lk.js
node e1.mjs   # E1–E4: 스스로 구독, UpdateSubscriptions, canSubscribe
node e5.mjs   # E5–E7: 발화자 쪽 권한, 말하는 표시, 같은 identity
node e6.mjs; node e6b.mjs   # 말하는 표시(클라이언트 이벤트 / 신호 수준)
node e8.mjs   # 토큰 TTL 20초, 만료 뒤 재연결
node e9.mjs   # 7분: 만료 토큰 허용 범위
node e9b.mjs  # 6.5분: 주기 갱신 간격(절대 시각)
node e10.mjs  # 마이크 켜기 전 권한, 늦게 들어온 사람, 다시 발행
PAGE_PORT=17893 node e5r.mjs  # 리뷰 I2: 발화자 재연결 4종 동안 건드리지 않은 바깥 사람의 모든 PC 수신 바이트

docker rm -f v1-lk-spike
```
