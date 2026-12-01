# Loft Web

React가 UI와 입력을, Phaser가 픽셀 공간 렌더링을 맡는 TypeScript 웹 앱입니다. 서버의 공간 snapshot과 변경 이벤트를 적용하고, LiveKit·Web Audio adapter로 음성과 재생을 연결합니다. [루트 README](../../README.md)에서 제품 화면과 전체 아키텍처를 볼 수 있습니다.

![작업실 공간과 함께 듣는 player·재생 큐](../../docs/assets/readme/studio.webp)

## FSD 구조와 상태 소유권

```mermaid
flowchart TD
    app["app · routing / providers / composition"] --> pages
    pages --> widgets
    widgets --> features
    features --> entities
    entities --> shared["shared · transport / UI / audio primitives"]
```

| 경로 | 책임·예시 |
|---|---|
| [src/app](src/app) | router·provider, realtime 및 voice/playback binding 조립 |
| [src/pages](src/pages) | login·onboarding·home·admin 화면 |
| [src/widgets](src/widgets) | world-map·game HUD·가방·친구·쪽지 창 등 화면 덩어리 |
| [src/features](src/features) | 친구 신청, 곡 추가, studio 입장 등 사용자 행동 |
| [src/entities](src/entities) | world·viewer·playback·voice 등 상태와 모델 |
| [src/shared](src/shared) | HTTP·WebSocket transport, 공통 UI·오디오·환경·번역 |

상위 layer가 아래 layer를 참조하며 같은 layer의 다른 slice를 직접 import하지 않습니다. slice 외부에서는 `index.ts(x)` public entry를 씁니다. [eslint.config.js](eslint.config.js)의 boundaries 규칙이 이 제약을 검사합니다.

HTTP 서버 상태는 TanStack Query, 로컬·실시간 모델은 각 entity의 store/session이 맡습니다. Phaser scene에 서버 상태나 HTTP 유스케이스를 숨기지 않습니다. world 모델은 DOM·Phaser와 분리하여 테스트합니다([ADR-0006](../../docs/adr/0006-frontend-fsd-and-state-ownership.md)).

## 실시간 client

[socket-client.ts](src/shared/api/realtime/socket-client.ts)는 `/ws` binary frame을 `@loft/protocol`로 인코딩·디코딩하고 Ping/Pong 시계 추정, backoff, 인증 만료·탭 교체를 구분합니다. `app` binding이 메시지를 각 entity로 전달합니다. transport 자체는 화면의 업무 규칙을 소유하지 않습니다.

[world 모델](src/entities/world/model/world.ts)은 층·방 scope와 sequence를 적용합니다. snapshot의 기준점 이후 변경을 처리하고 gap이나 역전에는 snapshot을 다시 요청합니다. 재연결은 snapshot으로 복구하며 `4409` 탭 교체는 다른 탭과 서로 재접속하지 않도록 멈춥니다.

playback은 server clock과 version이 있는 전체 상태를 사용합니다. 무대·talkback은 world, 곡의 타임라인은 playback이 소유합니다. 음성의 듣기 대상은 world의 `VoiceAudibleSet`이고 미디어는 LiveKit으로 흐릅니다. [world-map README](src/widgets/world-map/README.md)와 [ADR-0017](../../docs/adr/0017-perform-decode-and-stage-ownership.md)을 참조합니다.

## 인증 복구

[refresh-coordinator.ts](src/shared/api/http/refresh-coordinator.ts)는 HTTP·업로드·socket renewal이 공유합니다. pre-controller 인증 실패 헤더와 `SEC-901`·`SEC-903`을 가진 401만 복구 대상으로 삼습니다. 단일 탭의 동시 요청은 single flight, 탭 간 조정은 지원되는 Web Locks·BroadcastChannel을 사용합니다. cookie와 CSRF header를 갱신한 뒤 재사용 가능한 요청만 제한적으로 다시 보냅니다. stream body를 임의 재전송하지 않습니다.

인증 발급·refresh family 회전은 [identity](../server/contexts/identity/README.md)가 담당합니다. 웹은 인증 토큰을 localStorage에 저장하지 않습니다. TEMP 온보딩과 ACCESS 로그인 상태를 나누고 logout generation으로 대기 중인 복구를 무효화합니다([ADR-0053](../../docs/adr/0053-jwt-verification-and-identity-issuance.md)).

## 브라우저와 오디오

[browser-support.ts](src/shared/lib/browser-support.ts)가 core·voice·performListen·perform API를 각각 검사합니다. 기본 입장만 전체 gate로 막고, 음성·공연은 지원하지 않는 기능에 안내·fallback을 적용합니다. 공연 송신은 PC Chromium 경로입니다. [ADR-0021](../../docs/adr/0021-capability-based-browser-support.md)이 Safari·Firefox와 수신 변환 경로를 설명합니다.

## 실행과 계약

