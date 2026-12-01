# Loft Web

TypeScript 웹 앱입니다. UI와 입력은 React, 픽셀 공간 렌더링은 Phaser가 맡습니다. 서버가 보낸 공간 snapshot과 변경 이벤트를 적용하고, 음성과 음악 재생은 LiveKit·Web Audio adapter로 처리합니다. 화면과 전체 아키텍처는 [루트 README](../../README.md)에 있습니다.

![작업실 공간과 함께 듣는 player·재생 큐](../../docs/assets/readme/studio.webp)

## 프로젝트 구조

Feature-Sliced Design(FSD)으로 layer와 slice를 나눕니다.

```mermaid
flowchart TD
    app["app · routing / providers / composition"] --> pages
    pages --> widgets
    widgets --> features
    features --> entities
    entities --> shared["shared · transport / UI / audio primitives"]
```

| 경로 | 역할·예시 |
|---|---|
| [src/app](src/app) | router·provider, realtime 및 voice/playback binding 조립 |
| [src/pages](src/pages) | login·onboarding·home·admin 화면 |
| [src/widgets](src/widgets) | world-map, game HUD, 가방·친구·쪽지 창 같은 화면 블록 |
| [src/features](src/features) | 친구 신청, 곡 추가, studio 입장 등 사용자 행동 |
| [src/entities](src/entities) | world, viewer, playback, voice 등의 상태와 모델 |
| [src/shared](src/shared) | HTTP·WebSocket transport, 공통 UI, 오디오, env, i18n |

상위 layer만 하위 layer를 참조하고, 같은 layer의 다른 slice는 직접 import하지 않습니다. slice 밖에서는 `index.ts(x)` public API로만 접근합니다. [eslint.config.js](eslint.config.js)의 boundaries 규칙으로 검사합니다.

### 상태 관리

HTTP로 가져오는 서버 상태는 TanStack Query가, 로컬·실시간 상태는 entity별 store/session이 관리합니다. Phaser scene 안에 서버 상태나 HTTP 호출을 두지 않습니다. world 모델은 DOM·Phaser 없이 테스트합니다([ADR-0006](../../docs/adr/0006-frontend-fsd-and-state-ownership.md)).

## React와 Phaser

서버 상태는 [world 모델](src/entities/world/model/world.ts)에 모입니다. React와 Phaser는 같은 world session을 구독하고, renderer 안에 서버 상태를 따로 두지 않습니다. React는 창·HUD와 접근성 있는 입력을, Phaser는 지도·아바타·보간·depth 정렬을 맡습니다.

[map-session.ts](src/widgets/world-map/model/map-session.ts)가 입력과 구독의 lifecycle을, [engine.ts](src/widgets/world-map/ui/engine.ts)가 Phaser 렌더링을 담당합니다. app의 [realtime-connection.ts](src/app/realtime-connection.ts)가 socket과 entity binding을 연결합니다. 화면을 닫으면 구독·scene·audio 자원을 만든 쪽에서 함께 정리합니다.

## WebSocket client

[socket-client.ts](src/shared/api/realtime/socket-client.ts)는 `/ws` binary frame을 `@loft/protocol`로 encode/decode합니다. Ping/Pong으로 서버 clock을 추정하고, backoff 재연결을 하며, 인증 만료와 탭 교체를 구분합니다. `app`의 binding이 메시지를 각 entity로 넘기고, transport에는 화면 로직을 두지 않습니다.

[world 모델](src/entities/world/model/world.ts)은 층·방 scope와 sequence를 적용합니다. snapshot 이후의 변경을 순서대로 반영하고, gap이나 순서 역전이 보이면 snapshot을 다시 요청합니다. 재연결 후에도 snapshot으로 복구합니다. `4409`(탭 교체)를 받으면 두 탭이 서로 번갈아 재접속하지 않도록 재연결을 멈춥니다.

playback은 server clock과, version이 붙은 전체 상태를 씁니다. 무대·talkback은 world가, 곡 타임라인은 playback이 소유합니다. 음성을 들을 대상은 world의 `VoiceAudibleSet`으로 정해지고, 미디어는 LiveKit으로 전달됩니다. 자세한 내용은 [world-map README](src/widgets/world-map/README.md)와 [ADR-0017](../../docs/adr/0017-perform-decode-and-stage-ownership.md)에 있습니다.

## Token refresh

[refresh-coordinator.ts](src/shared/api/http/refresh-coordinator.ts)는 HTTP, 업로드, socket 재연결이 함께 씁니다.

- HTTP 자동 refresh 대상: `SEC-901`·`SEC-903` 401이면서 `X-Loft-Auth-Failure: pre-controller` header가 있는 응답만
- 같은 탭: single flight로 동시에 들어온 갱신 요청을 진행 중인 refresh 하나에 합침
- 여러 탭: 브라우저가 지원하면 Web Locks와 BroadcastChannel로 조정
- refresh 후 cookie와 CSRF header를 갱신하고, 다시 보낼 수 있는 요청만 제한적으로 재전송. stream body는 재전송하지 않음

token 발급과 refresh family rotation은 [identity](../server/contexts/identity/README.md)에 있습니다. 웹은 인증 token을 localStorage에 저장하지 않습니다. TEMP(온보딩)와 ACCESS(로그인) 상태를 구분하고, logout generation으로 대기 중인 refresh를 무효화합니다([ADR-0053](../../docs/adr/0053-jwt-verification-and-identity-issuance.md)).

