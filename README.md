<p align="center">
  <img src="apps/web/public/assets/art/props/easel/studio-easel.png" width="80" alt="Loft의 픽셀아트 이젤">
</p>
<h1 align="center">Loft</h1>
<p align="center"><strong>같은 공간에서 만나고, 같은 음악을 듣습니다.</strong></p>
<p align="center">
  <a href="https://github.com/JeekLee/loft/actions/workflows/ci.yml"><img src="https://github.com/JeekLee/loft/actions/workflows/ci.yml/badge.svg" alt="CI workflow status"></a>
  <img src="https://img.shields.io/badge/Java-21-ED8B00" alt="Java 21">
  <img src="https://img.shields.io/badge/Spring_Boot-3.5-6DB33F" alt="Spring Boot 3.5">
  <img src="https://img.shields.io/badge/React-19-61DAFB" alt="React 19">
  <img src="https://img.shields.io/badge/TypeScript-5.9-3178C6" alt="TypeScript 5.9">
  <img src="https://img.shields.io/badge/PostgreSQL-17-4169E1" alt="PostgreSQL 17">
  <img src="https://img.shields.io/badge/Redis-7.4-FF4438" alt="Redis 7.4">
  <img src="https://img.shields.io/badge/LiveKit-WebRTC-000000" alt="LiveKit WebRTC">
</p>
<p align="center">
  <a href="https://loft.jeeklee.com">Loft 방문하기</a> ·
  <a href="#기능-둘러보기">기능 둘러보기</a> ·
  <a href="#아키텍처">아키텍처</a> ·
  <a href="docs/development.md">개발 시작하기</a> ·
  <a href="docs/adr">설계 결정</a>
</p>

![홀을 걸으며 음악 친구와 만나는 Loft](docs/assets/readme/hero.webp)

Loft는 픽셀아트로 만든 작은 음악 건물입니다. 아바타로 홀을 걷다가 이웃과 음성으로 이야기하고, 작업실에 놀러 가 함께 곡을 듣고, 녹음 부스에서 노래할 수 있습니다. 마음에 드는 곡은 가방에 모아 두고, 친구에게 쪽지를 보내거나 내 작업실에서 모임을 열어 보세요.

## 왜 이 저장소를 볼 만한가

- **서버 권위 world actor.** 서버 권위의 [world actor](apps/server/contexts/world/README.md)가 이동·좌석·듣기 관계를 순서대로 처리하고 snapshot으로 복구합니다.
- **ArchUnit으로 강제하는 모듈 경계.** 열 개 context를 네 모듈씩 나누고 [ArchUnit·Gradle 규칙](apps/server/README.md)으로 의존 방향을 지킵니다.
- **Transactional outbox와 이름 기반 이벤트.** 이름 기반 이벤트와 [transactional outbox](apps/server/shared/support/event/README.md)가 저장·재시도·소비자 간 순서를 관리합니다.
- **Refresh rotation과 재사용 탐지.** [JWT와 refresh rotation](apps/server/contexts/identity/README.md)은 토큰 재사용을 탐지하고 웹 coordinator는 여러 요청·탭의 갱신을 조정합니다.
- **Java·TypeScript 공유 protobuf와 코드 생성 픽셀아트.** [protobuf](packages/protocol/README.md) 하나에서 Java·TypeScript를 생성하고, [픽셀아트](packages/art/README.md)도 코드와 byte 비교로 관리합니다.
- **Testcontainers와 hermetic·live e2e.** [검증 계층](docs/development.md)은 단위 테스트, Testcontainers, 격리된 화면 테스트와 실제 서버 e2e를 연결합니다.

### 한눈에 보기

| 항목 | 규모 | 세는 기준 |
|---|---|---|
| Bounded contexts | 10개 | `settings.gradle.kts`에 네 계층으로 등록된 context |
| 설계 기록 | 54개 | `docs/adr/*.md` 파일; 번호 0037의 문서 두 개 포함 |
| DB migration | 44개 | `shared/setting/database`의 `V*__*.sql` |
| Java 단위·구조 테스트 | 317개 파일 | `src/test/**/*Test.java` |
| Java 통합 테스트 | 91개 파일 | `src/test/**/*IT.java` |
| 웹 단위·컴포넌트 테스트 | 312개 파일 | 웹 `src`·`test`의 `*.test.ts(x)` |
| Playwright 시나리오 파일 | hermetic 64 / live 35 | `e2e/*.spec.ts` / `e2e/live/*.spec.ts` |
| Protocol 테스트 | 12개 파일 | `packages/protocol`의 `*.test.ts` |

