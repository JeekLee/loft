# Context Map

백엔드 바운디드 컨텍스트(BC)와 허용 의존 방향. 근거: 설계 문서 §14.3, ADR-0011(ADR-0001 대체).

> **이 문서가 BC 허용 목록의 유일한 출처다.** 아래 "허용 의존 방향" 표에 없는 BC 간 의존은
> `ArchitectureRules.BC_SLICES_RESPECT_CONTEXT_MAP`(패키지)과 Gradle `loft.module-boundaries`(모듈)가 실패시킨다.
> 의존을 추가하려면 이 표를 먼저 고치고 같은 PR 에서 ArchUnit 허용 목록을 맞춘다(Gradle 은 이 표를 직접 읽는다).

## BC 목록

BC 목록은 11개다(모듈을 가진 BC 10개와 관리자 유스케이스 패키지 `admin`; BC 가 아닌 최상위 패키지는 아래 "BC 가 아닌 최상위 패키지" 참고). 패키지 규약: `com.jeeklee.loft.<bc>.(domain|application|api|infrastructure)..`

| BC | 담당 |
|---|---|
| `identity` | 계정, Google 로그인, 닉네임(`이름#1234`), 사용자 역할(관리자 권한), 세션·온보딩 게이트 |
| `world` | 건물, 층, 위치, 작업실 디자인의 지도 선택·원자적 재배치 |
| `studio` | 작업실, 분양(신청·승인·회수·반납), 잠금, 문 꾸밈, 단골·입장 금지, 디자인 선택·저장·권한, 작업실 이벤트·일정·모더레이션·90일 보관 |
| `playback` | 큐·큐 권한, 재생 타임라인, perform |
| `voice` | LiveKit 입장 토큰, 참가자 제거(구독 강제는 발화자 브라우저의 발행자 쪽 구독 권한, ADR-0014) |
| `moderation` | 사람·문 사진·쪽지 신고, 관리자 신고 검토 |
| `admin` | 관리자 화면용 유스케이스 |
| `track` | 사용자 가방 곡·폴더·소속, 업로드한 Track·커버·용량 |
| `social` | 친구 신청·관계·설정, 쪽지, 사용자 간 차단, 개인 음소거(클라이언트만) |
| `notification` | 사용자 알림함·읽음·30일 보관 |
| `bulletin` | 1층 게시판 공지, 사용자별 공지 확인 시각 |

Infra 내부 패키지는 ADR-0037의 기술 역할(`config`, `entity`, `mapper`, `repository`, `repository.jpa`, `dao`, `external.<target>`, `listener`, `scheduler`, `exception`)을 따른다. 각 BC의 `config.<Bc>JpaConfig`는 자기 `entity`와 `repository.jpa`만 각각 스캔한다. 모든 옛 경로 → 새 경로는 [이동 표](adr/0037-infra-layout-moves.md)에 있다.

## 허용 의존 방향

왼쪽 BC 는 오른쪽 BC 에만 의존할 수 있다. 화살표 방향 = 의존 방향(`A → B` 는 A 가 B 를 안다).

| BC | 의존할 수 있는 BC |
|---|---|
| `admin` | `studio`, `identity`, `playback` |
| `studio` | `identity`, `social`, `world` |
| `playback` | `studio`, `track`, `identity`, `world` |
| `voice` | `world`, `studio` |
| `moderation` | `identity`, `studio`, `world` |
| `world` | `identity`, `studio`, `social` |
| `identity` | (없음) |
| `bulletin` | `identity` |
| `track` | `playback`, `identity` |
| `social` | `identity`, `studio`, `moderation`, `world` |
| `notification` | `identity`, `studio`, `social`, `playback`, `world` |

규칙:
- 표에 없는 방향은 모두 금지다. 의존은 전이되지 않는다(`admin → studio → identity` 라도 표에 적힌 것만 허용).
- `com.jeeklee.loft.shared..`는 BC가 아니다. 커널은 모든 BC가, `shared.setting.storage..`·`shared.support.concurrency..`는 `<bc>-infra`와 `runnable:server`만 참조한다. 아래 공유 모듈 절을 본다.
- BC 간 호출은 호출하는 쪽 BC 가 자기 용어로 정의한 포트를 통한다. 애그리거트 간 참조는 ID 값 객체로만 한다(BC 를 넘는 FK 없음).

## Gradle 모듈 간선 (ADR-0011)

BC 마다 모듈 4개(`:<bc>:<bc>-domain`, `-app`, `-infra`, `-api`). 전환한 BC 간 호출은 **호출하는 app 포트 → 자기 infra adapter → 상대 `api.internal`의 primitive interface**를 따른다. 아직 전환하지 않은 기존 infra → 상대 app 간선은 각 후속 PR까지 유지한다. API → 상대 app과 API → infra는 금지한다. 위 표에 없는 간선은 Gradle 설정 단계에서 실패한다(`apps/server/buildSrc/src/main/kotlin/loft.module-boundaries.gradle.kts`).

| 모듈 | 의존할 수 있는 loft 모듈 |
|---|---|
| `<bc>-domain` | `shared-kernel` |
| `<bc>-app` | `shared-kernel`, 자기 `-domain` (identity/studio/social/notification/moderation/bulletin/playback/track/voice/world: `implementation`, ADR-0049) |
| `<bc>-infra` | `shared-kernel`, 자기 `-app`·`-domain`, `setting:*`, `support:*`, 위 표가 허용한 BC 의 `-api` (기존 `-app` 간선은 후속 전환까지 유지); world infra는 `shared:protocol`도 사용; infra → 자기 API 간선은 금지 |
| `<bc>-api` | `shared-kernel`, `shared:support:security`, `shared:support:realtime`, `shared:support:event`, 자기 `-app`; world/playback/social/studio/notification API는 `shared:protocol`도 사용 (identity/studio/social/notification/moderation/bulletin/playback/track/voice/world: domain 금지), infra 의존 금지; production 조립은 runnable |
| `runnable:server` | `shared-kernel`, `shared:setting:storage`, `shared:setting:redis`, `shared:support:concurrency`, `shared:support:security`, `shared:support:realtime`, `protocol`, 모든 `<bc>-infra`(`runtimeOnly`), 모든 `<bc>-api`, `<bc>-app`, identity/studio/social/notification/moderation/playback/world/voice `-domain`(기존 Gradle 선언은 유지하되 production 소스는 모든 BC app/domain/infra 접근 금지. ArchUnit `COMPOSITION_ROOT_USES_NO_BC_INTERNALS`) |
| `shared-kernel`, `protocol` | 없음 |
| `shared:setting:*` | `shared:kernel`, 다른 `shared:setting:*` |
| `shared:support:*` | `shared:kernel`, `shared:setting:*` |
| `shared:support:security` | `shared:kernel`, `shared:support:realtime` (hook implementations only; no BC dependencies; BC API / runnable callers; ADR-0047) |
| `shared:support:realtime` | `shared:kernel`, `shared:protocol` (ADR-0043 exception; no BC dependencies) |
| `shared:support:concurrency` | `shared:kernel`, `shared:setting:database` |
| `shared:setting:redis` | `shared:kernel` (only BC infra and runnable/server may consume Redis setup) |
| `shared:setting:storage` | `shared:kernel`, `shared:setting:database` |
| `studio-infra` | `shared-kernel`, `studio-app`, `studio-domain`, `setting:database`, `support:concurrency`, `shared:setting:storage`, `identity-api`, `social-app` |
| `moderation-infra` | `shared-kernel`, `moderation-app`, `moderation-domain`, `setting:database`, `identity-app`, `studio-app` |
| `track-infra` | `shared-kernel`, `track-app`, `track-domain`, `setting:database`, `playback-app`, `identity-api`, `shared:setting:storage` |
| `social-infra` | `shared-kernel`, `social-app`, `social-domain`, `setting:database`, `support:concurrency`, `identity-api`, `studio-app`, `moderation-app` |
| `bulletin-infra` | `shared-kernel`, `bulletin-app`, `bulletin-domain`, `setting:database`, `identity-api` |

## identity (M1 에서 구현)

다른 BC 가 가장 먼저 기대는 BC 라 의존은 없다(`identity → (없음)`). 세부 결정은 ADR-0009.

- **domain** `identity.domain`: `User`(애그리거트, `UserId` UUID v7, `GoogleAccount(subject, email, emailVerified)`, `Role`, 선택적 `Nickname`, 선택적 `AvatarAppearance`(M2 W4), 온보딩 단계 `OnboardingStep` `NICKNAME`→`AVATAR`→`COMPLETE`), `NicknameName`·`NicknameTag`·`Nickname`, `AvatarAxis`, 도메인 서비스 `NicknameTagAllocator`, `IdentityErrorCode`(`IDN-001`–`006`).
- **application** `identity.application`: 포트 `UserRepository`(애그리거트당 하나), `RandomPort`. `UserIdGenerator`(주입한 `Clock` + `RandomPort` 로 UUID v7). 유스케이스 `GoogleLoginService.login`(가입·재로그인·관리자 부트스트랩), `NicknameService.set`(최초·변경 공통, 태그 유지 우선, 충돌 시 1회 재시도), `AvatarService.set/resolve/appearanceOf`(포트 `AvatarCatalog` 로 매니페스트 검증, 읽을 때 사라진 id 는 기본값 R11), `AccountService.get/delete`. 탈퇴는 `UserDeletedEvent(UserId)`, 닉네임 변경은 `NicknameChangedEvent`, 아바타 변경은 `AvatarChangedEvent` 를 발행하고, 소비자는 `@TransactionalEventListener(AFTER_COMMIT)` 로 받는다(producer API legacy bridge → world API event consumer → world app).
- **infrastructure** `identity.infrastructure`: `users` 테이블(Flyway `V2`), `UserJpaEntity` + 손 매퍼 `UserEntityMapper`, Spring Data `JpaUserRepository`, `IdentityJpaConfig`, `UserRepositoryImpl`(유니크 위반 → `NicknameAlreadyTakenException`, 낙관적 잠금 → `COM-409`), Spring Session JDBC 테이블(`V3`, `loft.spring_session`), 아바타 열(`V5`), 매니페스트 카탈로그 `ManifestAvatarCatalog`(빌드가 `apps/web/public/assets/art/avatar/avatar-manifest.json` 을 클래스패스로 복사).
- **api** `identity.api`(모듈 `identity-api`): `IdentityLoginConfig`(Google login customizer), `IdentityAccountSecurityPolicy`(account policy SPI), OIDC 로그인(`LoftOidcUserService`, `LoftOidcUser` — 주체 이름 = `UserId`), `MeApi` ← `MeController`(`/api/me` 계열), OpenAPI 보정 `IdentityApiGroupConfig`, 세션 정리 `AccountSessionsRevoker`, 개발용 로그인 `dev.DevLoginController`(`dev`/`e2e` 프로필만).
- **다른 BC 가 사용자를 아는 방법**: `UserId` 값 객체로만 참조한다(FK 없음). 표시 이름이 필요하면 호출하는 BC 가 자기 포트(예: `world` 의 "참가자 이름 조회")를 정의하고 identity 의 유스케이스로 구현한다. 역할은 세션 스냅샷이 아니라 `UserRepository` 에서 읽는다(KI-005).
- **보안·실시간 접점**: support/security의 체인·핸드셰이크·session recheck는 `AccountSecurityPolicy`를 통해 identity-app의 현재 계정 상태를 묻는다. identity API는 `SecurityChainCustomizer`로 Google OAuth와 `SessionLogout`을 기여하며 메시지 핸들러와 `SessionLogoutListener`(세션 무효화 뒤 소켓 4401 종료)는 identity에 남는다. identity는 `com.jeeklee.loft.api..`를 import하지 않는다. runnable의 `ErrorResponseWriter`가 support의 `SecurityErrorWriter` SPI로 기존 공통 오류 본문을 쓴다. support → BC 간선은 없다.

## world (M2 W2 에서 구현)

M23 네온: 기존 `playback → world` 간선에서 `playback-app.StudioSignFeed`를 `playback-infra.world.WorldStudioSigns`가 구현한다. 채널 잠금 아래서는 커밋된 상태를 전용 단일 스레드 실행기에 넣기만 하며, 작업실마다 2초 동안 안정된 OFF/LISTEN/LIVE를 world-app inbound `StudioSigns.set`으로 전달한다. `api.realtime.WorldRuntime`은 `SetStudioSign` 명령만 큐에 넣는다. world 액터가 문 층의 sequenced 방송과 층 스냅샷을 소유하며 공개 작업실의 문은 홀 층에 속한다. 새 BC 간선은 없다.

M6 F2: 작업실 무대(공연자, 부스 이동·복귀, 토크백, 비대칭 듣기)는 world 액터가 소유한다. world-app 의 inbound `PerformStage.begin(studioId, itemId, ParticipantId)` / `end(studioId, itemId)` 는 `api.realtime.WorldRuntime` 이 액터 명령을 큐에 넣기만 하는 포트다(대기·I/O 없음). F3 의 playback 어댑터는 기존 `playback → world` 간선으로 호출하고, 사용자 ID 를 world 의 `ParticipantId` 로 변환한다. 곡의 수명주기·타임라인은 계속 playback 소유이며 액터는 playback 을 호출하지 않는다. 공연 기능은 항상 제공하며 방 기준점과 무대 상태를 함께 송신 큐에 넣은 뒤 다른 기준점 관찰자(playback)에 알린다.

