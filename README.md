<p align="center">
  <img src="apps/web/public/assets/art/props/easel/studio-easel.png" width="80" alt="Loft의 픽셀아트 이젤">
</p>
<h1 align="center">Loft</h1>
<p align="center">픽셀아트 건물에서 아바타로 만나 함께 음악을 듣는 웹 서비스</p>
<p align="center">
  <img src="https://img.shields.io/badge/Java-21-ED8B00" alt="Java 21">
  <img src="https://img.shields.io/badge/Spring_Boot-3.5-6DB33F" alt="Spring Boot 3.5">
  <img src="https://img.shields.io/badge/React-19-61DAFB" alt="React 19">
  <img src="https://img.shields.io/badge/TypeScript-5.9-3178C6" alt="TypeScript 5.9">
  <img src="https://img.shields.io/badge/PostgreSQL-17-4169E1" alt="PostgreSQL 17">
  <img src="https://img.shields.io/badge/Redis-7.4-FF4438" alt="Redis 7.4">
  <img src="https://img.shields.io/badge/LiveKit-WebRTC-000000" alt="LiveKit WebRTC">
</p>
<p align="center">
  <a href="https://loft.jeeklee.com">Live</a> ·
  <a href="#주요-기능">주요 기능</a> ·
  <a href="#아키텍처">아키텍처</a> ·
  <a href="#로컬-실행">로컬 실행</a> ·
  <a href="docs/adr">ADR</a>
</p>

![Loft 홀 화면](docs/assets/readme/hero.webp)

Loft는 픽셀아트로 만든 음악 건물입니다. 아바타로 홀을 걸으며 이웃과 음성으로 대화하고, 작업실에 들어가 같은 곡을 듣고, 녹음 부스에서 노래할 수 있습니다. 마음에 드는 곡은 가방에 모아 두고, 친구에게 쪽지를 보내거나 내 작업실에서 모임을 열 수도 있습니다.

## Highlights

- 서버 권위(server-authoritative) [world actor](apps/server/contexts/world/README.md): 이동·좌석·듣기 관계를 actor가 순서대로 처리하고 snapshot으로 복구
- 빌드에서 검사하는 모듈 경계: context 10개를 각각 4개 module로 나누고 [ArchUnit·Gradle 규칙](apps/server/README.md)으로 의존 방향 검사
- [Transactional outbox](apps/server/shared/support/event/README.md)와 이름 기반 이벤트: 저장, 재시도, consumer 간 순서 보장
- [JWT와 refresh token rotation](apps/server/contexts/identity/README.md): token 재사용 탐지. 웹의 refresh coordinator가 여러 요청·탭의 갱신을 조정
- [protobuf](packages/protocol/README.md) 정의 하나에서 Java·TypeScript 코드 생성. [픽셀아트](packages/art/README.md)도 코드로 생성하고 byte 단위로 비교
- 단위 테스트, Testcontainers, hermetic e2e, 실제 서버를 띄우는 live e2e로 나눈 [테스트 구성](docs/development.md)

### 규모

| 항목 | 수 | 기준 |
|---|---|---|
| Bounded context | 10개 | `settings.gradle.kts`에 네 layer로 등록된 context |
| ADR | 54개 | `docs/adr/*.md` 파일. 0037번은 문서 두 개 |
| DB migration | 44개 | `shared/setting/database`의 `V*__*.sql` |
| Java 단위·구조 테스트 | 317개 파일 | `src/test/**/*Test.java` |
| Java 통합 테스트 | 91개 파일 | `src/test/**/*IT.java` |
| 웹 단위·컴포넌트 테스트 | 312개 파일 | 웹 `src`·`test`의 `*.test.ts(x)` |
| Playwright 시나리오 파일 | hermetic 64 / live 35 | `e2e/*.spec.ts` / `e2e/live/*.spec.ts` |
| Protocol 테스트 | 12개 파일 | `packages/protocol`의 `*.test.ts` |

모두 소스 파일 개수입니다. test case 수나 통과 수가 아닙니다.

## 주요 기능