숫자는 소스 파일 기준이며 테스트 case 수나 실행 통과 수가 아닙니다.

## 기능 둘러보기

<table>
  <tr>
    <td width="50%" valign="top">
      <h3>내 아바타로 시작하기</h3>
      <a href="docs/assets/readme/onboarding.webp"><img src="docs/assets/readme/onboarding.webp" width="100%" alt="내 아바타로 시작하기"></a>
      <p>Google로 로그인하고 닉네임과 아바타를 고릅니다. 같은 이름도 네 자리 태그로 구분하고, 외형은 여러 레이어를 조합해 만듭니다.</p>
    </td>
    <td width="50%" valign="top">
      <h3>걸어서 만나는 이웃</h3>
      <a href="docs/assets/readme/hall.webp"><img src="docs/assets/readme/hall.webp" width="100%" alt="걸어서 만나는 이웃"></a>
      <p>홀에서 걷고 앉으며 말풍선과 이모지로 인사합니다. 가까이 있는 사람, 같은 작업실에 있는 사람의 음성을 듣습니다.</p>
    </td>
  </tr>
  <tr>
    <td width="50%" valign="top">
      <h3>작업실에서 함께 듣기</h3>
      <a href="docs/assets/readme/studio.webp"><img src="docs/assets/readme/studio.webp" width="100%" alt="작업실에서 함께 듣기"></a>
      <p>듣고 싶은 곡을 큐에 넣고 같은 재생 상태를 공유합니다. 작업실의 기본 playlist와 방문자의 큐를 함께 관리할 수 있습니다.</p>
    </td>
    <td width="50%" valign="top">
      <h3>녹음 부스에서 노래하기</h3>
      <a href="docs/assets/readme/perform.webp"><img src="docs/assets/readme/perform.webp" width="100%" alt="녹음 부스에서 노래하기"></a>
      <p>업로드 음원에 맞춰 부스에서 공연하고 talkback으로 이야기합니다. 곡의 타임라인과 무대 상태를 나누어 다룹니다.</p>
    </td>
  </tr>
  <tr>
    <td width="50%" valign="top">
      <h3>가방에 곡 모으기</h3>
      <a href="docs/assets/readme/library.webp"><img src="docs/assets/readme/library.webp" width="100%" alt="가방에 곡 모으기"></a>
      <p>업로드 음악과 SoundCloud 곡을 가방에 저장하고 폴더로 정리합니다. 골라 둔 곡들을 작업실 큐에 넣을 수 있습니다.</p>
    </td>
    <td width="50%" valign="top">
      <h3>친구의 작업실 방문하기</h3>
      <a href="docs/assets/readme/friends.webp"><img src="docs/assets/readme/friends.webp" width="100%" alt="친구의 작업실 방문하기"></a>
      <p>친구의 접속 상태를 보고 작업실에 놀러 갑니다. 친구 신청과 수신 설정으로 관계를 관리할 수 있습니다.</p>
    </td>
  </tr>
  <tr>
    <td width="50%" valign="top">
      <h3>쪽지로 이야기 나누기</h3>
      <a href="docs/assets/readme/social.webp"><img src="docs/assets/readme/social.webp" width="100%" alt="쪽지로 이야기 나누기"></a>
      <p>개인 쪽지를 주고받고 대화의 읽음 상태를 확인합니다. 수신 설정과 차단을 함께 제공합니다.</p>
    </td>
    <td width="50%" valign="top">
      <h3>놓치지 않는 소식</h3>
      <a href="docs/assets/readme/notifications.webp"><img src="docs/assets/readme/notifications.webp" width="100%" alt="놓치지 않는 소식"></a>
      <p>친구 신청, 작업실 결과, 쪽지와 친구 공연 소식을 알림함에서 확인합니다. 읽음과 수신 설정을 관리합니다.</p>
    </td>
  </tr>
  <tr>
    <td width="50%" valign="top">
      <h3>홀 게시판과 작업실 소식</h3>
      <a href="docs/assets/readme/board.webp"><img src="docs/assets/readme/board.webp" width="100%" alt="홀 게시판과 작업실 소식"></a>
      <p>홀 공지를 읽고 작업실 공지와 모임 일정을 찾아봅니다. 현재 열려 있는 모임으로 방문할 수도 있습니다.</p>
    </td>
    <td width="50%" valign="top">
      <h3>내 작업실 가꾸기</h3>
      <a href="docs/assets/readme/management.webp"><img src="docs/assets/readme/management.webp" width="100%" alt="내 작업실 가꾸기"></a>
      <p>분양받은 작업실의 디자인과 문 사진·명패·소개를 고릅니다. 잠금과 단골, 공지와 모임도 관리합니다.</p>
    </td>
  </tr>