허용 방향은 `world → identity`, `world → studio`, `world → social`이다. world app/domain은 자신의 ID·포트만 사용하고, world infra가 identity/studio/social의 `api.internal` primitive 계약을 호출한다. 프로필은 `ParticipantProfiles` → `WorldProfiles`, 작업실 디렉터리·입장 승인은 `StudioDirectory`/`StudioPasswords` → `WorldStudios`, 친구·모임 목적지는 `VisitTargets` → `WorldSocial`/`StudioGatherings`를 따른다. producer API의 기존 AFTER_COMMIT bridge → world API consumer record → `StudioChanges` → infra `StudioEventRelay` → `StudioFeed`/`StudioWorldFeed` → actor 순서로 디렉터리 변경을 반영한다. 건물 하나 = 월드 액터 하나(ADR-0002).

- **모듈**: world-domain → kernel, world-app → 자기 domain/kernel, world-api → 자기 app 및 허용된 realtime/event/protocol 기술 모듈, world-infra → 자기 app/domain 및 identity/studio/social API. API는 infra에 의존하지 않고 infra도 자기 API에 의존하지 않는다. runnable은 world API만 사용하며 production infra는 runtimeOnly로 조립한다. 실제 world app/domain/infra 접근은 runnable production에서 금지한다.
- **domain** `world.domain`(불변 record, `@CheckReturnValue`): 평범한 입력 모델 `FloorMap`(격자 크기, 타일 32px, **충돌 사각형 목록**(px, 반열림), 스폰, 좌석, 문, 엘리베이터 영역, 작업실 칸 수 — `.tmj` 를 읽어 만드는 일은 `world-infra` 의 `TiledMapReader`). 걷기 모델(R22, `packages/art/README.md` "Walk model"): 칸은 중심이 사각형 안이면 막힘, 4방향 한 걸음은 중심–중심 선분이 사각형과 만나면 막힘(`blockedCells`, `isStepBlocked`, `maps/conformance/*.walk.json` 과 일치를 테스트). `Presence`(`ParticipantId`, 이름·태그·외형 `Profile`, 발 위치 `WorldPoint`, 방향, 걷는 중, 좌석 id = Tiled 오브젝트 id 문자열(R25). 층은 담지 않는다: 액터의 층 소속이 유일한 출처), `ChatText`(공백 제거, 1–80 코드 포인트), 듣기 규칙 입력 `Hearer`(참가자·발 위치·방 문자열)·`HearingRange`(5/6타일, 클라이언트로 보내는 최대 음량 반경 2타일)·`BlockedPairs`(쌍 판단)·`HearingPair`(순서 없는 두 사람), 도메인 서비스 `HearingRule`(같은 층만, 순서 없는 쌍마다 한 번 판단해 **대칭**: A 가 B 를 들음 ⇔ B 가 A 를 들음 — 음성 강제가 발행자 쪽 구독 권한뿐이라 한 집합이 "내가 듣는 사람"이자 "나를 들을 수 있는 사람"이다(Ruling R18). 같은 방 = 들림, 방 안↔밖 = never, 방 밖끼리 = 거리 + 쌍별 히스테리시스, 차단 쌍·자기 자신 = never, ADR-0010 "들리는 사람 집합"), `MovementValidator` + 이동 예산 `MoveBudget`(R28 토큰 버킷: 128px/s × 1.2 로 차고 최대 0.5초 분량 ≈ 77px, 수락된 이동이 거리만큼 쓴다. 입장·재접속·엘리베이터 도착·앉기 때 비운다. 쉬어도 한 번의 버스트 이상 쌓이지 않고, 잘게 쪼갠 메시지로 여유가 늘지 않는다). 검사: 목표가 지도 안·충돌 사각형 밖·걸을 수 있는 칸, 직전 위치→새 위치 선분이 사각형과 만나지 않음, 지나는 칸 사이가 R22 걸음으로 이어짐(격자 모서리를 정확히 지나는 대각선은 두 직각 경로가 모두 열려 있어야 함). 좌석 점에서 일어설 때만 그 좌석 사각형을 좌석 칸 안에서 빠져나가는 동안 면제), 층 이벤트 `FloorEvent`(sealed), 직접 응답 `WorldReply`(sealed), `WorldErrorCode`(`WLD-001`–`011`).
- **application** `world.application`: `actor.WorldActor`(단일 스레드 메일박스 `Executor`, 명령 = sealed `dto.WorldCommand`), 포트 `port.FloorMaps`(층 맵 읽기, 부팅 때 한 번), `port.ParticipantProfiles`(이름·태그·외형, DB 조회라 액터 스레드에서 부르지 않는다), `port.WorldOutbox`(액터 스레드에서 불림: 큐에 넣기만, I/O 금지, 예외 금지. 액터는 명령 하나의 응답·방송을 상태 변경이 끝난 뒤 한꺼번에 내보낸다), `port.WorldScheduler`(20Hz 틱·주기 점검), `port.WorldConnections`(살아 있는 소켓 확인), `port.WorldMetrics`(명령마다 처리 시간, 구현 `world.infrastructure.metrics.MicrometerWorldMetrics` — `loft.world.command`, M2 W9), 읽기 포트 `port.RoomMembership`(`RoomId(studioId)`, 액터 상태에서 답한다. M3 는 항상 빈 값, M4 가 채운다), 출력 `dto.AudibleSet`(`WorldOutbox.audibleSet`, M3 V2. 층·방을 담는다, V5), 읽기 명령 `WorldCommand.Locate` → `dto.Whereabouts`(신고 맥락, V5). 액터는 층마다 연결된 쌍 집합을 히스테리시스 상태로 갖고 각 사람의 집합을 거기서 파생한다(V2b). 퇴장·유예 시작(소켓 닫힘, R19)·엘리베이터·새 연결로 재입장 때 그 사람의 쌍을 지운다. 차단 쌍은 액터가 갖는다(`Join` 에 담긴 입장자의 차단 목록, `SetBlocks`/`AddBlock`/`RemoveBlock` 명령, Ruling R4): world app/domain은 social 타입을 참조하지 않고 WorldBlocks와 caller infra → social API 경계가 넣어 준다. 시간은 주입한 `Clock`. 테스트는 같은 스레드 실행기 + 가상 시계·스케줄러.
- 상호작용 범위(R25, 웹 W7 과 같은 값): 앉기 = 좌석 점에서 1.5타일(48px) 이내, 앉으면 위치 = 좌석 점·방향 = 좌석 `facing`. 엘리베이터 = 발이 엘리베이터 영역을 32px 넓힌 안. 엘리베이터 도착 = 새 층의 빈 스폰.
- 층 `seq` 는 층마다 단조 증가하고, 층 방송은 보낸 사람을 포함해 그 층의 모든 연결된 사람에게 간다(R16). 입장·엘리베이터는 `PresenceJoined` 를 먼저 순번 매긴 뒤 스냅샷을 찍는다. 말풍선·이모지는 방송만 하고 상태·스냅샷에 남기지 않으며, 층 seq 없이(seq 0) 보낸 사람과 차단 쌍인 사람을 빼고 보낸다(R3). 사람마다 속도 제한: 말풍선 2/s, 이모지 3/s, 앉기·일어서기 2/s, 엘리베이터 1/s(넘으면 직접 `WLD-004`).
- **infrastructure** `world.infrastructure`: `external.map.TiledMapReader`(`.tmj` 의 `collision`·`spawn`·`seat`·`door`·`elevator` 오브젝트 층만 읽는다. 타일 층·타일 오브젝트·GID 는 읽지 않는다. 스폰 = 덮는 걸을 수 있는 칸의 중심, 좌석 id = Tiled 오브젝트 id, `slot` 1–4 문 수 = 작업실 칸 수, 깨진 맵은 부팅 실패), `external.map.TiledFloorMaps`(R2: 층 "1" = `hall-1f`, 2층 이상 = `floor-template`(층 목록은 studio 의 `studio_floor`, 2층은 마이그레이션 시드), 작업실 내부 = `studio`, 클래스패스 `maps/<map>.tmj` — Gradle 이 저장소 `maps/*.tmj` 를 복사, R8), `external.identity.IdentityParticipantProfiles`. 로더 테스트는 `maps/conformance/*.walk.json`(loft-walk-v2: 칸·걸음·스폰·문·좌석 칸)과 일치를 확인한다(형식을 아는 곳은 테스트의 `WalkVector` 하나).
- 액터·틱·순번·이동 예산·유예·정원·속도 제한·송신 큐·4409 의 결정은 ADR-0010 에 모았다.
- WebSocket decoder/handler와 event 입력은 world API, join/profile/block/navigation 규칙은 world app, Protobuf 출력 변환·소켓 FIFO는 world infra external.realtime, actor/thread/metrics/bootstrap는 world infra runtime/lifecycle/metrics가 소유한다.

M12 K2의 입장·내보내기도 기존 `world → studio` 간선을 쓴다. world app `WorldNavigationService`가 액터에 입장 전 상태를 먼저 확인하고, bounded 입장 실행기에서 `StudioPasswords.check` → `StudioDirectoryAdapter` → studio API `WorldStudios.admit` → studio app admission를 호출한다. 비밀번호가 빈 요청도 같은 경로로 비관리자 금지 → 주인/단골 → 열림/잠금 순서를 검사하고 액터가 위치·정원을 최종 검사한다. DB/BCrypt I/O는 액터 밖이다. `KickFromStudio`는 액터에서 주인·같은 방 대상·시간·10회/분을 확인한 뒤 world-app `StudioBans` → world-infra `StudioBanAdapter` → studio API `StudioBanAccess` → studio app ban service로 양수 금지를 비동기 커밋한다. 완료 시 같은 방문인지 다시 확인하고 문 앞으로 이동, 직접 `KickResult`, 대상에게 `StudioExited(KICKED, ban_until_ms)`·복도 스냅샷을 보낸다. 실패하면 이동하지 않고 거절한다. 관리자도 내보낼 수 있지만 금지는 입장을 막지 않는다.

M18 디자인 적용([ADR-0026](adr/0026-studio-designs.md)): 선택·저장·변경 권한은 studio 소유다. studio의 커밋 뒤 이벤트를 producer API AFTER_COMMIT bridge와 world API `WorldDirectoryEvents`를 거쳐 infra `StudioEventRelay`가 디렉터리에서 다시 읽어 `StudioChanged`로 전달한다. world는 자기 값으로 받은 디자인에 맞는 지도를 고르고 액터에서 같은 방의 지도 교체·좌석 해제·멤버 이동·스냅샷 송신을 원자적으로 처리한다. 선택 → 커밋 뒤 디렉터리 push → world의 지도 선택·재배치 경로이며 기존 `world → studio` 어댑터를 사용하므로 새 BC 의존 간선은 없다.


## studio (M4 S2 에서 구현)

### StudioEvent (ADR-0034)

작업실 이벤트는 `studio.domain.model.event.StudioEvent`이며 홀 이벤트는 제거했다. 기존 네 studio 모듈에 도메인·유스케이스·영속성·API를 통합하고 gathering 네 모듈을 삭제했다. 장소/회원 mirror와 `GatheringVenues`·`StudioGatheringVenues`·`GatheringMembers`·`IdentityGatheringMembers`는 제거하고 `StudioQueries`, `StudioId`, `MemberId`, `StudioMembers.onboarded`를 쓴다. 공개 장소 id는 studio의 활성 PUBLIC 디렉터리에서 읽는다.

`studio → social`은 studio-app의 `StudioEventFriends`, `StudioEventInvitationSender`(delivered count), `StudioEventInvitationRedactor` 포트를 studio-infra가 social-app으로 구현한다. `social → studio`는 기존 친구 작업실/쪽지 장소 메타데이터 조회를 유지한다. 각 app은 자기 domain만 의존하므로 양방향 BC 파트너십에도 Gradle 모듈은 비순환이며 Spring 시작과 IT로 bean cycle이 없음을 확인한다. 생성 커밋 뒤 독립 수신자 트랜잭션으로 초대를 보내고 TAKEDOWN은 같은 트랜잭션에서 redact한다. 기존 lock 키·순서·이벤트 시점·AFTER_COMMIT push를 유지한다.

V33은 `gathering` → `studio_event` 및 그 제약/인덱스 이름만 바꾼다. HTTP gathering 경로, OpenAPI schema 이름과 JSON, protobuf, GTH-xxx, feature flags, `GATHERING_INVITE`, `message.gathering_id`는 고정 외부 계약이다. social은 opaque id만 보관하고 이벤트 상태나 테이블에 의존하지 않는다.

허용 방향 `studio → identity`, `studio → social`(M12 K1, R5). 문 사진 저장 포트 `DoorPhotoStore`는 studio-infra의 `StorageDoorPhotoStore`가 `shared:setting:storage`의 `ImageObjects`로 구현한다. 객체 삭제 의도는 작업실 변경과 같은 트랜잭션에서 공유 삭제 대기열에 기록한다(R20). `storage_write_intents`는 저장 전 독립 커밋하고 참조 저장과 함께 지워, 롤백 정리 실패도 sweeper가 1시간 유예 뒤 복구한다. 사용자는 studio 자신의 값 객체 `MemberId`(identity `UserId` 의 문자열 값)로 가리킨다. 신청자·주인 이름 조회(M4 S3)는 `studio-app` 에 포트를 두고 `studio-infra` 가 `identity-api` 으로 구현한다. 세부는 계획 `docs/superpowers/plans/2026-11-05-m4-studios.md` S2.