<table>
  <tr>
    <td width="50%" valign="top">
      <h3>온보딩</h3>
      <a href="docs/assets/readme/onboarding.webp"><img src="docs/assets/readme/onboarding.webp" width="100%" alt="닉네임과 아바타를 고르는 온보딩 화면"></a>
      <p>Google로 로그인한 뒤 닉네임과 아바타를 고릅니다. 같은 닉네임은 네 자리 태그로 구분하고, 아바타는 여러 레이어를 조합해 만듭니다.</p>
    </td>
    <td width="50%" valign="top">
      <h3>홀</h3>
      <a href="docs/assets/readme/hall.webp"><img src="docs/assets/readme/hall.webp" width="100%" alt="아바타들이 말풍선으로 인사하는 홀"></a>
      <p>홀을 걷거나 의자에 앉고, 말풍선과 이모지로 인사합니다. 가까이 있거나 같은 작업실에 있는 사람의 음성이 들립니다.</p>
    </td>
  </tr>
  <tr>
    <td width="50%" valign="top">
      <h3>작업실에서 함께 듣기</h3>
      <a href="docs/assets/readme/studio.webp"><img src="docs/assets/readme/studio.webp" width="100%" alt="작업실의 player와 재생 큐"></a>
      <p>큐에 곡을 넣으면 같은 작업실의 모두가 같은 재생 상태를 공유합니다. 작업실 기본 playlist와 방문자 큐를 함께 운영할 수 있습니다.</p>
    </td>
    <td width="50%" valign="top">
      <h3>녹음 부스</h3>
      <a href="docs/assets/readme/perform.webp"><img src="docs/assets/readme/perform.webp" width="100%" alt="녹음 부스 공연 화면"></a>
      <p>업로드한 음원에 맞춰 부스에서 공연하고 talkback으로 이야기합니다. 곡 타임라인과 무대 상태는 따로 관리합니다.</p>
    </td>
  </tr>
  <tr>
    <td width="50%" valign="top">
      <h3>가방</h3>
      <a href="docs/assets/readme/library.webp"><img src="docs/assets/readme/library.webp" width="100%" alt="곡과 폴더가 있는 가방"></a>
      <p>업로드한 음악과 SoundCloud 곡을 가방(인벤토리)에 저장하고 폴더로 정리합니다. 고른 곡은 작업실 큐에 넣을 수 있습니다.</p>
    </td>
    <td width="50%" valign="top">
      <h3>친구</h3>
      <a href="docs/assets/readme/friends.webp"><img src="docs/assets/readme/friends.webp" width="100%" alt="친구 목록과 작업실 방문"></a>
      <p>친구의 접속 상태를 보고 친구 작업실에 놀러 갑니다. 친구 신청과 수신 설정을 지원합니다.</p>
    </td>
  </tr>
  <tr>
    <td width="50%" valign="top">
      <h3>쪽지</h3>
      <a href="docs/assets/readme/social.webp"><img src="docs/assets/readme/social.webp" width="100%" alt="1:1 쪽지 대화"></a>
      <p>1:1 쪽지를 주고받고 읽음 상태를 확인합니다. 수신 설정과 차단도 지원합니다.</p>
    </td>
    <td width="50%" valign="top">
      <h3>알림</h3>
      <a href="docs/assets/readme/notifications.webp"><img src="docs/assets/readme/notifications.webp" width="100%" alt="알림함"></a>
      <p>친구 신청, 작업실 분양 결과, 쪽지, 친구 공연 소식을 알림함에서 확인합니다. 읽음 처리와 수신 설정을 지원합니다.</p>
    </td>
  </tr>
  <tr>
    <td width="50%" valign="top">
      <h3>게시판</h3>
      <a href="docs/assets/readme/board.webp"><img src="docs/assets/readme/board.webp" width="100%" alt="홀 게시판"></a>
      <p>홀 공지, 작업실 공지, 모임 일정을 봅니다. 진행 중인 모임으로 바로 이동할 수도 있습니다.</p>
    </td>
    <td width="50%" valign="top">
      <h3>작업실 관리</h3>
      <a href="docs/assets/readme/management.webp"><img src="docs/assets/readme/management.webp" width="100%" alt="작업실 디자인 선택 화면"></a>
      <p>분양받은 작업실의 디자인과 문 사진·명패·소개를 정합니다. 잠금, 단골, 공지, 모임도 여기서 관리합니다.</p>
    </td>
  </tr>