</table>

### 휴대폰으로 둘러보기

작은 화면에서는 터치로 공간을 이동하고 메뉴를 엽니다. 브라우저의 API를 기능별로 검사하며 공연 송신은 PC Chromium 경로를 사용합니다([지원 기준](docs/adr/0021-capability-based-browser-support.md)).

<table align="center">
  <tr>
    <th>홀에서 걷기</th>
    <th>가방 열기</th>
  </tr>
  <tr>
    <td><img src="docs/assets/readme/phone-hall.webp" width="260" alt="휴대폰의 홀과 터치 HUD"></td>
    <td><img src="docs/assets/readme/phone-library.webp" width="260" alt="휴대폰의 가방과 폴더"></td>
  </tr>
</table>

## 아키텍처

### 하나의 서버, 분리된 책임

화면·데이터·음성은 각각 어느 경로로 연결되는지 보여 줍니다.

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

HTTP는 계정·관계·목록의 명령과 조회를, WebSocket은 공간·재생 상태 동기화를 담당합니다. LiveKit은 미디어를 전달합니다. PostgreSQL은 영속 데이터와 outbox, Redis는 인증 상태를 보관합니다. Redis 재시작 후 refresh 상태는 복원되지 않아 다시 로그인합니다.

건물 하나의 위치·좌석·입장·듣기 집합은 하나의 actor가 직렬화합니다. actor는 명령을 한 번에 하나씩 처리해 공유 상태의 변경 순서를 정하는 실행 단위입니다. 외부 I/O를 actor 밖으로 밀어내고, 20 Hz 위치 묶음과 층·방별 sequence로 변경을 전달합니다. 클라이언트는 snapshot을 기준으로 상태를 복원합니다. 현재 world authority는 단일 인스턴스의 메모리에 있습니다([ADR-0002](docs/adr/0002-single-instance-in-memory-authority.md), [world](apps/server/contexts/world/README.md)).

### Bounded contexts

각 context가 어떤 책임에 기대는지 보여 주는 주요 협력 관계입니다. context는 자기 모델과 업무 결정을 소유하는 경계입니다. 화살표는 호출하는 쪽에서 책임을 제공하는 쪽으로 향합니다. 전체 허용 목록과 기존 adapter 예외는 [Context Map](docs/CONTEXT_MAP.md)에 있습니다.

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

| Context | 소유하는 결정 |
|---|---|
| [identity](apps/server/contexts/identity/README.md) | 누구인가: 계정·온보딩·닉네임·인증 발급 |
| [world](apps/server/contexts/world/README.md) | 어디에 있는가: 위치·입장·좌석·듣기 집합·무대 |
| [studio](apps/server/contexts/studio/README.md) | 누구의 공간인가: 분양·권한·꾸밈·공지·모임 |
| [playback](apps/server/contexts/playback/README.md) | 무엇을 언제 듣는가: 큐·playlist·타임라인 |
| [track](apps/server/contexts/track/README.md) | 어떤 곡을 갖는가: 업로드·커버·가방·폴더 |
| [voice](apps/server/contexts/voice/README.md) | 어떻게 음성에 연결하는가: LiveKit 토큰·참가자 제거 |
| [social](apps/server/contexts/social/README.md) | 누구와 연결되는가: 친구·쪽지·차단 |
| [notification](apps/server/contexts/notification/README.md) | 어떤 소식을 받는가: 알림함·설정·읽음 |
| [moderation](apps/server/contexts/moderation/README.md) | 무엇을 신고하는가: 사람·문 사진·쪽지 신고 |
| [bulletin](apps/server/contexts/bulletin/README.md) | 어떤 공지를 읽었는가: 홀 게시판·확인 시각 |

### 모듈 경계

외부 입력과 저장 구현이 업무 규칙을 향해 어떻게 의존하는지 보여 줍니다.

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