- **모듈** `:studio:studio-domain`(→ `shared-kernel`), `:studio:studio-app`(→ 자기 domain, `shared-kernel`), `:studio:studio-infra`(→ 자기 app·domain, `setting:database`, `shared:setting:storage`, `identity-api`, `social-app`, `spring-security-crypto`), `:studio:studio-api`(S3 가 HTTP 를 채운다. 지금은 `runnable:server`의 `runtimeOnly(studio-infra)` 로 infra 를 실행 클래스패스에 올리는 얇은 모듈). `runnable:server → studio-api`.
- **domain** `studio.domain`(불변 record, `@CheckReturnValue`): `Studio`(분양 애그리거트: 종류·층·칸·이름·소개·주인 단일 필드·잠금 해시·`lockVersion`·상태), `StudioApplication`(`PENDING`→`APPROVED`|`REJECTED`), 값 객체(`StudioId`, `MemberId`, `ApplicationId`, `FloorNumber`, `SlotNumber`, `FloorSlot`, `StudioName`, `StudioIntro`, `Reason`, `StudioPassword`), 순수 도메인 서비스 `SlotAllocator`(가장 낮은 층의 가장 작은 빈 칸, 다 차면 다음 층; UI의 미분양 칸 표시는 “비어있음”), `StudioErrorCode`(`STU-`).
- **application** `studio.application`: 포트 `repository.StudioRepository`·`StudioApplicationRepository`·`StudioFloorRepository`(애그리거트마다 하나), `port.PasswordHasher`, `port.StudioRandomPort`. 유스케이스 `StudioApplicationService.submit`, `StudioAllocationService.approve/reject/revoke/returnStudio/rename/lock/unlock`(승인은 `studio_floor` 2층 행 `FOR UPDATE` 로 직렬화), `StudioQueries.directory/floors/mine/pendingApplications/allocated`, `StudioAccessService.checkPassword`(액터 밖 BCrypt, (작업실, 사용자)당 10분에 5번 실패 후 `RateLimited`, 메모리 카운터). 이벤트 `event.*`(`StudioApplicationSubmitted`·`Approved`·`Rejected`, `StudioAllocated`, `StudioRevoked`, `StudioReturned`, `FloorAdded`, `StudioRenamed`, `StudioLockChanged`)는 트랜잭션 안에서 발행하고 `@TransactionalEventListener(AFTER_COMMIT)` 로 받는다(ADR-0003).
- **infrastructure** `studio.infrastructure`: 테이블 `studio_floor`(2층 시드), `studio`(공개 작업실 2행 시드, 부분 유니크 `(floor, slot)`·`owner_id` WHERE `status='ALLOCATED'`), `studio_application`(부분 유니크 `applicant_id` WHERE `PENDING`), `StudioJpaConfig`, JPA 엔티티·손 매퍼·`*RepositoryImpl`, `external.crypto.BCryptPasswordHasher`(SHA-256 → Base64 → BCrypt, 72바이트 한계 때문), `external.random.StudioSecureRandomAdapter`.
- **S3 추가**: `studio-app` 포트 `port.StudioMembers`(이름·태그, 없는 계정은 빠짐) ← `studio-infra` 의 `external.identity.IdentityStudioMembers`(`identity-api` 의 `MemberDirectory`, Gradle `studio-infra → identity-api`), 관리자 목록 `service.StudioAdminQueries`. **api** `studio.api`(모듈 `studio-api`): `MyStudioApi` ← `MyStudioController`(`/api/me/studio` 계열, `/api/studio-applications`), `AdminStudioApi` ← `AdminStudioController`(`/api/admin/studio-applications`, `/api/admin/studios`), OpenAPI 보정 `StudioApiGroupConfig`. 출시된 작업실 API는 항상 등록된다. `/api/admin/**`는 support/security 체인에서 인증을 요구하며 권한은 `@RequireAuthority` aspect와 identity의 `AuthorityVerifier` SPI가 확인한다(세션 `ROLE_ADMIN` 과 저장된 역할 둘 다, KI-005).

M12 K1/K2 추가:

- **domain/application:** 문 값 `DoorPlateColor`·`DoorIntro`·`DoorPhoto`, `StudioDoorService`·`DoorPhotoValidator`, 커밋 뒤 `StudioDoorChanged` → 기존 `StudioEventRelay` → 슬롯/층 목록 사진 버전·명판·소개 갱신. `StudioRegulars`(최대 50명), `StudioRegularsService`·`StudioBanService`, `StudioRegularsRepository`·`StudioBanRepository`는 studio 소유다. 단골 exact-name 조회와 현재 관리자 역할은 `StudioMembers` → identity-api으로 읽는다. 목록은 주인만 보며 `GET /api/studios/{id}`에는 단골 전체 목록 대신 호출자의 `viewerIsRegular`를 담는다.
- **영속:** `V14__studio_regulars_bans.sql`의 `studio_regular(studio_id, member_id, added_at)`·`studio_ban(studio_id, member_id, until)`는 각각 `(studio_id, member_id)` PK, member 인덱스, BC 간 FK 없음. 단골 쓰기는 studio 행 잠금 + 차등 INSERT/DELETE, 탈퇴 cleanup과 경합해 남은 행도 계정 존재 검사로 권한·한도에서 제외하고 다음 쓰기에 정리한다(R21). 반납·회수 이력은 남으며 새 분양 id에는 승계하지 않는다.
- **문 관련 열:** `V15__studio_door.sql`은 `studio.plate_color`(nullable 8색), `door_intro`(기본 빈 문자열), `door_photo_key`(nullable), `door_photo_version`(기본 0)와 체크 제약을 더한다. `studio_door_photo_versions` 시퀀스는 롤백에도 버전을 재사용하지 않는다. 사진 삭제 후에도 DB 카운터는 유지하되 DTO에 사진 없음은 버전 0으로 노출한다. 같은 V15에서 생긴 복구 저널은 V34에서 `storage_write_intents`로 이름을 바꾸고 shared:setting:storage가 소유한다.
- **API:** 주인 문 꾸밈 `/api/me/studio/door-photo`·`door-plate`·`door-intro`, 주인 단골 `/api/me/studio/regulars`, 세션 인증 사진 읽기 `/api/studios/{id}/door-photo?v=`, 관리자 사진 삭제 `/api/admin/studios/{id}/door-photo`. PNG 검증·사진 참조는 studio, 객체 수명주기는 shared:setting:storage가 맡는다.

## moderation (M3 V3 에서 구현)

문 사진 신고는 `ReportableDoorPhotos` 포트 → moderation-infra의 studio-app 조회 어댑터로 활성 분양 작업실의 주인·현재 사진 버전을 확인한다(`moderation → studio`, R10).

허용 방향 `moderation → identity`, `moderation → studio`: 사용자는 moderation 자신의 값 객체 `MemberId`(identity `UserId` 의 문자열 값)로 가리킨다. 존재·현재 역할·닉네임은 `moderation-app` 의 포트 `port.Members` 를 `moderation-infra` 의 `IdentityMembers` 가 identity-app(`UserRepository.findById`·`findAllById`)으로 구현한다. 역할은 매번 다시 읽는다(KI-005).

- **모듈** `:moderation:moderation-{domain,app,infra,api}`. infra는 자기 app·domain, `setting:database`, identity-app, studio-app, world-api를 사용하며 Runnable이 infra를 `runtimeOnly`로 조립한다. `runnable:server → moderation-api`는 신고 API를 조립하고 신고 맥락 배선은 moderation 내부에 있다. 사용자 간 차단은 social 소유다([ADR-0033](adr/0033-social-absorbs-message-and-blocks.md)).
- **domain** `moderation.domain`(불변 record, `@CheckReturnValue`): `Report`(대상 `ReportSubject` = `MEMBER` / `DOOR_PHOTO` / `MESSAGE`, `ReportStudioId`, 사진 버전 또는 `ReportedMessage` 스냅샷, `ReportId` UUID v7), `ReportReason`(`HARASSMENT`·`SEXUAL`·`SPAM`·`OTHER`), `ReportContext`(상대 닉네임·시각·선택적 위치). `OTHER` 설명 필수 `MOD-005`, 설명 500 코드 포인트 상한 `MOD-006`, 자기 신고 `MOD-004`. `ModerationErrorCode`는 MOD-002와 MOD-004–009를 유지하고 MOD-001/003 번호를 재사용하지 않는다.
- **application** `moderation.application`: `repository.ReportRepository`, 읽기 전용 `dao.ReportDao`(최신순 키셋 `ReportCursor`), `port.Members`, `port.ReportContextSource`, `port.ReportLocations`, `port.ReportableDoorPhotos`. `ReportService.file/fileDoorPhoto/fileMessage`가 신고를 접수하며, `ReportAdminService.page`는 현재 ADMIN만 허용한다(기본 20·최대 100).
- **infrastructure** `moderation.infrastructure`: `reports` 테이블(Flyway V7/V17/V29, BC 간 FK 없음), `entity.ReportJpaEntity`, `ModerationJpaConfig`, `ReportRepositoryImpl`·`ReportEntityMapper`(jsonb 맥락), `external.identity.IdentityMembers`, `external.world.WorldReportContextSource`가 app port `ReportLocations`를 world API `WorldAccess.locate`로 구현한다. app `ReportContexts`가 닉네임·시각·동일 공간 위치를 결합한다. 계정이 지워져도 신고는 남긴다.
- **api** `moderation.api`: `ReportApi` ← `ReportController`(`POST /api/reports` → 201 `{id}`), `AdminReportApi` ← `AdminReportController`(`GET /api/admin/reports?cursor=&limit=`), `ModerationApiGroupConfig`. 두 컨트롤러는 항상 등록된다(ADR-0042). 로그인·온보딩·CSRF는 다른 `/api/**`와 같고, 신고 속도 제한은 5/10분이다.

M12 K5의 `V17__moderation_report_subject.sql`은 `reports.subject_kind`·`subject_studio_id`·`subject_photo_version`와 대상 조합 체크를 추가한다. 기존 nullable kind는 `MEMBER`로 읽는다. 사진 신고 요청은 `subject: {kind: "DOOR_PHOTO", studioId}`이며 주인·버전은 서버가 조회한다. `ReportSubjectView`는 신고 당시 버전과 현재 버전을 함께 반환한다. 현재 사진만 제공하며 교체된 사진의 증거 보관은 하지 않는다(TD-035). 사진 삭제는 moderation이 수행하지 않고 studio의 관리자 API가 맡는다.

M22 R26 의 `V29__message_reports.sql` 은 `reports.subject_message_id`·`subject_conversation_id`·`subject_message_body`·`subject_message_sent_at` 와 `MESSAGE` 대상 체크(스냅샷 네 열은 `MESSAGE` 일 때만, 모두)를 추가한다. `ReportSubject.Kind.MESSAGE` 는 `ReportedMessage` 스냅샷(쪽지 id·대화 id·보낸 그대로의 본문·보낸 시각, 보낸 사람 = `target_id`)을 갖는다. 접수는 `ReportService.fileMessage` 하나로, social BC가 부른다(`social → moderation`; moderation은 social의 쪽지 표를 읽지 않고 받은 스냅샷만 보관한다, R2·ADR-0033). 스냅샷은 쪽지 90일 정리와 보낸 사람 탈퇴 뒤에도 남는다. `POST /api/reports` 는 `MESSAGE` 대상을 받지 않는다(`MOD-009`). 관리자 목록의 `AdminReportSubject.message` 가 스냅샷이다(다른 대상은 null).

## voice (M3 V4 에서 구현)

허용 방향 `voice → world`(와 아직 쓰지 않는 `voice → studio`). LiveKit 입장 토큰 발급과 탈퇴한 사용자 내보내기만 한다. 듣기 집합 계산은 `world` 의 `HearingRule` 이 유일한 구현이고, 강제는 클라이언트의 발행자 쪽 구독 권한이다(Ruling R18, ADR-0014): 서버는 LiveKit 에 구독 호출을 하지 않는다. 집합은 voice 가 아니라 world infra(`WorldOutbound.audibleSet`, 아래 "social·voice 배선")가 듣는 사람에게 보내고, 웹의 `entities/voice` 가 받은 집합을 허용 목록과 구독에 건다. voice 빈은 항상 등록되며 LiveKit 설정은 필수다(ADR-0042, R17/R24 폐기). 끝에서 끝까지의 확인은 라이브 e2e `apps/web/e2e/live/voice.spec.ts`(진짜 LiveKit, 먼 사람 0 바이트), SFU 부하는 `corepack pnpm voice:smoke`(`docs/load-smoke.md`).