</table>

### 모바일

작은 화면에서는 터치로 이동하고 메뉴를 엽니다. 브라우저 API는 기능별로 지원 여부를 검사하고, 공연 송신은 PC Chromium에서만 지원합니다([ADR-0021](docs/adr/0021-capability-based-browser-support.md)).

<table align="center">
  <tr>
    <th>홀</th>
    <th>가방</th>
  </tr>
  <tr>
    <td><img src="docs/assets/readme/phone-hall.webp" width="260" alt="휴대폰의 홀과 터치 HUD"></td>
    <td><img src="docs/assets/readme/phone-library.webp" width="260" alt="휴대폰의 가방과 폴더"></td>
  </tr>
</table>

## 아키텍처

### 시스템 구성

```mermaid
flowchart LR
    Web["Web · React / Phaser"] <-->|"HTTP API"| Server["Spring Boot · 10 contexts"]
    Web <-->|"/ws · binary protobuf"| Server
    Server <-->|"JPA / JDBC · outbox"| PG[(PostgreSQL)]
    Server <-->|"refresh family / OAuth state"| Redis[(Redis)]
    Server -->|"token / participant API"| LiveKit[LiveKit]
    Web <-->|"WebRTC audio"| LiveKit
    Server -->|"write / signed read URL"| Storage["Object storage · local / OCI"]
    Web -->|"audio / cover read"| Storage
    Google[Google OAuth] --> Server
```

- HTTP: 계정·관계·목록의 명령과 조회
- WebSocket: 공간·재생 상태 동기화
- LiveKit: 음성 미디어 전달
- PostgreSQL: 영속 데이터와 outbox
- Redis: 인증 상태. 재시작하면 refresh 상태가 사라져 다시 로그인해야 함

건물 하나의 위치·좌석·입장·듣기 집합은 world actor 하나가 처리합니다. actor는 명령을 한 번에 하나씩 처리하므로 공유 상태의 변경 순서가 하나로 정해집니다. 외부 I/O는 actor 밖에서 하고, 변경은 20 Hz 위치 batch와 층·방별 sequence로 내려보냅니다. 클라이언트는 snapshot을 기준으로 상태를 복원합니다. 지금은 world 상태가 단일 인스턴스의 메모리에 있습니다([ADR-0002](docs/adr/0002-single-instance-in-memory-authority.md), [world](apps/server/contexts/world/README.md)).

### Bounded Context

Bounded context(BC) 간 주요 의존 관계입니다. 화살표는 호출하는 쪽에서 호출되는 쪽으로 향합니다. 허용된 의존 전체와 남아 있는 adapter 예외는 [Context Map](docs/CONTEXT_MAP.md)에 있습니다.

```mermaid
flowchart LR
    world --> identity
    world <--> studio
    world <--> social
    playback --> world
    playback --> studio
    playback <--> track
    voice --> world
    moderation --> world
    notification --> social
    notification --> studio
    bulletin --> identity
```

| Context | 담당 |
|---|---|
| [identity](apps/server/contexts/identity/README.md) | 계정, 온보딩, 닉네임, 인증 token 발급 |
| [world](apps/server/contexts/world/README.md) | 위치, 입장, 좌석, 듣기 집합, 무대 |
| [studio](apps/server/contexts/studio/README.md) | 작업실 분양, 권한, 꾸미기, 공지, 모임 |
| [playback](apps/server/contexts/playback/README.md) | 재생 큐, playlist, 타임라인 |
| [track](apps/server/contexts/track/README.md) | 곡 업로드, 커버, 가방, 폴더 |
| [voice](apps/server/contexts/voice/README.md) | LiveKit token 발급, 참가자 제거 |
| [social](apps/server/contexts/social/README.md) | 친구, 쪽지, 차단 |
| [notification](apps/server/contexts/notification/README.md) | 알림함, 수신 설정, 읽음 |
| [moderation](apps/server/contexts/moderation/README.md) | 사람·문 사진·쪽지 신고 |
| [bulletin](apps/server/contexts/bulletin/README.md) | 홀 게시판, 마지막 확인 시각 |

### 모듈 구조

BC마다 api·app·domain·infra 네 module로 나눕니다.