루트에서 `corepack pnpm dev`로 서버와 웹을 함께 실행합니다. 환경 설정과 개발 로그인은 [개발 안내](../../docs/development.md)에 있습니다. 웹만 실행할 때는 `corepack pnpm --filter @loft/web dev`를 사용합니다. Vite의 proxy·환경 설정은 [vite.config.ts](vite.config.ts)에 있습니다.

[schema.d.ts](src/shared/api/http/schema.d.ts)는 서버의 커밋된 OpenAPI에서 생성합니다.

```sh
corepack pnpm --filter @loft/web gen:api
corepack pnpm --filter @loft/web lint
corepack pnpm --filter @loft/web typecheck
corepack pnpm --filter @loft/web test
corepack pnpm --filter @loft/web build
```

## 테스트

Vitest·Testing Library로 모델과 UI를, MSW로 HTTP 상호작용을 검증합니다. [api-schema.test.ts](test/api-schema.test.ts)는 생성 계약 전체가 최신인지 비교합니다. [playwright.config.ts](playwright.config.ts)의 hermetic 화면 테스트는 실제 서버 없이 API를 stub하고 실제 backend로 새 요청이 새지 않도록 proxy를 차단합니다. [live e2e](e2e/live/README.md)는 임시 인프라·실제 서버로 인증과 실시간 흐름을 확인합니다.

루트에서 `corepack pnpm e2e:hermetic`, `corepack pnpm e2e:live`를 실행합니다. Playwright retry는 0이며 실패 trace를 남깁니다. media 경로의 별도 검증과 실제 기기 확인은 [LiveKit 안내](../../infra/livekit/README.md)를 참조합니다.

## React와 Phaser가 만나는 지점

서버 상태의 중심은 [world 모델](src/entities/world/model/world.ts)입니다. React와 Phaser는 같은 world session을 관찰하며 렌더러 안에 별도의 서버 상태를 만들지 않습니다. React는 창·HUD와 접근 가능한 입력을, Phaser는 지도·아바타·보간·깊이 정렬을 맡습니다.

[map-session.ts](src/widgets/world-map/model/map-session.ts)가 입력과 구독의 수명을, [engine.ts](src/widgets/world-map/ui/engine.ts)가 Phaser 그리기를 담당합니다. app의 [realtime-connection.ts](src/app/realtime-connection.ts)가 socket과 각 entity binding을 조립합니다. 화면을 닫을 때 구독·scene·audio 자원을 같은 소유자가 정리하도록 수명을 맞춥니다.

## 실시간 복구와 refresh 조정

여러 요청과 socket 만료가 동시에 발생했을 때 갱신을 어떻게 공유하는지 보여 줍니다. 실제 복구 대상은 안전하게 재사용할 수 있는 요청으로 제한합니다.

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

인증 오류라고 모든 401을 재전송하지 않습니다. `SEC-901`·`SEC-903`과 pre-controller 헤더가 있어야 하며 업무 처리 중 실패에는 같은 복구를 적용하지 않습니다. socket `4401`·탭 교체 `4409`는 만료 `4410`과 구분합니다. refresh 성공 응답을 잃으면 후속 bearer를 알아낼 수 없으므로 재로그인이 필요할 수 있습니다.

## 오디오 경로

일반 음성과 공연 수신을 구분해 어떤 경우에 시간 정렬이 추가되는지 보여 줍니다.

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

[perform sender](src/features/perform-voice/lib/sender.ts)는 공유 곡 기준점과 마이크 보정을 사용하고, [receiver](src/features/perform-voice/lib/receiver.ts)는 timestamp·decoder 지연을 보정해 청중의 곡 기준점에 맞춥니다. 정렬된 출력의 소유권을 얻은 동안만 일반 NetEq 출력을 음소거하고, 실패하면 일반 음성 경로로 돌아갑니다. API 존재만으로 모든 기기의 지연·codec 품질이 보장되지는 않습니다.

[codec-delay](src/shared/lib/codec-delay/README.md)는 직접 만든 pulse fixture로 실제 decoder 지연을 측정합니다. runtime에서 새 음원을 encode하지 않습니다. 일반 SoundCloud 재생은 별도의 외부 player 경로이며 이 공연 PCM 정렬 경로와 같지 않습니다.

## 검증 계층을 고르는 기준

| 계층 | 확인하는 것 | 코드 출발점 |
|---|---|---|
| 순수 모델·Vitest | sequence, backoff, 큐·오디오 시간 계산 | `src/entities`, `src/shared/api/realtime`, `src/features/perform-voice/model` |
| UI·Testing Library / MSW | 사용자 입력과 HTTP 성공·실패 상태 | `*.test.tsx`, `src/shared/api/mocks` |
| Hermetic Playwright | 실제 브라우저 layout·입력, API는 stub | [playwright.config.ts](playwright.config.ts) |
| Live Playwright | 실제 인증·DB·WebSocket 조립 | [live 안내](e2e/live/README.md) |
| Media·실기기 | 실제 음성·공연 정렬과 브라우저 차이 | [LiveKit 안내](../../infra/livekit/README.md) |