- **모듈** `:voice:voice-domain`(→ `shared-kernel`), `:voice:voice-app`(→ 자기 domain, `shared-kernel`), `:voice:voice-infra`(→ 자기 app·domain, `world-app`, LiveKit JVM 서버 SDK `io.livekit:livekit-server`), `:voice:voice-api`(→ 자기 app, `runnable:server`의 `runtimeOnly(voice-infra)`). `runnable:server → voice-api`, voice-app은 회귀 테스트에서만 직접 의존한다.
- **domain** `voice.domain`: `VoiceRoom`(`loft-<worldId>`), `VoiceParticipant`(identity = `UserId` 문자열, name = 닉네임 이름). 에러 코드는 M3 에서 없다(`VOC-` 접두어만 확정, 토큰 실패는 `COM-401`/`403`/`404`/`429`).
- **application** `voice.application`: 유스케이스 `service.VoiceService`(`issueToken`, `removeDeletedUser` — `@Service`·`@RequiredArgsConstructor`로 등록), 포트 `port.VoiceDirectory`(월드 id·닉네임 이름), `port.VoiceTokenIssuer`(서명, 네트워크 없음), `port.VoiceRoomAdmin`(`removeParticipantAsync`: 바로 돌아오고 실패는 던지지 않는다).
- **infrastructure** `voice.infrastructure`: `config.VoiceInfraConfig`(항상 등록되는 LiveKit 빈), `config.LiveKitProperties`(`loft.voice.livekit.{url, api-url, api-key, api-secret, token-ttl}`, 항상 바인드·검증, `toString` 은 키·시크릿을 가린다), `external.livekit.LiveKitTokenIssuer`(권한은 정확히 `roomJoin`·`room`·`canSubscribe`·`canPublish`·`canPublishSources=[microphone]`·`canPublishData=false`·`canUpdateOwnMetadata=false`, TTL 10분, 만료 시각은 주입한 `Clock`), `external.livekit.LiveKitRoomAdmin`(RoomService `RemoveParticipant` 를 자체 가상 스레드 실행기에서, 결과는 `loft.voice.livekit.calls{call=removeParticipant, outcome=removed|absent|failed}`, SDK HTTP 로그 끔), `external.world.WorldVoiceDirectory`(world-app 의 `ParticipantProfiles` 로 닉네임 이름, `WorldSettings.defaults().worldId()` 로 월드 id).
- **api** `voice.api`: `VoiceApi` ← `VoiceController`(`POST /api/voice/token` → `{token, url}`. 익명 401, CSRF 403, 온보딩 전 403 `IDN-004`, 사용자당 10회/분 넘으면 429 `COM-429` + `Retry-After`. 컨트롤러는 항상 등록된다(ADR-0042)).
- **identity 를 모르는 이유와 탈퇴 처리**: `voice → identity` 는 허용되지 않는다. 닉네임은 world 를 거쳐 읽고(`ParticipantProfiles`), 탈퇴는 identity의 AFTER_COMMIT bridge가 발행한 `identity.user-deleted` name/JSON을 voice API `event.VoiceAccountRemoval`이 자체 record로 받아 `VoiceService.removeDeletedUser`를 부른다. registry의 `after = "world.user-deleted"`로 world 다음 voice 순서를 명시한다.
- **탈퇴 뒤 토큰**: `RemoveParticipant` 는 연결을 끊을 뿐 이미 발급한 JWT 를 취소하지 않는다. 수정한 클라이언트는 남은 TTL(최대 10분) 동안 같은 토큰으로 다시 들어와 방 목록에 보일 수 있다. 토큰에 추가 권한은 없고 듣기는 발행자 쪽 구독 권한(R18)이 막으므로 M3 에서는 TTL 이 이 창의 상한이다(리뷰 V4 M2). 더 줄이려면 TTL 을 낮추거나 LiveKit 웹훅으로 재입장을 내보낸다.

## playback (M5 P4 에서 구현)

재생 타임라인은 월드 액터가 아니라 이 BC 가 메모리에서 소유하고, world 는 청중 사본과 점유 알림만 내준다(ADR-0015).

M6 F3: `playback-app`의 `PerformStages` 포트를 `playback-infra.external.world.WorldPerformStages`가 world API `WorldPlaybackAccess`로 연결하며 playback 식별자를 문자열로 변환한다. 곡이 PLAYING으로 커밋되면(1.5초 시작 여유 포함, R21) 채널 잠금 아래 현재 청중을 확인해 begin을 큐에 넣고, 곡이 멈추는 모든 경로에서 end를 큐에 넣는다. 122 보고는 `playback.api.realtime.PlaybackRequests` → `PlaybackRealtimeService` → infra bounded 실행기에서 `PerformMarginService`로 전달된다(액터에서 playback 호출 없음). 보고는 현재 perform 곡의 청중만, 한 보고자당 4초에 한 번 받는다. boost는 다음 곡 경계에서만 바뀌고 IDLE이면 0이다. `NowPlaying.delay_ms`는 실제 D, `PlaybackState.listener_delay_ms`는 저장된 설정이다. 서버 perform 플래그가 꺼지면 begin/end·보고·boost는 동작하지 않는다. `PlaybackMetrics`는 playback-infra.metrics의 Micrometer 어댑터로 연결한다.

허용 방향 `playback → studio`, `playback → identity`(표, M5 P5). 호출자의 지금 닉네임 이름(`#tag` 없이 — 설계 §7 이름표 규칙, 추가한 사람 이름 스냅샷 R17)과 저장된 역할(KI-005)은 `playback-app` 의 포트 `port.PlaybackMembers` 를 `playback-infra` 의 `external.identity.IdentityPlaybackMembers` 가 identity-api internal.MemberDirectory으로 구현하고, `service.PlaybackActors` 가 세션의 `ROLE_ADMIN` 과 저장된 역할이 둘 다 관리자일 때만 관리자로 본다(`/api/admin/**` 와 같은 규칙). 작업실 종류·주인은 `playback-app` 의 포트 `port.StudioDirectoryView` 를 `playback-infra` 의 `external.studio.PlaybackStudioDirectory` 가 studio-app(`StudioQueries.active(StudioId)`)으로 구현하고, 회수·반납(`StudioRevoked`·`StudioReturned`, AFTER_COMMIT)은 `playback.api.event.PlaybackStudioEvents` 이 받아 `QueueService.clear` 를 부른다(엔진은 자기 트랜잭션 REQUIRES_NEW). 사용자는 playback 자신의 값 객체 `MemberId`(identity `UserId` 의 문자열 값), 업로드는 `UploadId`(track Track의 id 값)로 가리킨다. Playback audience/occupancy and realtime boundaries are described in the PR 6 paragraph below. `playback → track`(M5 P6): `external.track.TrackLookupAdapter`(`UploadLookup`, `TrackQueries.find`), `external.track.TrackMediaUrls`(`MediaUrls`, `TrackQueries.media` — 청중 확인 뒤에만), `listener.TrackQueueCleanup`(`UploadTrackDeleted` AFTER_COMMIT → `QueueService.removeUpload`). 상태 발행과 소켓 기준점/요청 응답은 playback API/app 소유다(PR 6 아래).

- **모듈** `:playback:playback-domain`(→ `shared-kernel`), `:playback:playback-app`(→ 자기 domain, `shared-kernel`, `spring-tx`), `:playback:playback-infra`(→ 자기 app·domain, `setting:database`, `studio-app`, `identity-app`, `world-api`, `track-app`, Jackson, Micrometer), `:playback:playback-api`(REST/WS/event, M5 P5: `PlaybackApi`·`AdminHallPlaylistApi`, `runnable:server`의 `runtimeOnly(playback-infra)`). `runnable:server → playback-api`, `→ playback-app`(실시간 어댑터, M5 P6).
- **domain** `playback.domain`(불변 record, `@CheckReturnValue`): `ChannelId`(`studio:<id>`·`hall`), `ChannelKind`(`QUEUE`·`PLAYLIST`), `PlaybackChannel`(애그리거트: `ListenerDelay` + 곡 목록, 한도 대기 50·사람당 5, 옮기기), `QueueItem`, `SongDuration`, `SoundCloudUrl.parse`, `Timeline`(메모리 타임라인: 시작 여유 1500ms, `startedAt = max(now+1500, prevEnd + max(0, prevD − nextD))`, 빈 채널 = 지금 곡 끝남, 낡은 건너뛰기 `PLY-007`, 플레이리스트 커서), 도메인 서비스 `PlaybackPermissions`(권한 표), `PlaybackErrorCode`(`PLY-003`–`015`(retired 번호는 NAMING 참고)).
- **application** `playback.application`: 포트 `repository.PlaybackChannelRepository`(채널 행 `FOR UPDATE` 잠금 + 곡), `port.ChannelAudience`, `port.StudioDirectoryView`, `port.UploadLookup`, `port.PlaybackPublisher`(채널 잠금 아래 버전 순서로 불림: 큐에 넣고 바로 돌아간다), `port.PlaybackScheduler`(곡 끝 타이머), `port.SoundCloudMetadata`, `port.PlaybackMembers`(호출자 이름·역할, M5 P5), `port.MediaUrls`(업로드 곡의 짧게 사는 읽기 URL, `playback-infra` 의 `external.track.TrackMediaUrls` 가 track-app `TrackQueries.media` 로 구현, M5 P6). 유스케이스 `service.PlaybackEngine`(채널마다 잠금 + 메모리 `Timeline`, 변경마다 자기 트랜잭션, 커밋 뒤 실패하지 않는 상태 만들기(업로드 정보 조회 실패는 빼고 보냄)·타이머 다시 걸기·버전·발행. 곡 끝 타이머만 믿지 않는다: 모든 변경 뒤 다시 걸고, 1초마다 "끝났는데 재생 중"인 채널을 넘기는 점검(실패하면 30초까지 지수 백오프). 점유도 알림만 믿지 않는다(M5 P6 판정 R37): 같은 점검이 아는 채널마다 타임라인의 점유와 `ChannelAudience.isOccupied` 를 비교해 다르면 청중 쪽을 적용하고, 실패한 점유 변경은 같은 백오프로 다시 맞춘다. 낡은 점유로 곡 끝이 오면 넘기지 않고 비운다. 첫 조회는 저장소를 읽기만 한다. 닫힌(회수·반납) 채널은 그 실행 동안 `PLY-010`), `service.QueueService`(작업실 큐), `service.HallPlaylistService`(홀, 관리자), `service.PlaybackActors`(HTTP 호출자 → `Actor`), `service.PlaybackMediaService`(미디어 URL: 그 채널 청중·관리자만, R9). 결과 `PlaybackStateView`(`version` = 부팅 ms × 1000 + 카운터).
- **infrastructure** `playback.infrastructure`: 테이블 `playback_channel`·`playback_item`(Flyway `V8__playback.sql`, `(channel_id, position)` 유니크는 deferrable), `config.PlaybackJpaConfig`, JPA 엔티티·손 매퍼·`PlaybackChannelRepositoryImpl`, `config.SoundCloudConfig`(공개 oEmbed, API 키 없음, 연결·본문 전체 3초, PLY-014/015), `scheduler.ExecutorPlaybackScheduler`(타이머 스레드 하나 → 가상 스레드), `external.studio.*`, `external.world.*`, `external.track.*`와 `listener.*`(M5 P6).

M12 K2Q의 `QueuePolicy`는 studio가 아닌 **playback** 소유다. `V16__playback_queue_policy.sql`은 `playback_channel.queue_policy NOT NULL DEFAULT 'ANYONE'` 및 `ANYONE`/`OWNER_AND_REGULARS` 체크를 추가한다. `StudioDirectoryView` → `PlaybackStudioDirectory` → studio-app `StudioRegularsService.isRegular`로 현재 단골 여부를 읽는다(기존 `playback → studio`). `PlaybackPermissions`는 제한 정책에서 남의 곡 삭제·건너뛰기와 모든 순서 변경을 방 안 주인·단골로 제한하고, 자기 곡 삭제·건너뛰기 및 공개 작업실 규칙은 유지한다. 주인 전용 `PUT /api/studios/{id}/playback/queue-policy`는 204, HTTP 상태 `queuePolicy`와 실시간 `PlaybackState.queue_policy`(필드 6)에 정책을 싣는다.

## track — Track 계층과 LibraryTrack (ADR-0035·0036·0039)

ADR-0039 renames the bounded context from library to track. Library remains the collection
aggregate; `/api/library`, `/api/uploads`, LIB-/UPL- errors and all other wire contracts stay fixed.

허용 방향 `track → identity`: 주인은 track 자신의 값 객체 `MemberId`(identity `UserId` 의 문자열 값)로 가리킨다. identity의 name/JSON 탈퇴 fact와 TrackAccounts 포트(MemberDirectory.requireExisting, 계정 생존 검사)를 쓴다. `playback → track`(M5 P4–P6): playback-infra 가 track-app 의 `TrackQueries`(`find`, `media`)와 `UploadTrackDeleted` 를 쓴다. track-infra는 playback-app을 호출한다. 양방향 파트너십이지만 Gradle 모듈과 Spring bean 그래프는 비순환이다.