```mermaid
flowchart LR
    API["api · HTTP / WS / event / internal"] --> App["app · use cases / ports"]
    App --> Domain["domain · model / rules"]
    Infra["infra · persistence / outbound"] --> App
    Infra --> Domain
    Domain --> Kernel[shared/kernel]
    Infra --> Support["shared/support · event / concurrency"]
    Infra --> Setting["shared/setting · database / redis / storage"]
    API --> Transport["shared/support · security / realtime / event"]
    Runnable["runnable/server · composition"] --> API
    Runnable -. "runtime assembly" .-> Infra
```

의존 방향은 `api → app → domain ← infra`입니다. app은 자기 port로 외부 기능을 요청하고 infra가 port를 구현합니다. 다른 BC 호출은 `자기 app port → 자기 infra → 상대 api.internal` 순서로 가고, 경계에서는 primitive 타입만 주고받습니다(전환을 마친 BC 기준). api는 자기 domain이나 infra를 직접 쓰지 않고, runnable의 production 코드도 BC 내부 구현을 호출하지 않습니다. 아직 남아 있는 infra → 상대 app 의존은 [Context Map](docs/CONTEXT_MAP.md)에 적어 두었습니다([ADR-0011](docs/adr/0011-per-bc-modules-connectors-pattern.md), [ADR-0049](docs/adr/0049-api-speaks-primitives-app-converts-to-domain.md)).

### 이벤트 전달

이벤트는 세 가지 방식으로 전달합니다.

- outbox: 알림처럼 업무 저장 후 반드시 전달되어야 하는 이벤트. 업무 변경과 이벤트를 같은 DB 트랜잭션에 기록하고, dispatcher가 consumer에 전달
- best effort: 무대 시작·종료(`world.stage-began`, `world.stage-ended`). 재시작 후 다시 보내지 않음
- sync in-process: 프로필, 작업실 목록, 화면 갱신처럼 바로 반영할 이벤트. DB 커밋 후 같은 프로세스에서 consumer를 직접 호출. outbox 재시도나 재시작 후 재전달 없음

모든 이벤트가 outbox를 거치지는 않습니다. 이벤트 계약은 이름·version과 JSON입니다. consumer는 producer의 Java 타입을 공유하지 않고, 자기 api module 안에 필요한 필드만 가진 record를 선언합니다.

outbox 이벤트가 커밋 후 알림함에 도착하는 흐름입니다.

```mermaid
sequenceDiagram
    participant S as social / studio
    participant DB as PostgreSQL
    participant D as EventDispatcher
    participant N as notification API / app
    participant W as Web
    S->>DB: business write + named event + deliveries (한 트랜잭션)
    DB-->>S: commit
    S-->>D: wakeup (poll fallback)
    D->>DB: claim delivery + lease / fence
    D->>N: independent subset record
    N->>DB: receipt + notification + COMPLETED (한 트랜잭션)
    N-->>W: 커밋 후 NotificationsChanged
```

`social.message-sent`와 `social.conversation-read`는 대화별 ordering key와 `notification.business` consumer group을 공유하므로 순서가 뒤바뀌지 않습니다. consumer group은 이름이 다른 이벤트도 하나의 순서로 처리하는 consumer 묶음입니다.

- receipt: 같은 이벤트를 두 번 처리하지 않기 위한 수신 기록
- lease: claim의 유효 기간
- fence: lease가 만료된 worker가 새 claim을 완료한 것처럼 쓰지 못하게 막는 식별자

receipt와 DB 변경은 한 트랜잭션으로 커밋합니다. 실패하면 재시도하고, 한도를 넘으면 FAILED로 남깁니다. 외부 네트워크 효과까지 exactly-once를 보장하지는 않습니다.

무대 이벤트는 social presence 처리가 끝난 뒤 notification이 처리합니다. 계약, 재시도, 운영 기준은 [support/event](apps/server/shared/support/event/README.md)와 [ADR-0051](docs/adr/0051-name-based-integration-events.md)에 있습니다.

### WebSocket 연결과 재연결

handshake는 cookie로 인증합니다. 클라이언트가 `JoinWorld`를 보내면 서버가 현재 공간의 snapshot을 보냅니다. 별도 `Welcome` 메시지는 없고 snapshot이 입장 기준점입니다. 아래는 이동 동기화와 인증 만료 처리 흐름입니다.