기본 방향은 `api → app → domain ← infra`입니다. app은 자기 포트로 외부 기능을 요청하고 infra가 구현합니다. 전환한 BC 간 호출은 **자기 app 포트 → 자기 infra → 상대 api.internal의 primitive 계약**을 따릅니다. API는 자기 domain이나 infra를 직접 사용하지 않으며 runnable의 production 소스도 BC 내부 구현을 호출하지 않습니다. 아직 남은 infra → 상대 app 연결은 [Context Map](docs/CONTEXT_MAP.md)에 명시되어 있습니다([ADR-0011](docs/adr/0011-per-bc-modules-connectors-pattern.md), [ADR-0049](docs/adr/0049-api-speaks-primitives-app-converts-to-domain.md)).

### 사실을 전달하는 세 가지 방법

알림은 원래 업무의 저장이 끝난 뒤에도 안전하게 전달되어야 합니다. outbox는 업무 변경과 전달할 사실을 같은 DB 트랜잭션에 기록한 뒤 별도 소비자에게 전달하는 저장 방식입니다. DB 기반 알림용 business fact가 이 경로를 사용합니다. 이름·version과 JSON으로 계약을 맺고 소비자는 자기 API 안에 필요한 필드만 가진 record를 선언합니다. producer의 Java 타입을 공유하지 않습니다.

다음은 업무 변경이 커밋된 뒤 알림함에 도착하는 경로입니다.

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

예를 들어 `social.message-sent`와 `social.conversation-read`는 대화별 ordering key와 `notification.business` consumer group을 공유해 서로 앞지르지 않습니다. consumer group은 서로 다른 이벤트 이름의 처리도 같은 순서 줄에 세우는 소비자 묶음입니다. receipt는 완료 여부를 중복 기록하지 않기 위한 수신 기록입니다. receipt와 DB 변경은 원자적으로 커밋하며, 실패는 재시도하고 한도를 넘으면 FAILED로 남깁니다. 외부 네트워크 효과까지 exactly once를 보장하지는 않습니다.

무대의 `world.stage-began`·`world.stage-ended`는 재시작 뒤 재생하지 않는 best effort입니다. social presence 처리 완료가 notification의 선행 조건입니다. 프로필·작업실 목록·화면 갱신처럼 즉시 반영할 사실은 DB 커밋 후 같은 프로세스에서 소비자를 직접 호출합니다. 이 경로에는 outbox 재시도나 재시작 후 재전달이 없습니다. 모든 이벤트를 outbox로 보내지는 않습니다. 상세 계약·재시도·운영 기준은 [support/event](apps/server/shared/support/event/README.md)와 [ADR-0051](docs/adr/0051-name-based-integration-events.md)을 참조합니다.

### 실시간 연결은 어떻게 복구하나요

서버는 cookie로 handshake를 인증한 뒤 참가자가 `JoinWorld`를 보내면 현재 공간의 snapshot을 전달합니다. 별도 `Welcome` 메시지는 없으며 snapshot이 입장의 기준점입니다. 다음은 이동 동기화와 인증 만료를 구분한 흐름입니다.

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
    A-->>W: PresenceJoined + Snapshot 기준점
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

snapshot 이후 빠진 sequence를 발견하면 전체 상태를 다시 요청합니다. `4410`은 갱신 후 복구할 수 있는 만료이고, `4401`은 일반 backoff로 계속 연결할 상태가 아닙니다. 탭 교체(`4409`)도 별도로 멈춥니다. 세부 lifecycle과 queue 제한은 [support/realtime](apps/server/shared/support/realtime/README.md)에 있습니다.

### 로그인과 refresh rotation

로그인 전후와 토큰 갱신 때 브라우저가 무엇을 받는지 보여 줍니다. TEMP token은 닉네임·아바타를 정하는 동안만 허용하는 온보딩용 JWT입니다. refresh family는 한 로그인에서 시작해 갱신 때마다 교체되는 refresh token들의 계보입니다.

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

identity가 발급하고 [support/security](apps/server/shared/support/security/README.md)가 JWT를 검증합니다. TEMP는 온보딩 전용이며 refresh로 ACCESS로 바뀌지 않습니다. refresh는 계정·역할·authVersion을 다시 검사합니다. Redis에는 bearer 원문 대신 digest를 저장하며 직전 토큰의 짧은 경합 유예와 재사용 탐지를 구분합니다. 웹의 [refresh coordinator](apps/web/src/shared/api/http/refresh-coordinator.ts)는 HTTP·업로드·소켓 갱신의 복구를 조정합니다([ADR-0053](docs/adr/0053-jwt-verification-and-identity-issuance.md)).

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

정확한 버전은 [서버 catalog](apps/server/gradle/libs.versions.toml), [웹 package](apps/web/package.json), [lockfile](pnpm-lock.yaml)에 고정합니다.