- **모듈** `:track:track-domain`(→ `shared-kernel`), `:track:track-app`(→ 자기 domain, `shared-kernel`. `java-test-fixtures`: 코드로 만드는 작은 mp3 `Mp3Fixtures`, `InMemoryTrackRepository`, `FakeTrackFiles`), `:track:track-infra`(→ 자기 app·domain, `setting:database`, `shared:setting:storage`, `identity-api`, ID3 라이브러리 jaudiotagger), `:track:track-api`(컨트롤러·OpenAPI, `runnable:server`의 `runtimeOnly(track-infra)`). `runnable:server → track-api`(테스트만 `→ track-app` 과 그 test fixtures).
- **domain** `track.domain`(불변 record): `UploadTrack`(애그리거트, `TrackId` UUID v7, 주인 `MemberId`, `TrackTitle` 1–100 코드 포인트 `UPL-006`, `Cover` jpg/png/webp 2MB `UPL-007`, `AudioFacts` 길이·LAME 인코더 지연/패딩, 객체 키), `StorageQuota`(mp3 + 커버 합 200MB `UPL-003`), `TrackLimits`, `TrackErrorCode`(`UPL-001`–`008` 중 `UPL-005`는 폐기).
- **application** `track.application`: 포트 `repository.TrackRepository`(쓰기·조회 + 주인별 잠금 `lockOwner` + 객체 삭제 대기열), `port.TrackFiles`(`put`·`delete`·`readUrl` → `TrackReadUrl`(URL, 만료 시각)), `port.TrackWriteJournal`(업로드 쓰기 의도), `port.TrackObjectRemovals`(커밋 후 삭제·재시도), `port.Mp3Probe`(프레임·길이·ID3). 유스케이스 `service.TrackService`(`upload`·`update`·`replaceCover`·`delete`·`deleteAllOf`·`removeQueuedObjects`. 쓰기는 `REQUIRES_NEW` 트랜잭션), `service.TrackQueries`(`mine`·`find`·`coverUrl`·`media`, 읽기 URL 1시간). 이벤트 `event.UploadTrackDeleted(uploadId, ownerId)`(지우는 트랜잭션 안에서 발행, 받는 쪽은 AFTER_COMMIT).
- **infrastructure** `track.infrastructure`: `tracks`·`upload_tracks`·`soundcloud_tracks` (V36, JPA JOINED) 및 가방 `library_tracks`·폴더·소속 (JdbcTemplate), `repository.TrackRepositoryImpl`(잠금 = PostgreSQL advisory lock `UPL\1` + 주인 해시, 삭제 대기열 메서드는 공유 `ObjectRemovalQueue`로 위임), `external.mp3.FileMp3Probe`·`MpegFrameScanner`(mp3 검사·ID3), `external.storage.StorageTrackFiles`·`StorageTrackWriteJournal`·`StorageTrackRemovals`(업로드 포트를 shared:setting:storage로 구현), `TrackStoredObjectReferences`(현재 Track 행이 가리키는 키인지 확인하는 공유 SPI 구현), track API `event.TrackAccountDeletionCleanup`(`identity.user-deleted-cleanup` AFTER_COMMIT → 자기 app cleanup → `deleteAllOf`).
- **api** `track.api`: `UploadApi` ← `UploadController`(`POST /api/uploads` multipart, `GET /api/me/uploads`, `PATCH /api/uploads/{id}`, `PUT /api/uploads/{id}/cover`, `DELETE /api/uploads/{id}`. 업로드 10/시간, 수정·커버·삭제 합쳐 30/분). 업로드 API는 항상 등록된다. 공유 저장소의 `LocalStorageController`는 `loft.storage.kind=local`일 때 등록되며 `/api/storage/local/**`는 서명만으로 permitAll·Range 206·OpenAPI 밖을 유지한다.
- **업로드 흐름(판정 R8)**: 서버를 거친다. 서블릿 컨테이너가 multipart 본문을 먼저 디스크에 받고(파일 21MiB·요청 24MiB, 넘으면 `COM-413`), 유스케이스가 mp3 를 임시 파일로 복사하며 20MiB + 1 바이트에서 멈추고(`UPL-002`), mp3 검사·태그·용량 사전 검사 → 객체 쓰기 의도(`TrackWriteJournal`) 독립 커밋 → 객체 저장 → 짧은 트랜잭션(주인 잠금 `lockOwner` → 용량 재검사 → 행 추가·flush → 의도 `claim`; 커버 교체도 update·삭제 예약 뒤 claim). 저장소 실패는 `UPL-008` 이고 행이 없다. 정리(스위퍼)가 의도를 먼저 가져갔으면 `claim` 이 모자라 `UPL-008`(TD-024). 실패한 업로드가 이미 저장한 객체는 바로 지우고, 못 지우면 대기열에 넣는다. 객체 키는 재사용하지 않는다(커버 키에 매번 새 `token`). 지운 업로드·바꾼 커버의 객체는 같은 트랜잭션에서 대기열에 들어가고 커밋 직후 그 요청의 키만 지운다. 남은 대기열은 스위퍼가 지우며, 살아 있는 행이 아직 가리키는 키는 지우지 않고 대기열에서만 뺀다.

ADR-0036: sealed `Track`은 `UploadTrack`과 사용자별 `SoundCloudTrack`이다. `LibraryTrack`은 곡을 `TrackId`로만 가리키며 폴더 소속을 담는다. `LibraryEntry`는 두 애그리거트의 불변 읽기 스냅샷이다. SoundCloud 메타데이터·playable·refreshRevision은 SoundCloudTrack 소유이며, SoundCloud 가방 항목을 지우면 그 Track도 같은 tx에서 지운다. 업로드는 insert/flush 뒤·저널 claim 앞에 빈 LibraryTrack을 같은 tx에서 만든다. 업로드 add/delete는 UPL owner advisory lock 뒤 library_owner 행 잠금을 잡아 collection 읽기와 직렬화한다. 업로드 삭제는 Track → LibraryTrack → membership FK cascade로 같은 tx에서 정리하며 TrackLibraryCleanup은 제거했다. playback은 UploadTrackDeleted를 AFTER_COMMIT으로 계속 받는다. 탈퇴는 TrackAccountDeletionCleanup이 AFTER_COMMIT에 업로드 deleteAllOf를 먼저 완료한 뒤 TrackAccountDeletion.delete를 호출한다. 두 단계는 각각 REQUIRES_NEW이며 후자는 library_owner만 잠그고 SoundCloud Track·LibraryTrack·소속·폴더·owner를 지운다. 업로드 advisory lock → owner 행 순서에 역방향 간선을 추가하지 않는다. 쓰기 add/update는 UPL advisory lock 뒤, collection은 owner 행 잠금 뒤 TrackAccounts → identity UserRepository.exists로 생존을 확인한다(없으면 404 IDN-005, 업로드 실패 객체 정리 유지). 정리의 lockForDeletion은 같은 INSERT ON CONFLICT/행 잠금으로 미커밋 첫 owner insert도 기다리며 생존 검사는 생략한다. 두 번째 단계는 UPLOAD가 남으면 삭제 전 실패·롤백한다. 두 번째 단계 실패는 롤백·로그하며 이벤트 재실행은 이미 지운 업로드를 건너뛰고 나머지 정리를 재시도한다(자동 재시도 없음, ADR-0036). SoundCloud playback은 외부 sourceRef와 스냅샷을 쓰므로 영향을 받지 않는다.

객체 저장소는 `shared:setting:storage` 소유다. `/api/storage/local/**`는 track-api가 아닌 shared storage의 숨긴 컨트롤러가 제공한다. `UploadApi`·요청/응답 타입은 고정 HTTP·OpenAPI 계약 이름으로 유지하며 UPL- 오류는 `TrackErrorCode`의 wire 예외다.

## 공유 커널 (`shared`)

- 위치: Gradle 모듈 `apps/server/shared/kernel`, 패키지 `com.jeeklee.loft.shared..` 중 `setting.database..`·`setting.storage..`·`support.concurrency..`를 제외한 부분. `setting.storage..`는 아래 공유 저장소 모듈에만 둔다. BC 모듈·`runnable:server` 안에는 `shared` 코드를 두지 않는다.
- 담는 것: BC 를 가로지르는 원시 타입만 — 에러 모델(`shared.exception`: `ErrorCode`, `ErrorType`, `AbstractException` 과 9개 하위 예외(429 `TooManyRequestsException` 은 M4 S2, 413 `PayloadTooLargeException` 은 M5 P2, 503 `ServiceUnavailableException` 은 M5 P4), `ExceptionCreator`, `CommonErrorCode`), ID·값 객체 기반 타입, HTTP 속도 제한 표시 `shared.ratelimit.RateLimited`(어노테이션만. 집행은 조립 루트 `api.config.RateLimitInterceptor`). 비즈니스 로직은 두지 않는다.
- 의존할 수 있는 것: JDK(와 컴파일 시 Lombok, 널 어노테이션 JSpecify)뿐. 어떤 BC 에도, `api`·`protocol` 에도, Spring·Jakarta·Jackson 에도 의존하지 않는다.
- 의존할 수 있는 쪽: 모든 BC 와 `api`.
- 강제: Gradle 컨벤션 `loft.shared-kernel`(프레임워크 제외, loft 모듈 의존 금지), `SharedKernelClasspathTest`, ArchUnit `SHARED_KERNEL_IS_INDEPENDENT` 와 `BC_SLICES_RESPECT_CONTEXT_MAP`, 다른 모듈에 `shared` 클래스가 생기면 `ArchitectureTest.sharedPackageLivesInItsSharedModule`·`everyClassLivesInTheModuleItsPackageNames`.

## 공유 저장소 (`shared:setting:storage`)

- 위치: `apps/server/shared/setting/storage`, jar `loft-storage`, 패키지 `com.jeeklee.loft.shared.setting.storage..`. BC가 아닌 Spring 인프라 모듈이며 `shared:kernel`·`shared:setting:database`에만 의존한다. `<bc>-infra`와 `runnable:server`에서만 사용한다(Gradle `loft.module-boundaries`, ArchUnit `STORAGE_IS_INFRASTRUCTURE`; domain/app/api/커널은 참조 금지).
- 담는 것: `ObjectStore`·local/OCI 어댑터·설정, `SignedLocalObjects`·`LocalStorageController`, `ObjectWriteJournal`, `ObjectRemovalQueue`, `ImageObjects`, `ObjectRemovals`·`ObjectRemovalSweeper`, OCI instance-principal builder·PAR cleanup. BC의 형식 검사·quota·참조 정책은 담지 않는다.
- `StoredObjectReferences.inUse(key)` SPI는 0개 이상 구현 빈을 받는다. 하나라도 true면 객체를 지우지 않고 대기열에서만 뺀다. track-infra는 `Track.trackOf(key)` → 행 조회 → `objectKeys().contains(key)`를 그대로 구현한다. 문 사진 키는 재사용하지 않으므로 studio 구현은 필요 없다.
- V34는 `upload_object_removals` → `storage_object_removals`, `image_write_intents` → `storage_write_intents`와 PK·인덱스 이름만 바꾼다. V35는 별도로 `uploads`를 `library_tracks`로 바꾼다. 기록 → PUT → 참조 트랜잭션 claim, 실패 정리, 1시간 유예·100개 배치·`FOR UPDATE SKIP LOCKED`는 유지한다. 문 사진은 독립 기록 뒤 저널 행 잠금을 잡고 참조 커밋 때 confirm한다.
- 경로 `/api/storage/local/**`(서명만으로 permitAll, Range 206, OpenAPI 밖), `loft.storage.*`·환경 변수, `loft.upload.removal-sweep-interval`(기본 10분), 키 `uploads/<owner>/<id>.mp3`·`covers/<id>-<token>.<ext>`·`door-photos/<studioId>/<version>.png`와 잠금 키는 그대로다.

## BC 가 아닌 최상위 패키지

BC 슬라이스는 위 **10개 BC 패키지 + `admin` + `shared`** 만 대상으로 한다. `com.jeeklee.loft.(*)..` 처럼 모든 최상위 패키지를 슬라이스로 잡지 않는다.
아래 두 패키지는 BC 가 아니며 BC 슬라이스 규칙(`BC_SLICES_RESPECT_CONTEXT_MAP`) 밖에 있다. 여기에 BC 코드를 두지 않는다.

| 패키지 | 무엇 | 이 패키지가 의존할 수 있는 것 | 이 패키지를 의존할 수 있는 것 |
|---|---|---|---|
| `com.jeeklee.loft.api..` | 조립 루트(composition root): 부팅(`LoftApplication`), 설정(`config`, HTTP 속도 제한 인터셉터 포함), 전역 예외 처리(`error`), WebSocket 실시간 어댑터(`realtime`) | 모든 BC, `shared`, `protocol` | 없음(어떤 BC 도, `shared` 도 의존하지 않는다) |
| `com.jeeklee.loft.protocol..` | `packages/protocol` 에서 생성한 Protobuf Java 코드(`protocol.v1`). 손으로 고치지 않는다 | (생성 코드, protobuf 런타임만) | runnable, support/realtime 및 명시된 world API realtime / world infra realtime / playback API realtime adapter 패키지 |