```mermaid
sequenceDiagram
    participant W as Web
    participant S as Security / transport
    participant A as World actor
    participant I as identity
    W->>S: GET /ws + ACCESS cookie / origin
    S->>S: 검증·연결 등록·재검사
    W->>S: JoinWorld
    S->>A: join command
    A-->>W: PresenceJoined + Snapshot
    loop 움직임이 있을 때 20 Hz tick
        W->>A: Move
        A-->>W: PositionsBatch (scope + seq)
    end
    alt ACCESS 만료
        S-->>W: close 4410 AUTH_EXPIRED
        W->>I: coordinator → POST /api/auth/refresh
        I-->>W: 새 cookies
        W->>S: 재연결 + JoinWorld → Snapshot
    else logout / 계정 삭제
        S-->>W: close 4401 unauthenticated
        W->>W: 자동 재연결 중단·계정 재확인
    end
```

snapshot 이후 sequence가 빠지면 전체 상태를 다시 요청합니다. close code별 처리는 다음과 같습니다.

- `4410`: access token 만료. refresh 후 재연결
- `4401`: 인증 실패. backoff 재연결을 하지 않음
- `4409`: 다른 탭으로 교체됨. 재연결하지 않음

connection lifecycle과 queue 제한은 [support/realtime](apps/server/shared/support/realtime/README.md)에 있습니다.

### 인증 흐름

로그인, 온보딩, token 갱신 때 브라우저가 받는 cookie입니다. TEMP token은 닉네임·아바타를 정하는 동안에만 쓰는 온보딩용 JWT입니다. refresh family는 로그인 한 번에서 시작하는 refresh token 묶음이며, 갱신할 때마다 token이 교체됩니다.

```mermaid
sequenceDiagram
    participant B as Browser
    participant G as Google
    participant I as identity
    participant R as Redis
    B->>I: /oauth2/authorization/google
    I-->>G: OAuth redirect
    G-->>I: callback + verified identity
    I->>I: 계정 조회 / 생성
    alt 온보딩 필요
        I-->>B: TEMP JWT cookie → /onboarding
        B->>I: 닉네임 / 아바타 완료
    end
    I->>R: refresh family + digest 생성
    I-->>B: ACCESS JWT + opaque REFRESH cookies
    B->>I: POST /api/auth/refresh + CSRF
    I->>R: Lua 원자적 generation / digest 교체
    I-->>B: 새 ACCESS + REFRESH cookies
```

token은 identity가 발급하고, JWT 검증은 [support/security](apps/server/shared/support/security/README.md)가 합니다. TEMP는 온보딩 전용이라 refresh로 ACCESS를 받을 수 없습니다. refresh할 때 계정·role·authVersion을 다시 검사합니다. Redis에는 bearer 원문 대신 digest를 저장하고, 직전 token이 짧은 유예 시간 안에 온 경합과 재사용을 구분합니다. 웹의 [refresh coordinator](apps/web/src/shared/api/http/refresh-coordinator.ts)는 HTTP·업로드·소켓에서 일어나는 갱신과 복구를 하나로 조정합니다([ADR-0053](docs/adr/0053-jwt-verification-and-identity-issuance.md)).

## 기술 스택

| 영역 | 사용 기술 |
|---|---|
| Web | TypeScript, React 19, Vite, Phaser 3, Zustand, TanStack Query, Tailwind CSS |
| Server | Java 21, Spring Boot 3.5, Gradle convention plugins, Spring Security, JPA / QueryDSL / JDBC |
| State | PostgreSQL 17, Flyway, Redis 7.4 |
| Realtime / audio | WebSocket, protobuf / Buf, LiveKit, Web Audio / WebCodecs |
| Art / maps | Python 3.12, Pillow, Tiled JSON, uv |
| Verification | JUnit, ArchUnit, Testcontainers, Vitest / Testing Library / MSW, Playwright |
| Delivery | pnpm workspace, Docker Compose, GitHub Actions |

정확한 버전은 [서버 version catalog](apps/server/gradle/libs.versions.toml), [웹 package.json](apps/web/package.json), [lockfile](pnpm-lock.yaml)에 고정되어 있습니다.

## 프로젝트 구조