## 저장소 지도

| 경로 | 목적 | 안내 |
|---|---|---|
| `apps/web` | FSD 기반 UI·공간 렌더링·오디오 | [Web README](apps/web/README.md) |
| `apps/server` | BC별 네 개 모듈과 Gradle 빌드 | [Server README](apps/server/README.md) |
| `apps/server/contexts` | 열 개 BC | 위 context별 README |
| `apps/server/shared` | 커널·기술 설정·지원 구현 | [Shared README](apps/server/shared/README.md) |
| `apps/server/runnable/server` | 실행 가능한 composition root | [Runnable README](apps/server/runnable/server/README.md) |
| `packages/protocol` | protobuf 원본·TypeScript 생성 | [Protocol README](packages/protocol/README.md) |
| `packages/art` | 재현 가능한 픽셀아트·지도 파이프라인 | [Art README](packages/art/README.md) |
| `infra` | 개발 Compose·배포·검증 스크립트 | [Infra README](infra/README.md) |
| `docs` | ADR·경계·개발 안내 | [ADRs](docs/adr) · [Context Map](docs/CONTEXT_MAP.md) · [Development](docs/development.md) |

## 엔지니어링 관례

- **경계가 빌드 규칙입니다.** ArchUnit은 API/app/domain/infra와 runnable의 접근을 검사하고 Gradle은 모든 configuration의 project 의존 cycle을 검사합니다. FSD 계층은 ESLint boundaries로 제한합니다.
- **결정의 이유를 남깁니다.** [ADRs](docs/adr)는 actor, 토큰, 이벤트 전달과 UI 상태 소유권의 선택·대가를 기록합니다.
- **계약 변경을 드러냅니다.** 서버의 `OpenApiDevIT`가 공개 OpenAPI를, 웹의 `api-schema.test.ts`가 생성된 `schema.d.ts`를 비교합니다. 계약 파일의 SHA-256 확인법은 [개발 안내](docs/development.md)에 있습니다. protobuf는 한 원본에서 Java·TypeScript를 생성합니다.
- **실제 저장소와 격리된 화면을 모두 검증합니다.** Testcontainers integration tests, MSW/Vitest, API를 stub한 hermetic Playwright와 실제 서버를 쓰는 live e2e를 나눕니다.
- **아트도 코드로 재현합니다.** 생성 결과의 byte 비교와 지도 충돌 conformance vector로 서버·웹의 걷기 규칙을 맞춥니다([ADR-0007](docs/adr/0007-pixel-art-generated-by-code.md)).

## 로컬에서 코드와 화면 둘러보기

Node 24+, Java 21, Docker, pnpm 10이 필요합니다. 먼저 `corepack enable`을 실행하세요. 아래는 이미 clone한 저장소 루트 기준입니다.

```sh
corepack pnpm install
cp infra/.env.example infra/.env
# infra/.env의 DB·LiveKit 자리표시자와 로컬 JWT 키를 설정 (아래 개발 안내)
corepack pnpm dev:infra
corepack pnpm dev
```

웹은 <http://localhost:5173>, 서버는 <http://localhost:8080>입니다. JWT 키 생성, Google 없이 개발 로그인, CSRF, 구성 확인과 종료 방법은 [개발 안내](docs/development.md)에 있습니다. 환경 파일은 커밋하지 않습니다.

## 테스트

```sh
corepack pnpm lint
corepack pnpm typecheck
corepack pnpm test
corepack pnpm build
cd apps/server && ./gradlew build integrationTest
```

서버 integration tests에는 Docker가 필요합니다. 별도 루트 셸에서 `corepack pnpm e2e:hermetic`은 API를 stub한 브라우저 검증을, `corepack pnpm e2e:live`는 임시 PostgreSQL·Redis와 실제 서버·Vite를 사용하는 검증을 실행합니다. 명령별 범위와 계약 재생성은 [개발 안내](docs/development.md)를 참조하세요.

## 공개 범위와 이용 안내

이 저장소는 개인 포트폴리오와 설계·구현 참고를 위해 소스를 공개합니다. 코드, 픽셀아트, 지도에 대한 이용 라이선스는 부여하지 않으며 모든 권리를 보유합니다(All rights reserved). 복제·재배포하거나 이를 바탕으로 파생 서비스를 운영하는 행위는 허용하지 않습니다. 이용에 관한 문의는 [GitHub Issues](https://github.com/JeekLee/loft/issues)로 남겨 주시기 바랍니다.