- runnable production 클래스는 모든 BC app/domain/infra 접근이 금지된다. realtime 예외나 allowlist는 없다. World API/infra의 WS/event/internal 경계는 아래 PR 5 절을 따른다.
- **social·voice 배선(M3 V5, ADR-0033)**: world app/domain은 social 타입을 모르며 world infra → social API primitive 조회와 world API event records로 차단 상태를 전달한다. voice의 LiveKit 제거 consumer는 voice API에 있다.
  - 차단 → 액터(판정 R4): `WorldBlocks` 가 입장 때 소켓 스레드에서 자기 Source 포트 → world infra → `social.api.internal.WorldSocial.blockedBy`(그 사람이 한 차단, 한 방향)를 읽고 `WorldSessionService` 가 그 목록을 **`Join` 명령 안에** 담는다(메일박스 한 칸: 그 사이에 유예 만료가 끼어 차단을 지울 수 없다). 못 읽으면 입장시키지 않고 소켓을 1011 로 닫는다. 다른 사람이 한 차단은 그 사람의 입장·이벤트로 이미 액터에 있다. `UserBlocked`/`UserUnblocked`(AFTER_COMMIT) → `AddBlock`/`RemoveBlock`(액터는 월드에 없는 차단자의 `AddBlock` 을 버린다: 그 사람의 다음 입장이 다시 읽는다). 입장의 읽기 뒤에 커밋된 차단은 사용자별 세대 번호로 알아채 입장 뒤 다시 읽어 `SetBlocks` 로 보낸다.
  - 듣기 집합 → 와이어: `WorldOutbound.audibleSet` 이 `ServerMessage.voice_audible_set`(seq 0, 범위 = 월드 + 듣는 사람의 층, 작업실 안이면 작업실 범위, 반경은 `WorldSettings.hearing`)을 그 사람의 소켓 큐에만 넣는다. 항상 전달한다(ADR-0042). 큐가 소켓마다 FIFO 이고 액터가 집합을 기준점(Snapshot·FloorChanged·StudioEntered)을 보낸 명령보다 뒤의 틱에서만 만들므로 와이어에서 항상 기준점 뒤에 온다.
  - 신고 맥락(판정 R12): moderation infra `WorldReportContextSource`가 `WorldAccess.locate` → world app의 `WorldCommand.Locate`(액터 스레드에서 `CompletableFuture` 를 채운다)를 보내고 요청 스레드에서 최대 500ms 기다린다. 둘이 같은 층(또는 같은 작업실, `studio:<id>`)에 있을 때만 층과 두 사람 위치를 담고, 상대가 월드에 없거나 다른 곳이거나 답이 늦으면 위치 없이 닉네임·시각만 담는다.
  - 탈퇴 → LiveKit 참가자 제거는 voice API `event.VoiceAccountRemoval`(V4), legacy AFTER_COMMIT 경로 유지.
- 최상위 패키지를 새로 만들려면 BC 로 추가(위 표 갱신)하거나 이 표에 넣는다. 어느 쪽에도 없는 최상위 패키지는 두지 않는다. `ArchitectureRules.TOP_LEVEL_PACKAGES_ARE_KNOWN` 이 강제한다.

```mermaid
graph LR
  admin --> studio
  admin --> identity
  admin --> playback
  studio --> identity
  playback --> studio
  playback --> track
  playback --> identity
  playback --> world
  voice --> world
  voice --> studio
  moderation --> identity
  moderation --> studio
  world --> identity
  world --> studio
  track --> identity
  bulletin --> identity
  track --> playback
  social --> identity
  social --> studio
  social --> moderation
  notification --> identity
  notification --> studio
  notification --> social
  notification --> playback
  studio --> social
```

## M6 웹 오디오와 무대 연결

[ADR-0017](adr/0017-perform-decode-and-stage-ownership.md): world 무대 → PerformState/StageMove → 웹 perform store; playback → 정밀 mp3 플레이어/SongAnchor → perform 송수신. 음성 연결·publisher 권한·개인 음소거·공통 mic lease 는 voice 세션이 소유한다. 정렬 수신도 같은 듣기 권한을 따르며 모든 음성/반주는 공유 master 로 간다. 별도 BC 나 영속 무대 테이블은 없다. 실측과 한계는 [S1 M6 측정](spikes/S1-perform-sync.md), KI-040–043에 둔다. TD-026/028은 해결, TD-027 복구 점검 직렬화는 미해결이다.

## bulletin (M11)

[ADR-0020](adr/0020-bulletin-bc.md): 1층 게시판 공지와 사용자별 마지막 확인 시각을 소유한다.
작업실 신청 결과 알림과 별개다. 허용 간선은 `bulletin → identity` 하나다.

- **모듈** `:bulletin:bulletin-{domain,app,infra,api}`. `bulletin-infra → identity-api`는 현재 역할·작성자 표시에 쓰며 조립 루트는 `bulletin-api`만 의존한다.
- **domain** `Notice`(UUID v7 `NoticeId`, 제목 1–60·본문 1–2000 코드 포인트, trim, 본문 CRLF·CR → LF, 고정·작성자 `AuthorId`, 생성·수정 시각, 낙관적 버전), `NoticeReader`(사용자별 nullable `lastSeenAt`). 오류는 `BLT-001`·`BLT-002`, 없는 공지는 `COM-404`다.
- **application** `NoticeAdminService`(작성·수정·삭제), `NoticeAdminQueries`(전체 + 작성자 이름·태그), `NoticeQueries`(고정 먼저·생성 최신순 최대 50 + 전체 대상 unread), `NoticeReaderService`(확인 시각 upsert). 조회는 `NoticeDao`, 쓰기는 애그리거트별 repository, identity 호출은 자체 포트 `BulletinMembers`를 통한다.
- **infrastructure** `bulletin_notice`·`bulletin_reader`(Flyway; BC 간 FK 없음), JPA 엔티티·손 매퍼·repository·dao, `BulletinJpaConfig`. `IdentityBulletinMembers`가 identity-api을 연결한다. 탈퇴 AFTER_COMMIT 리스너는 새 트랜잭션으로 reader 삭제·작성자 null 처리를 한다.
- **api** `GET /api/notices` → `{notices, unread}`, `POST /api/notices/seen` → 204. `GET/POST /api/admin/notices`, `PUT/DELETE /api/admin/notices/{id}`. 세션·온보딩, unsafe CSRF, 현재 DB 관리자 역할 검증, `@RateLimited`(회원 목록 60/분, seen 30/분, 관리자 쓰기 합계 30/분). 플래그 없음.
- **읽음** null은 처음, 그 외에는 `createdAt > lastSeenAt`인 공지가 있으면 unread다. 수정은 생성 시각을 바꾸지 않아 다시 점을 켜지 않는다. 공지 탭을 열 때 확인 시각을 저장하며, 앱 시작·1층 도착·창 포커스 때 push 없이 재조회한다(R3).

## social (M16)

[ADR-0024](adr/0024-social-bc.md)·[ADR-0033](adr/0033-social-absorbs-message-and-blocks.md): social은 사용자가 연결하고, 대화하고, 거리를 두는 범위다. 친구 신청(PENDING/DECLINED)·대칭 친구 관계·신청 수신 설정에 쪽지와 사용자 간 차단을 포함한다. 개인 음소거는 이 범위의 클라이언트 기능이며 `localStorage`에만 있고 서버 코드·표는 없다(판정 R6).
social의 호출 간선은 `social → identity, studio, moderation`이다. PR 13부터 notification은 social의 durable name/JSON fact를 소비하며 social-app compile 의존은 없다.