| 경로 | 설명 | 문서 |
|---|---|---|
| `apps/web` | React 웹 앱. Feature-Sliced Design(FSD), 공간 렌더링, 오디오 | [Web README](apps/web/README.md) |
| `apps/server` | Spring Boot 서버. BC별 4개 module과 Gradle 빌드 | [Server README](apps/server/README.md) |
| `apps/server/contexts` | Bounded context 10개 | context별 README |
| `apps/server/shared` | kernel, setting, support module | [Shared README](apps/server/shared/README.md) |
| `apps/server/runnable/server` | 실행 가능한 composition root | [Runnable README](apps/server/runnable/server/README.md) |
| `packages/protocol` | protobuf 정의와 TypeScript 코드 생성 | [Protocol README](packages/protocol/README.md) |
| `packages/art` | 픽셀아트·지도 생성 파이프라인 | [Art README](packages/art/README.md) |
| `infra` | 개발 Compose·배포·검증 스크립트 | [Infra README](infra/README.md) |
| `docs` | ADR, Context Map, 개발 가이드 | [ADRs](docs/adr) · [Context Map](docs/CONTEXT_MAP.md) · [Development](docs/development.md) |

## 개발 컨벤션

- 모듈 경계: ArchUnit이 api/app/domain/infra와 runnable의 접근을, Gradle이 모든 configuration의 project 의존 cycle을 검사. 웹의 FSD layer는 ESLint boundaries로 제한
- ADR: actor, token, 이벤트 전달, UI 상태 소유권 같은 결정과 trade-off를 [ADR](docs/adr)로 기록
- API 계약: 서버 `OpenApiDevIT`가 공개 OpenAPI를, 웹 `api-schema.test.ts`가 생성된 `schema.d.ts`를 비교. 계약 파일의 SHA-256 확인 방법은 [개발 가이드](docs/development.md)에 있음. protobuf는 정의 하나에서 Java·TypeScript를 생성
- 테스트: Testcontainers integration test, MSW/Vitest, API를 stub한 hermetic Playwright, 실제 서버를 쓰는 live e2e로 구분
- 픽셀아트: 생성 결과를 byte 단위로 비교하고, 지도 충돌 conformance vector로 서버와 웹의 이동 규칙을 맞춤([ADR-0007](docs/adr/0007-pixel-art-generated-by-code.md))

## 로컬 실행

Node 24+, Java 21, Docker, pnpm 10이 필요합니다. `corepack enable`을 먼저 실행한 뒤 저장소 루트에서 다음을 실행합니다.

```sh
corepack pnpm install
cp infra/.env.example infra/.env
# infra/.env에 DB·LiveKit 값과 로컬 JWT key 설정 (docs/development.md 참고)
corepack pnpm dev:infra
corepack pnpm dev
```

웹은 <http://localhost:5173>, 서버는 <http://localhost:8080>에서 실행됩니다. JWT key 생성, Google 없이 쓰는 dev login, CSRF, 상태 확인과 종료 방법은 [개발 가이드](docs/development.md)에 있습니다. env 파일은 커밋하지 않습니다.

## 테스트

```sh
corepack pnpm lint
corepack pnpm typecheck
corepack pnpm test
corepack pnpm build
cd apps/server && ./gradlew build integrationTest
```

서버 integration test에는 Docker가 필요합니다. e2e는 저장소 루트의 별도 셸에서 실행합니다.

- `corepack pnpm e2e:hermetic`: API를 stub한 브라우저 테스트
- `corepack pnpm e2e:live`: 임시 PostgreSQL·Redis와 실제 서버·Vite를 띄우는 테스트

명령별 범위와 계약 재생성 방법은 [개발 가이드](docs/development.md)에 있습니다.

## 라이선스

이 저장소는 개인 포트폴리오와 설계·구현 참고를 위해 소스를 공개합니다. 코드, 픽셀아트, 지도에 대한 이용 라이선스는 부여하지 않으며 모든 권리를 보유합니다(All rights reserved). 복제·재배포하거나 이를 바탕으로 파생 서비스를 운영하는 행위는 허용하지 않습니다. 이용에 관한 문의는 [GitHub Issues](https://github.com/JeekLee/loft/issues)로 남겨 주시기 바랍니다.