```mermaid
sequenceDiagram
    participant UI as HTTP / upload / socket
    participant C as Refresh coordinator
    participant T as 다른 탭
    participant S as Server
    UI->>S: 요청 또는 socket frame
    S-->>UI: pre-controller 401 또는 close 4410
    UI->>C: recover / renew
    C->>C: single flight + 지원 시 Web Lock
    C->>S: POST /api/auth/refresh + CSRF
    S-->>C: 204 + 새 cookies
    C-->>T: BroadcastChannel refreshed
    C-->>UI: 요청 1회 재전송 / socket 재연결
    Note over C,S: 409는 짧게 경합 재확인, 401은 logout 전파
```

controller에 도달한 뒤의 실패는 자동 refresh하지 않습니다. socket `4401`과 탭 교체 `4409`는 만료 `4410`과 다르게 처리합니다. refresh 성공 응답이 유실되면 새 token을 알 수 없으므로 다시 로그인해야 할 수 있습니다.

## 브라우저 지원과 오디오

[browser-support.ts](src/shared/lib/browser-support.ts)가 core, voice, performListen, perform API 지원 여부를 각각 검사합니다. 입장 자체는 core만 검사하고, 음성·공연은 지원하지 않으면 안내 문구나 fallback을 보여 줍니다. 공연 송신은 PC Chromium만 지원합니다. Safari·Firefox와 수신 쪽 변환 경로는 [ADR-0021](../../docs/adr/0021-capability-based-browser-support.md)에 있습니다.

일반 음성과 공연 수신의 오디오 경로입니다. NetEq는 WebRTC의 jitter buffer이자 기본 음성 재생 경로이고, 공연 수신에만 시간 정렬이 추가됩니다.

```mermaid
flowchart LR
    Mic[마이크] --> LiveKit[LiveKit WebRTC]
    LiveKit --> Normal["일반 NetEq 재생"]
    LiveKit --> Encoded["공연 encoded audio hook"]
    Encoded --> Decoder["WebCodecs decoder"]
    Decoder --> Ring["AudioWorklet ring buffer"]
    Song["업로드 MP3"] --> WebAudio["공유 AudioContext / song anchor"]
    WebAudio --> Output[출력]
    Ring --> Output
    Delay["codec-delay 측정"] --> Decoder
    Delay --> WebAudio
```

[perform sender](src/features/perform-voice/lib/sender.ts)는 공유된 곡 기준점과 마이크 지연 보정을 쓰고, [receiver](src/features/perform-voice/lib/receiver.ts)는 timestamp와 decoder 지연을 보정해 청중 쪽 곡 기준점에 맞춥니다. 정렬된 출력을 쓰는 동안에만 일반 NetEq 출력을 mute하고, 실패하면 일반 음성 경로로 돌아갑니다. API가 있다고 모든 기기에서 지연이나 codec 품질이 보장되지는 않습니다.

[codec-delay](src/shared/lib/codec-delay/README.md)는 직접 만든 pulse fixture로 실제 decoder 지연을 측정합니다. runtime에 새 음원을 encode하지는 않습니다. SoundCloud 재생은 외부 player를 쓰는 별도 경로이고, 공연용 PCM 정렬과는 관계없습니다.

## 로컬 실행

루트에서 `corepack pnpm dev`를 실행하면 서버와 웹이 함께 뜹니다. env 설정과 dev login은 [개발 가이드](../../docs/development.md)에 있습니다. 웹만 띄우려면 `corepack pnpm --filter @loft/web dev`를 실행합니다. Vite proxy와 env 설정은 [vite.config.ts](vite.config.ts)에 있습니다.

[schema.d.ts](src/shared/api/http/schema.d.ts)는 서버에 커밋된 OpenAPI 파일에서 생성합니다.

```sh
corepack pnpm --filter @loft/web gen:api
corepack pnpm --filter @loft/web lint
corepack pnpm --filter @loft/web typecheck
corepack pnpm --filter @loft/web test
corepack pnpm --filter @loft/web build
```

## 테스트

- Vitest·Testing Library: 모델과 UI
- MSW: HTTP 요청·응답
- [api-schema.test.ts](test/api-schema.test.ts): 생성된 API 타입이 최신인지 전체 비교
- hermetic e2e([playwright.config.ts](playwright.config.ts)): 실제 서버 없이 API를 stub하고, 실제 backend로 요청이 나가지 않도록 proxy를 막음
- [live e2e](e2e/live/README.md): 임시 인프라와 실제 서버로 인증·실시간 흐름 확인

e2e는 루트에서 `corepack pnpm e2e:hermetic`, `corepack pnpm e2e:live`로 실행합니다. Playwright retry는 0이고, 실패하면 trace를 남깁니다. 미디어 경로와 실제 기기 테스트는 [LiveKit 문서](../../infra/livekit/README.md)에 있습니다.

| 종류 | 대상 | 위치 |
|---|---|---|
| 순수 모델·Vitest | sequence, backoff, 큐·오디오 시간 계산 | `src/entities`, `src/shared/api/realtime`, `src/features/perform-voice/model` |
| UI·Testing Library / MSW | 사용자 입력과 HTTP 성공·실패 상태 | `*.test.tsx`, `src/shared/api/mocks` |
| Hermetic Playwright | 실제 브라우저 layout·입력, API는 stub | [playwright.config.ts](playwright.config.ts) |
| Live Playwright | 실제 인증·DB·WebSocket 연동 | [live e2e 문서](e2e/live/README.md) |
| Media·실기기 | 실제 음성·공연 정렬과 브라우저별 차이 | [LiveKit 문서](../../infra/livekit/README.md) |