- **모듈** `:social:social-{domain,app,infra,api}`. Runnable이 infra를 `runtimeOnly`로 조립한다. `social-infra`는 identity 정확한 닉네임·프로필, studio의 ALLOCATED 작업실과 PUBLIC 포함 현재 방 메타데이터, moderation의 신고 접수를 자체 app 포트 `MessageReports`로 연결한다. 차단·친구 여부는 같은 BC의 `BlockDao`·`FriendshipQueries`를 직접 쓴다.
- **친구 영속성** JDBC, `social_friend_requests`, `social_friendships`, `social_settings`(Flyway V20). BC 간 FK 없음. 단일 PostgreSQL transaction advisory lock으로 친구 변경·한도 검사·차단 정리를 직렬화한다. 쓰기 작업은 작고 실시간 presence 조회에는 이 잠금을 사용하지 않는다.
- **트랜잭션 내 차단 정리** `BlockService.block`이 차단을 저장한 뒤 `SocialService.blocked`를 직접 호출하고 나서 `UserBlocked`를 발행한다. 기존 동기 리스너는 삭제됐다. 같은 트랜잭션·같은 잠금 순서(차단자 block 잠금 → social 전역 잠금 → notification 행)로 친구·양방향 신청을 지우며, 롤백은 차단·친구·신청·알림 저장을 함께 되돌린다. world의 차단 이벤트 소비와 실시간 push는 AFTER_COMMIT이다.
- **실시간 포트** `FriendPresence.locate(Set<UserId>)`(기본 OFFLINE), `FriendNotifier.changed(Set<UserId>, Kind)`(기본 no-op), `FriendVisits.studioToVisit`(Studio 또는 NOT_FRIEND/NO_STUDIO). runnable `api.realtime`가 presence/notifier를 교체한다. 조회자별 5초 presence 캐시를 사용하되 관계·설정·방 메타데이터는 매번 읽는다. 공연 시작·끝(playback `PerformStarted`/`PerformEnded`)은 조립 루트 `api.realtime.PerformFriendPresence`가 받아 그 공연이 보이는 캐시 항목을 지운다(M22 #557, 새 BC 간선 없음). OFFLINE은 위치 없음. decline 알림은 거절한 사람에게만 간다.
- **한도** 친구 200(양쪽), outgoing 50(DECLINED 포함), 실제 새 신청 30/rolling hour. HTTP 인터셉터는 요청 단위라 멱등 재시도까지 차감하므로 사용하지 않는다. `Clock` 기반 per-user 메모리 sliding window를 사용한다(재시작 시 초기화, 단일 인스턴스 ADR-0002).
- **API** `/api/friends`와 `/api/me/friend-settings`는 항상 등록된다. 오류 SOC-001–010은 NAMING에 등록한다.

### 사용자 간 차단 (M3에서 이동, ADR-0033)

- **모델·포트** `domain.model.block.Block`은 social의 `domain.model.common.UserId`로 차단자·대상을 가리킨다. 자기 차단 MOD-001, 차단자당 200명 MOD-003; `BlockRepository`는 쓰기·차단자 잠금, `BlockDao`는 목록·방향별/양방향 존재 조회다. `SocialMembers.account`는 온보딩 전을 포함한 실제 계정 존재를 읽고, `nicknames`는 현재 이름·태그를 배치 조회한다(없는 이름은 null 응답).
- **영속성·수명** `blocks`(Flyway V7), `infrastructure.entity`의 JPA 엔티티·키, `infrastructure.repository`의 어댑터, `infrastructure.repository.jpa`의 Spring Data와 `config.SocialJpaConfig`. 두 키 advisory 잠금의 기존 MOD 네임스페이스와 canonical 차단자 문자열 해시를 그대로 쓴다. 자기 자신·없는 대상·한도 오류는 `BlockErrorCode`의 MOD-001/002/003이며 값·HTTP 상태·메시지는 고정이다.
- **API·world** `BlockApi` ← `BlockController`: `GET /api/me/blocks`, `PUT`/`DELETE /api/me/blocks/{userId}`. 멱등, 차단·해제 합계 20/분, 항상 제공(ADR-0042). 경로 UUID는 `Uuids.canonical`로 검사해 대문자를 소문자로 정규화하고 비정식·잘못된 값은 COM-400이다. `blockedIdsOf`와 `UserBlocked`/`UserUnblocked`를 조립 루트 `WorldBlocks`가 world 명령으로 잇는다.
- **탈퇴** `SocialAccountDeletionCleanup`, `BlockAccountDeletionCleanup`, `MessageAccountDeletionCleanup`는 social의 `api.event`에서 각자 record로 `identity.user-deleted-cleanup`을 받아 자기 app cleanup을 호출한다. 기존 AFTER_COMMIT 단계와 새 트랜잭션으로 친구·차단·쪽지를 정리한다. 한 정리 실패가 다른 정리를 건너뛰게 하지 않으며 쪽지 리스너의 최대 3회 재시도도 유지한다.

### 쪽지 (M22에서 흡수, ADR-0033)

[ADR-0030](adr/0030-message-bc.md)의 쪽지 정책·잠금·보관 규칙은 social 소유로 유지한다. 순서 없는 사용자 쌍마다 대화 하나(`Conversation`), 쪽지(`Message`), 참가자별 읽음 위치·안 읽은 수, 쪽지 받기 설정(`ReceiveSetting` 모두/친구만/받지 않기), 보내기 규칙(`MessagePolicy`), 하루 할당량·분당 속도 제한, 90일 보관, 탈퇴 정리를 소유한다.
별도 message BC나 Gradle 모듈은 없다. 외부 간선은 `social → identity, studio, moderation`이며 moderation에는 신고 스냅샷만 넘긴다.

- **모듈·포트** 기존 `:social:social-{domain,app,infra,api}`에 흡수했다. 조립 루트는 social-api(REST)와 social-app(`MessagePusher` 포트)을 사용한다. `SocialMembers`로 쪽지 identity 포트를 통합했다(ADR-0033 PR4): 온보딩된 닉네임만 아바타 없이 읽고, 포트의 `InvalidHandle`은 각 서비스가 기존 MSG-010/친구 오류 코드로 변환한다. `MessageReports` → `social.infrastructure.external.moderation.ModerationMessageReports`가 `ReportService.fileMessage`로 스냅샷을 전달한다. 경계만 잇던 두 쪽지 포트와 어댑터는 삭제하고 `FriendshipQueries.areFriends`와 `BlockDao.exists`(방향별 두 번, MSG-006/004 구분)를 직접 쓴다.
- **영속성** `social.infrastructure.entity`의 JPA 엔티티와 `repository.jpa`의 Spring Data는 `config.SocialJpaConfig`가 스캔하고, DAO/포트 구현은 `dao`/`repository`에 둔다. 표는 `conversation`, `conversation_participant`, `message`, `message_setting`(Flyway, BC 간 FK 없음). 보내기는 한 트랜잭션(두 참가자의 advisory lock(키 오름차순) → 대화 get-or-create `on conflict do nothing` → 쪽지 → 마지막 쪽지·안 읽은 수·`has_sent`). `(sender_id, client_id)` 로 멱등.
- **이벤트** social-app `application.event` 의 `MessageSent`(보내기 트랜잭션 안), `ConversationRead`(읽음 트랜잭션 안). PR 13부터 notification-api가 durable outbox fact를 delivery transaction에서 소비한다 (M22 N).
- **신고(R26)** `POST /api/me/messages/{id}/report` → `MessageReportService` 가 받은 사람(보내지 않은 참가자)인지, 90일 안인지 보고(아니면 모두 404 `MSG-011`) 스냅샷을 만들어 `MessageReports` 포트(social-infra `ModerationMessageReports`)로 moderation 에 접수한다. 쪽지 행은 읽기만 한다(잠금 없음). 신고는 차단·삭제·읽음을 하지 않는다. 속도 제한은 `POST /api/reports` 와 같은 `report` 예산(5/10분), 중복 제거 없음.
- **실시간** 커밋 뒤 `MessagesChanged`(230, seq 0)를 두 참가자의 모든 연결에 각자 관점의 요약으로 보낸다. REST·push는 항상 제공한다(ADR-0042).

## notification (M20)

[ADR-0028](adr/0028-notification-bc.md): four `notification-{domain,app,api,infra}` modules own inbox items, read state, dedupe, push and 30-day retention. Event flow is studio → notification and social → notification; PR 13 carries named durable facts through producer app IntegrationEvents ports and consumer-owned notification-api records, with no event compile dependency. Producers only publish and never call notification. Notification → identity resolves current actor names in one batch and consumes account deletion. Social emits FriendRequestSent/Accepted/Closed (social → notification); its consumer stores received/accepted items and closes only the addressee’s matching pending item. Studio and social business facts are consumed after the producer commit in notification-owned delivery transactions; push remains after notification commit through notification API/infra and the common outbound registry. Studio result delivery uses notification exclusively (ADR-0029).

M22 (ADR-0031): `notification → playback` consumes `PerformStarted`/`PerformEnded` (published by playback-infra off the channel lock, from one dedicated thread) for friend perform alerts; playback never calls notification. Friends come from social's internal API query `social.api.internal.NotificationSocial` (`friendsOf`, `blockedEitherWay`, existing `notification → social` edge, no social tables); social also publishes `FriendshipEnded(a, b)` on unfriend and on a block between friends. The performer's own allocated studio is read through studio's `StudioQueries` (existing `notification → studio`). "Is the friend inside that studio" is notification's `StudioOccupancy` port, implemented in notification infra through `world.api.internal.WorldAccess` from the world's room-membership copy (including disconnect grace).

M22 N (ADR-0030 "알림"): `social.message-sent`/`social.conversation-read` are durable producer facts, consumed by notification-api in group `notification.business` with FIFO per conversation across both names (ADR-0051, PR 13); social never calls notification. Unread messages from one sender collapse into one `MESSAGE_RECEIVED` item; a read to the latest message marks it read. The consumer is unconditional (ADR-0042).

M20b removes the notification feature flag and legacy acknowledgement bridge; inbox REST and push are always enabled (ADR-0029).

M20b WA removes the launched web gates for friends, bag library, studio playlists, studio designs, and studio announcements; these surfaces always use their shipped paths. Bag inventory uses `LibrarySongs`; queue selection uses `BagMultiSelect`. Voice/perform flags, capability gates, SoundCloud fallbacks, and the legacy settings redirect remain.

M20b WB: 웹 작업실·재생·작업실 관리 화면과 문 꾸밈은 항상 제공한다. 해당 웹 플래그와 OFF 전용 문 스프라이트는 제거했다(TD-037). `ClientFeatures`는 LiveKit 설정 게이트 `voice`와 음성·브라우저 능력 게이트 `perform`만 가진다. SoundCloud 대체 경로와 `/settings?tab=studio` 재지정·`#my-uploads` 앵커는 유지한다.


M23 R28 uses durable `social.messages-redacted`, retaining the original recipient batch and consumed in notification-api with persistent per-message redaction markers for out-of-order delivery: it neutralizes MESSAGE_RECEIVED previews whose lastMessageId was taken down and pushes their upserts after notification commit. It creates no item or new notification kind; retained rows are redacted even while the messages flag is off.


## PostgreSQL advisory locks (ADR-0038)

`shared.lock.AdvisoryLock` + `LockNamespace`는 JDK-only `shared:kernel`의 선언이다. `shared:support:concurrency` → `shared:setting:database`·`shared:kernel` 의존을 허용하며 `shared.support.concurrency`의 `AdvisoryLockAspect`·`PgAdvisoryLocks`·설정은 기술 인프라다(`shared.setting.storage`처럼 infra/조립 루트만 참조). 커널 패키지/클래스패스 검사에서 이 인프라 패키지는 제외한다. Spring/SpEL은 concurrency 모듈에만 둔다.

기존 트랜잭션 안에서 public bean 메서드에 `@AdvisoryLock(namespace = ..., key = "#owner.value()")`를 쓴다. 트랜잭션 advice → lock advice 순서를 명시하고 활성 트랜잭션이 없으면 즉시 실패한다. 키는 PostgreSQL `hashtextextended(namespace + ':' + key, 0)` bigint 하나이며 namespace는 `upload-owner`·`social`·`block`·`message-user`·`studio-event`다. 여러 쪽지 사용자는 계산된 bigint 오름차순(ADR-0030), 이벤트는 client → owner(조건부) → venue 순서다. SQL은 `PgAdvisoryLocks`에만 두고 앱은 annotation 또는 기존 포트를 쓴다. 업로드 `lockOwner`는 PR 2까지 같은 위치의 programmatic 포트로 남긴다.

## Application layout

ADR-0040 separates application `service` beans, `dto` data carriers (including DAO return types), `enums`, `exception`, interface-only `port`/`repository`/`dao`, and `event`. The world-only `application.actor` engine keeps `WorldActor` as its sole public top-level type; its commands and settings live in `application.dto`. ADR-0042 removed the root `*Feature` constants allowance.


공유 기술 모듈 배치는 [ADR-0043](adr/0043-shared-layout-setting-vs-support.md)를 따른다: `shared/setting/storage`는 저장소 설정·수명주기, `shared/support/concurrency`는 advisory-lock 구현이다. `setting:*`는 kernel·다른 setting에, `support:*`는 kernel·setting에만 의존한다. BC infra와 조립 루트만 이 기술 모듈을 사용한다.

## API layout

`api` is the only module a BC exposes to the outside: REST, WS, integration-event inbound and
internal-call interfaces. Outbound adapters remain in infra. [ADR-0051](adr/0051-name-based-integration-events.md)
adds `:shared:support:event` for producer-owned name + JSON facts and independent consumer
`api.event` records. BC API/infra and runnable may depend on it; app/domain may not. The support
module depends only on kernel and setting/database, with no BC/protocol/realtime edge. Applications
publish through their own ports. Existing typed business events/listeners remain until separate PRs.

[ADR-0045](adr/0045-api-layout.md) places each BC's OpenAPI interfaces in `api.api`, controllers and their helpers in `api.controller`, wire types in `api.request` / `api.response`, and configuration in `api.config`. Identity keeps `api.auth` (JWT/OAuth endpoints and adapters) and `api.dev`; studio keeps `api.e2e`. World owns realtime/event/internal API adapters. These internal moves add no BC dependency edges; the composition root still accesses BC web entry points through their API modules.


### Caller and authority surface (ADR-0047)

BC API handlers use `@CurrentUserId String callerId` from `shared.support.security.annotation`; subject ids keep their own names. `UserPrincipal.getUserId()` is the identity id, never the provider subject. For identity, studio, social, notification, moderation, bulletin, playback, track, voice and world, controllers pass raw ids and enum strings; application services convert and own validation/error codes (ADR-0049). Their `-app` → `-domain` dependency is `implementation`, and `-api` cannot depend on any domain module. Springdoc ignores CurrentUserId. Admin-only controllers use class-level `@RequireAuthority(Authority.ADMIN)`; mixed controllers guard only admin methods. The aspect requires the verified token authority (ADR-0053); HTTP demotion/deletion is bounded by access expiry. `/api/admin/**` remains authenticated in the chain.

`:shared:support:security` may depend on kernel/setting and the narrow support/realtime hook edge; BC API modules plus runnable may consume it. It has no BC dependencies. Support owns stateless verification, chain, error filter and realtime handshake/login hooks; identity owns JWT issuance, account onboarding and OAuth/refresh/logout endpoints in api.auth. Runnable assembles technical cutover filters and observation/configuration. The old per-request account/authority DB SPIs and HTTP-session lifecycle are removed by JWT J2. See ADR-0053, which supersedes ADR-0047’s historical session mechanism.

ADR-0049: playback/track HTTP input conversion belongs to application services; output DTO fields carry primitive ids and enum names. Cross-context playback/track/world adapters use raw application contracts; no domain module is exported by these four apps.

World runtime (realtime PR 4): `world-infra.runtime.WorldRuntime` owns actor hosting, lifecycle and
mailbox/ticker/occupancy/outbound executor shutdown. `config.WorldProperties` retains all deployment
defaults; `metrics.MicrometerWorldMetrics` retains `loft.world.command` and its command tags.
`world-app.service.WorldFacade` accepts primitive `dto.WorldInput` requests and exposes primitive
published-copy audience/room queries and occupancy callbacks, using its own `port.WorldExecution`.
World API now owns inbound WS/event/internal-call adapters and delegates to its own app. Outbound encoding and
FIFO delivery live in world infra; the old runnable WorldRealtime production bridge is removed. Other contexts
query primitive world.api.internal.WorldAccess through their own infra. Runnable production uses world API only.

`world-infra.lifecycle.WorldDirectoryBootstrap` retains phase `DEFAULT_PHASE - 4000`, after runtime
`DEFAULT_PHASE - 4096` and before the web server. Full loading remains on the lifecycle caller while relay attempts
and retry deadlines run concurrently on studio-sync. The feed captures bootstrap-covered completion tickets,
including retries, buffers successful deltas behind the snapshot, then waits for a FIFO actor acknowledgement before
opening readiness. Exhausted covered retries or a failed full load fail startup. Full reads, retries and five-minute
reconcile remain off the actor; live retry policy and lifecycle phases are unchanged. Published audience/occupancy
beans remain in world infra and external callers use the primitive world API boundary.


## Realtime transport and runtime composition (ADR-0052)

`shared/support/realtime` owns transport and the immutable BodyCase registry.
Support/security owns JWT handshake/login hooks; identity-api owns issuance/logout and the account-deleted socket consumer. Identity-infra implements the app-owned socket-close and integration-event ports. Each BC API registers its WS routes and consumes its independent records; runnable has no realtime business adapters or BC-internals allowance. Support/realtime cannot depend on any BC. The narrow protocol exception is documented in ADR-0043. Authentication metadata contains primitive user/family IDs and token expiry, with no refresh secret at the transport boundary.

All ten `<bc>-infra` runtime dependencies are now explicit in runnable; API modules no longer reference infra in any configuration. `verifyProjectDependencyCycles` checks every configuration's project
edges together using SCC detection; only automatic self test-fixture edges are excluded.

Identity publishes `identity.account-deleted` v1 (`userId: string`, `deletedAt: long` in epoch milliseconds)
inside `AccountService.delete` through its own `IntegrationEvents` port. Infra writes the support/event outbox
with key `user:<userId>`. `identity.socket-account-deleted` is the sole deletion socket consumer in
`identity.api.event`; it is idempotent. The v1 deletion fact deliberately retains only userId/deletedAt; JWT authVersion is not added to its schema. Profile integration events are consumed by world API. `UserDeletedEvent` remains internal to identity; its ten cleanup consumers use API records while preserving their original phases. Only socket closure uses the durable deletion path. Approved timing change:
delete-driven closure waits for after-commit dispatch (normally immediate wakeup, about 250 ms poll fallback);
logout remains immediate after family revocation, and close code/message remain 4401/unauthenticated.


### Realtime PR 5: world inbound ownership

World BodyCases are registered once by `world.api.realtime.WorldGateway`; `WorldDecoder` creates primitive
`WorldInput` requests. `WorldSessionService` owns join/replacement/profile races, `WorldBlocks` owns block generations,
and `WorldNavigationService` owns preflight/admission/visit orchestration. Its two-worker/32-waiter executor lives in
world infra. Identity profiles, studio directory/admission/gathering/ban decisions and social block/friend-visit
queries pass through caller-owned world ports, world infra and the callee API internal interfaces. No new API imports
another BC app. Social presence, moderation report context, notification occupancy and studio announcement audience
adapters now live in their caller infra and use primitive `world.api.internal.WorldAccess`. The existing 500 ms lookup
bound, grace/offline mapping and room-copy semantics are retained.

`WorldMessages`, `WorldOutbound` and `WorldDelivery` are outbound adapters in world infra. Keeping protobuf encoding
there follows the binding inbound=API/outbound=infra decision and allows existing typed outbox events to remain private
to app/domain; no API→domain edge or duplicate outbound DTO graph is added. Inbound validation is in world app.
`WorldAccess` temporarily also exposes encoded-frame delivery and baseline/stage callbacks to the 14 runnable adapters
waiting for PRs 6–11; these calls delegate to an app-owned wire delivery port and preserve the existing FIFO.

Profile changes, legacy account removal, blocks and studio directory events keep their synchronous Spring after-commit
path and fallback flags. Producer API bridges convert their own typed facts into name+JSON on
`InProcessIntegrationEvents`; it invokes the same listener registry synchronously, with no outbox, transaction, retry
or executor added. World API consumers declare independent subset records with `@IntegrationEventListener` and call
only their own app. Former root world consumers are removed. The durable `identity.account-deleted` socket consumer remains
unchanged; world removal still consumes the immediate legacy `identity.user-deleted` fact. Contracts cover every new
producer/consumer name and shape. World stage alert production and other BC adapters remain scheduled for later PRs.

The directory full load remains on the lifecycle caller while relay attempts and retry deadlines run concurrently.
`StudioWorldFeed` buffers successful deltas during that load, captures the covered-delta watermark and enqueues the full
snapshot before buffered changes. Readiness waits for every covered delta and its retries, then flushes the buffered
commands and waits on a FIFO actor acknowledgement before opening; exhaustion fails startup. The acknowledgement wait is on the lifecycle caller only. Live deltas retain the existing five retry delays and five-minute
reconcile. Runtime/directory phases remain `DEFAULT_PHASE - 4096` / `DEFAULT_PHASE - 4000`.

Playback realtime (PR 6): playback API owns request/margin routes, primitive protobuf mapping; PlaybackRealtime publishing is implemented in playback infra. PlaybackRealtimeService owns baseline state reads, EMPTY fallback, margin membership and occupancy delegation; PlaybackPublications converts committed channel views while still under the channel lock. PlaybackAudience and ChannelAudience are caller-owned ports implemented by playback infra through world API WorldAccess / WorldPlaybackAccess. No playback production source imports world app/domain. Baseline and occupancy facts use world AudienceEvents → existing synchronous name/JSON delivery → playback.api.event.PlaybackWorldEvents, preserving actor versus occupancy executor placement, no outbox and no replay. WorldPlaybackAccess also enqueues stage/sign commands. Playback-push stays single-thread bounded at 4096; the world reply fence checks connection generation plus baseline epoch immediately before enqueue. Moderation infra owns the 500 ms lookup setting; WorldAudienceBeans is removed. World stage facts use best-effort delivery with social presence completion before notification.

PlaybackEncoding is an app-owned pure byte-encoding contract supplied by the API PlaybackMessages mapper. The infra PlaybackPushes publisher uses that contract, so it never imports its own API. The old EMPTY-only runnable ServerMessages helper is test-only; its production owner is PlaybackMessages. API role checks allow a realtime *Requests class only when it implements RealtimeRouteRegistrar, with positive and negative fixtures.

## Realtime PR 7: social and accepted world stage facts

Social's friend/message after-commit callers now publish name/JSON facts synchronously through social infra;
social API consumes and encodes the unchanged protobuf, and its app-owned SocialPushDelivery port is
implemented by social infra using support/realtime RealtimeOutbound. The common registry owns user-to-tab
delivery, including unjoined tabs; registered outlets retain the existing world FIFO until the later queue
extraction. No social production code calls world delivery or membership for a push.

Social presence reads remain FriendPresence (app) → WorldFriendPresence (social infra) → WorldAccess
(world api.internal) → world app. One batch, 500 ms timeout, failure-as-offline and the five-second cache
are unchanged. Social owns socialWorldLookupWait; moderation infra owns worldLookupWait after PR 10. No new world query interface is needed: PR 5 already supplied WorldAccess.

World app WorldStageFacts is the sole producer of accepted stage facts via its StageIntegrationEvents port;
world infra uses the support/event best-effort one-attempt path. Social API PerformPresenceListener calls
SocialPresenceService and must complete before notification API PerformNotificationSource invokes the existing
FriendPerformAlerts app path. Named prerequisites replace Spring @Order. Completion means the presence attempt
has finished: presence failures are logged and caught, so notification continues as on base; notification end
retains its immediate single retry and boot sweep. No stage journal, durable
event, old-epoch replay, second stage producer, or notification realtime extraction is introduced.

The only new protocol allowance is social.api.realtime → shared:protocol, for the existing social wire DTOs.
API → infra and API → other-BC app remain forbidden. Runnable assembles all infra modules; APIs never carry
runtimeOnly infra edges. All-configuration SCC checking includes the social ↔ world and notification ↔ world
partnerships and test edges.

## Realtime PR 8: studio push ownership

Studio API event consumers own studio.announcements-changed and studio.gatherings-changed. The original
announcement AFTER_COMMIT listener (including fallbackExecution) bridges synchronously to name/JSON;
the gathering producer implements StudioEventPusher on the existing after-commit synchronization path.
Neither path adds an outbox, executor, retry or new transaction. Studio API realtime mappers keep the
existing one-second deduplication, revision reset on process restart and exact protobuf bytes. The studio
infra scheduler calls app-owned flush ports and its delivery adapter calls support/realtime RealtimeOutbound.
The common registry owns all open authenticated tabs, including unjoined tabs, matching base WorldOutbound.toAll.

Directory producer facts remain studio.directory-changed, studio.directory-closed and studio.floor-added
in studio API DirectoryEvents, with unchanged JSON and synchronous delivery. World API keeps the
PR 5 consumers; world-infra StudioEventRelay is the world projection consumer and retains all reread, retry,
reconcile, full-load readiness, delta tracking and tombstone behavior. It is not a studio producer relay.

Admission already follows world app ports → world infra → studio api.internal WorldStudios,
StudioBanAccess and StudioGatherings. The existing interfaces cover door/lock/password lockVersion,
ban, ownership and gathering/privacy decisions; no additional interface or compile edge is needed.
StudioAnnouncementAudience already follows studio app → studio infra WorldAnnouncementAudience →
world api.internal WorldAccess for membership. Announcement push does not filter by that read policy.

Only studio.api.realtime gains the protocol exception. API → infra and API → another BC app remain forbidden,
and no API runtimeOnly edge is added; the all-configuration SCC gate continues to cover studio ↔ world.
After PR 10 and PR 11, runnable retains no realtime business adapters or BC-internals exception.

## Notification realtime (PR 9)

NotificationPusher is implemented by notification infra NotificationChangePushes, which publishes the
full existing item snapshot and unread count synchronously as notification.view-changed. The sole
notification.view-push consumer lives in notification.api.event; notification.api.realtime maps the same
protobuf bytes and calls its app NotificationPushDelivery port. Notification infra implements that port
through RealtimeOutbound, preserving every authenticated recipient tab, existing FIFO and seq=0.
NotificationChanges still reads and enqueues under its recipient delivery lock after notification commit.
PR 13 moved the eleven DB-backed business writers to durable delivery transactions. Stage presence
prerequisites, reverse-order repair and boot sweep keep their best-effort transport.

Notification queries use app ports: StudioOccupancy → notification infra WorldStudioOccupancy → world
api.internal.WorldAccess (unchanged membership copy/grace), and NotificationFriends → notification
infra SocialNotificationFriends → social api.internal.NotificationSocial → existing FriendQueries.
The notification → world and notification → social relations remain explicit; all-configuration SCC
verification includes these edges. PR 13 removed the remaining social-app dependency: named fact
consumers have independent notification-api records and call only their own app. No other notification push/query
adapter remains in runnable, world or social. PR 10 moved the moderation 500 ms setting to
moderation infra and removed WorldAudienceBeans. PR 11 moved VoiceAccountRemoval into voice.
Runnable production uses no BC app/domain/infra internals, including realtime packages.

## Voice account removal ownership (realtime PR 11)

Voice API `event.VoiceAccountRemoval` consumes the existing synchronous name/JSON
`identity.user-deleted` fact using its own `User(String userId)` record. The identity
`ProfileEvents.deleted` order-0 AFTER_COMMIT bridge remains the producer; voice
explicitly declares `after = "world.user-deleted"` in the registry. The same callback/thread
hands off world removal, then voice removal, before default-order session revocation.
Voice app still delegates to unchanged asynchronous LiveKit infrastructure. There is no
voice → identity compile edge, new transaction, durable consumer, retry or outbox change.
All-configuration SCC verification remains enabled; API → another BC app stays forbidden.

Runnable has no remaining realtime business adapter or allowlist. The plain
`COMPOSITION_ROOT_USES_NO_BC_INTERNALS` rule covers every production composition-root package.
Restored world, identity, social, playback, studio, notification, moderation and voice adapters
are negative fixtures; the former positive allowance is removed. Runtime-only infra assembly
and existing test/composition dependencies remain unchanged. Transport/protocol regression
fixtures stay in tests. Deletion-only per-consumer Spring completion isolation keeps voice
running after a failed world handoff, with unchanged ordinary in-transaction propagation.

Realtime moderation PR 10: ReportContexts in moderation app composes the target nickname/time snapshot
before querying its ReportLocations port, then records both coordinates only for the same floor and room.
Moderation infra WorldReportContextSource implements that port through world.api.internal.WorldAccess:
one Locate batch for both users, a 500 ms wait on the caller thread, timeout/exceptional completion/interruption
omit location, and interruption restores the flag. Synchronous Locate submission failures still propagate as on base.
ReportContextBeans owns the unchanged worldLookupWait bean (no base property key); no event is introduced.
The existing moderation → world edge is retained; world → moderation is not added. All-configuration SCC
verification includes both contexts and their production/runtime/test edges, with API → infra still forbidden.

### Realtime PR 12 — legacy user deletion

All ten former infrastructure deletion listeners now enter through their own `api.event` name/JSON records and call their own application cleanup use cases. One BEFORE_COMMIT `identity.user-deleting` consumer returns the studio owner allocation inside the deleting transaction, with no fallback and with original exceptions propagating to rollback. Nine AFTER_COMMIT consumers (bulletin on `identity.user-deleted-before-sessions`, eight on `identity.user-deleted-cleanup`) keep independent completion failure isolation, existing catches/log categories, and original application transaction boundaries; studio regulars and bans still share one REQUIRES_NEW transaction. No durable cleanup, asynchronous dispatch, receipt or retry is added; the existing bounded social message lock retry remains unchanged.

The existing order-0 `identity.user-deleted` bridge still hands off world then voice. The packaged production order is explicit: bulletin bridge MAX-2 → session revocation MAX-1 → cleanup bridge MAX. The cleanup chain is notification → social blocks → social messages → social friendship → studio application → studio event owner → studio member (regulars then bans) → track (uploads then library). Registry prerequisites preserve this baseline component-scan order even with reverse registration. All deletion bridges retain fallbackExecution=false.

Studio, social, notification, bulletin and track infrastructure now use identity API `internal.MemberDirectory` for their existing identity reads; production identity-app Gradle edges are removed and forbidden. The API delegates unchanged batched reads, existence queries, exact/onboarded lookup, nickname normalization and avatar resolution. Social/studio connector tests retain testImplementation(identity-app/domain) solely to exercise existing fixtures and assertions. Other cross-context application adapters remain owned by their separate migrations.

## Notification durable business facts (realtime PR 13)

Social and studio own their app `IntegrationEvents` ports and MANDATORY infra outbox adapters.
Notification API `BusinessNotificationEvents` owns eleven subset records and stable named consumers in
`notification.business`; `BusinessNotifications` calls its own writers in the delivery transaction.
Cross-name group FIFO covers send/read by conversation; redaction markers handle takedowns that arrive before sends, all friendship transitions on the existing
global-social order, and studio results by owner. Receipts prevent message-count duplication; permanent
notification deletion fences and shared NOTIFICATION_USER locks prevent late inbox/preview resurrection.
Publication timestamps preserve inbox chronology despite delivery lag. Stage events remain best effort;
persisted friendship-generation tags protect renewed-stage alerts against delayed friendship-end facts.
Stage creation and ending share notification-user fences; an absent current friendship ends all live
pair alerts, including alerts created against the old MVCC relationship during uncommitted unfriend.
Explicit notification-ID reads share the recipient fence and persist PostgreSQL transaction snapshots.
Outbox producer xid8/snapshot metadata lets notification distinguish publication before a read from
commit before that read; pg_visible_in_snapshot alone decides whether a delayed send merges into the
read row or starts an unread one. Logical conversation reads retain their original source snapshot.

The exact catalog, additive V39/V40/V41/V42/V43 migrations, cutover quiescence and mandatory backlog drain before
rollback are in [ADR-0051](adr/0051-name-based-integration-events.md). Notification-infra → social-app is
forbidden by Gradle across all configurations and by ArchUnit; studio-app remains a read-query dependency.
No protobuf, HTTP response or frontend schema changes are involved.

## Final realtime boundary (PR 14)

PRs 1–14 are complete. Runnable production contains composition/configuration and global
error handling only, with no realtime BC-internals allowance. BC APIs own inbound WS routes,
consumer records and primitive internal interfaces; infra owns outbound delivery and runtime.
ProfileEvents, BlockEvents, DirectoryEvents, AnnouncementEvents and AudienceEvents are active
synchronous fact bridges, preserving their original phases, fallback and executor placement.
Their class renames change no event names, consumer IDs or wire schema. Identity deletion
completion isolation and original failure propagation remain explicit in support/event.
Stage facts stay best-effort with social presence completion before notification; DB-backed
notification business facts stay durable in notification.business. Full-app unit composition
checks enforce one required bean per runtime boundary; strict ArchUnit and all-configuration
SCC checks remain. Test-only typed adapters and infra edges retain base regression assertions.
