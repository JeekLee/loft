# Naming

코드·문서·프로토콜에서 쓰는 이름. 용어는 설계 문서(`docs/superpowers/specs/2026-11-04-loft-design.md`) 표기를 그대로 따른다.
설계 문서에 없는 코드 이름(작업실 종류 값, BC 에러 접두어 등)은 초안이다. 처음 코드에 쓰는 PR 에서 확정하고 이 문서를 고친다.

## Injected dependency names

Spring stereotype beans (including `@Configuration`) and repository-owned `@Bean` products
with Lombok constructors name constructor-injected final instance fields after their declared type (ADR-0046):
`AccountService accountService`, `UserRepository userRepository`, `MeterRegistry meterRegistry`,
`Executor executor`. Use `java.beans.Introspector.decapitalize(simpleTypeName)`; two leading
capitals stay intact (`URLParser URLParser`). Only fields without an initializer are in scope.
Fields with an initializer are internal state and retain meaningful role names (`slots`, `sends`,
`windows`, `mailbox`), even when their type is also used by an injected dependency.

- `List<X>`, `Set<X>`, `Collection<X>`: decapitalize `X` and append `s`, or `List` when that name
  already ends in `s` (`List<StoredObjectReferences> storedObjectReferencesList`).
- `ObjectProvider<X>`: decapitalize `X` and append `Provider` (`ObjectProvider<Clock> clockProvider`).
- Other parameterized types use their raw type's simple name. `Optional` fields are forbidden (ADR-0044).
- When several fields have the same raw type and canonical name, use the explicit qualifier/bean
  name or a descriptive prefix followed by the type name (`Clock studioEventClock`,
  `ExecutorService mailboxExecutorService`). Different provider element types have distinct names.
- Non-bean values may retain meaningful names: `@Value` fields, primitives/boxed primitives,
  `String`, `Duration`, and `Path`. A single `Clock` is a dependency and is named `clock`.

Do not preserve role aliases merely because a dependency is a JDK or infrastructure type.
Local variables and method parameters retain their names; hand-written constructor parameters
that mirror renamed fields follow the fields. Before renaming, inspect candidate beans and retain
selection with `@Qualifier` wherever Spring parameter-name fallback is involved; `lombok.config`
copies it to constructor parameters. Keep the named structural exceptions in
[ARCHITECTURE_EXCEPTIONS](ARCHITECTURE_EXCEPTIONS.md). `INJECTED_FIELDS_NAME_THEIR_TYPES`
enforces the convention without a field-name allow-list.

## 도메인 용어

| 한국어(설계 문서) | 코드 이름 | 뜻 |
|---|---|---|
| 건물, 월드 | `World`, `worldId` | 공용 공간 하나. 채널을 추가해도 상태는 `worldId` 로 구분한다 |
| 층 | `Floor` | 1층(메인홀 + 공개 작업실 2개), 2층부터 분양 층(작업실 4개 + 복도) |
| 메인홀 | `MainHall` | 1층 공용 공간. 입장 시작 위치 |
| 작업실 | `Studio`, `studioId` | 컨트롤룸 + 녹음 부스 |
| 공개 작업실 | `PUBLIC` (작업실 종류) | 1층, 서비스 관리자가 관리 |
| 분양 작업실 | `ALLOCATED` (작업실 종류) | 2층 이상, 분양받은 사용자가 주인 |
| 분양 | allocation (`StudioAllocated`) | 신청 → 승인으로 작업실을 배정받는 것 |
| 게시판 | bulletin board (`bulletin` BC) | 1층 홀의 공지·작업실 목록·신청 창 |
| 공지 | `Notice`, `NoticeReader` (`bulletin`) | 게시판 공지와 사용자별 마지막 확인 시각. 분양 결과는 notification BC 소유 |
| 작업실 공지 | `StudioAnnouncement`, `studio_announcement`, REST `/announcements`, 웹 `studio-announcement` | 작업실 방문자용 공지. 분양 결과 알림 및 게시판 `Notice`와 별개. 항상 제공한다 |
| 작업실 컴퓨터 | studio computer | 작업실 안 주인 관리 / 읽기 전용 작업실 정보 창 |
| 쪽지 | `Message` (`social` BC), `MessageItem` | 한 사람이 다른 한 사람에게 보내는 일반 텍스트(1–500자). HTML·자동 링크 없음 |
| 대화 | `Conversation`, `ConversationSummary` (`social`) | 순서 없는 두 사람 쌍마다 하나. 첫 쪽지에 생긴다(`initiator`) |
| 쪽지함 | messages window (웹), REST `/api/me/conversations` | 내 대화 목록 + 대화. 화면 이름 "쪽지함" |
| 읽음 위치 | `last_read_message_id`, `counterpartReadUpTo` | social의 참가자별 읽은 마지막 쪽지. 뒤로 가지 않으며 알림함 읽음·게시판 확인과 별개다. 상대 쪽 "읽음" |
| 친구 신청 받기 | `social_settings.accepts_requests` (boolean, `social`) | 친구 신청 수신 여부. 쪽지 받기 설정과 별개 |
| 쪽지 받기 | `ReceiveSetting` (`social`; `EVERYONE`/`FRIENDS`/`NOBODY`, 모두/친구만/받지 않기) | 누가 나에게 새 쪽지를 보낼 수 있는지. 행 없음 = 모두 |
| 보내기 규칙 | `MessagePolicy` (`social`) | 서버가 보낼 때마다 거는 검사(MSG-001…008 순서) |
| 탈퇴한 사용자 대화 | tombstone (`counterpart_deleted`, `Counterpart.deleted`) | 상대가 탈퇴한 뒤 남는 빈 대화. 쪽지는 지워진다 |
| 문 사진 | `DoorPhoto`, `DoorPhotoStore`, `StudioDoorService` | 원본을 보내지 않는 96×96 PNG, 객체 키·버전. 기존 20×20 사진은 그대로 제공 |
| 명판 색 | `DoorPlateColor` | 8색 enum, null은 칸 번호 기본색 |
| 한 줄 소개 | `DoorIntro`, `doorIntro` | 공개 문/게시판용 0–80 코드 포인트, NFC·한 줄 |
| 작업실 소개 | `StudioIntro` | 신청 심사용 0–200 코드 포인트, 여러 줄. `DoorIntro`와 별개 |
| 단골 | `StudioRegulars`, `StudioRegularsService`, `viewerIsRegular` | 주인만 관리하는 최대 50명, 잠금 비밀번호 면제 |
| 내보내기 | `KickFromStudio`, `KickResult`, `StudioExitReason.KICKED` | 주인이 방 안의 다른 사람을 문 앞으로 이동, 성공은 직접 응답 |
| 입장 금지 | ban (`StudioBanService`, `StudioBanRepository`, `studio_ban`) | 별도 `StudioBan` 도메인 타입은 없음. 0/10/30/60분 중 양수만 저장, 관리자는 금지 면제 |
| 큐 권한 | `QueuePolicy`, `queuePolicy` / wire `queue_policy` | 누구나 `ANYONE` / 주인과 단골만 `OWNER_AND_REGULARS`, playback 소유 |
| 신고 대상 | `ReportSubject`, `ReportStudioId`, `ReportSubjectView`, `ReportedMessage` | `MEMBER`, `DOOR_PHOTO` 또는 `MESSAGE`(M22); 사진 대상 주인·버전은 서버가 정함, 쪽지 대상은 social BC가 넘긴 스냅샷(쪽지 id·대화 id·본문·보낸 시각) |
| 쪽지 신고 | `MessageReports`(social-app 포트), `MessageReportService`, `ModerationMessageReports`, wire `ReportMessageRequest`/`MessageReportFiled`, 관리자 `AdminReportMessage` | 받은 쪽지를 신고. 보낸 사람이 신고 대상. 관리자 화면 글자 "쪽지 신고" |
| 비어있음 | `EMPTY` (칸 상태) | 게시판·엘리베이터의 미분양 칸 UI 표시. 배정 규칙의 “빈 칸”은 설명 문구 |
| 신청 | `StudioApplication` | 분양 신청 애그리거트 |
| 회수 / 반납 | revoke (`StudioRevoked`) / return (`StudioReturned`) | 관리자가 거둬감 / 주인이 스스로 돌려줌 |
| 내 작업실로 이동 | `VisitOwnStudio`, `visitOwnStudio` | 서버가 호출자의 현재 분양 작업실을 찾아 바로 입장. 클라이언트는 대상 ID를 보내지 않음 |
| 주인 | `owner` | 분양 작업실의 고정 관리자. `Studio` 의 단일 필드 |
| 잠금 | lock | 주인이 비밀번호로 작업실 출입을 막는 것 |
| 컨트롤룸 / 녹음 부스 | control room / `booth` | 작업실 안 두 구역 |
| 가방 곡 | `LibraryTrack` (`track`) | 사용자 보관함에서 TrackId로 곡을 가리키며 폴더 소속을 담는 항목 (HTTP/OpenAPI 이름 LibraryItem 유지) |
| 가방 폴더 | `LibraryFolder` | 사용자별 최대 200개, 깊이 10의 트리 |
| 소속 | membership (`library_membership`, `folderAddedAt`) | 곡과 폴더의 다대다 관계와 추가 시각 |
| 큐 | `Queue`, 큐 항목 `QueueItem` | 작업실마다 하나, FIFO |
| 재생 타임라인 | playback timeline, `playbackId` | 현재 곡과 시작한 서버 시각. 재생마다 새 `playbackId` |
| 고정 딜레이 | `D` (delay) | 청중이 서버 기준 시각보다 늦게 재생하는 값 |
| perform | `perform` | 곡을 넣은 본인이 부스에서 곡에 맞춰 부르는 것 |
| 공연자 / 청중 | performer / audience | perform 중 부스 안 사람 / 작업실 안 나머지 |
| 토크백 | talkback | 청중이 누르고 있는 동안만 공연자에게 가는 음성 |
| 업로드 곡 | `UploadTrack`, upload file | 사용자가 올린 mp3. 제목과 커버를 수정할 수 있다 |
| 서비스 관리자 | admin (`ADMIN` 역할) | DB 사용자 역할로 부여 |
| 듣기 집합, 들리는 사람 | audible set (`VoiceAudibleSet`, 액터 `AudibleSet`) | 지금 서로 들을 수 있는 사람 목록. 대칭(내가 듣는 사람 = 나를 들을 수 있는 사람), 서버 `world` 가 계산(ADR-0014) |
| 듣기 쌍 | `HearingPair`, 규칙 `HearingRule`, 반경 `HearingRange` | 순서 없는 두 사람의 연결. 들어옴 5타일 / 나감 6타일 |
| 음성 방 | `VoiceRoom` (`loft-<worldId>`) | 건물 하나 = LiveKit 방 하나. 참가자 identity = `UserId` |
| 발행자 쪽 구독 권한, 허용 목록 | subscription permissions, allow list | 발화자 브라우저가 SFU 에 거는 "내 소리를 들어도 되는 사람" = 듣기 집합 |
| 개인 음소거 | mute (클라이언트만, `localStorage`) | 이 브라우저에서 한 사람의 소리를 끄는 것. 서버에 저장하지 않음. social의 거리두기 범위지만 서버 모델·표는 없음 |
| 차단 | `Block` (`social`) | 서버 저장, 양방향: 음성·말풍선·이모지가 오가지 않음. 아바타는 보임 |
| 신고 | `Report` (`moderation`), 사유 `ReportReason`(`HARASSMENT`·`SEXUAL`·`SPAM`·`OTHER`), 맥락 `ReportContext` | 기록만 하고 처리는 수동 |

도메인 이벤트 이름은 과거형 `<대상><동사 과거형>`: `StudioApplicationSubmitted`, `StudioApplicationApproved`, `StudioApplicationRejected`, `StudioAllocated`, `StudioRevoked`, `StudioReturned`, `FloorAdded`.

## 코드 규칙

**백엔드**
- Java 패키지 루트 `com.jeeklee.loft`, Gradle group `com.jeeklee.loft`.
- 모듈(ADR-0011): BC 마다 `:<bc>:<bc>-domain`, `-app`, `-infra`, `-api`. 그 밖에 `:shared:kernel`, `:shared:setting:database`(JPA·Flyway·마이그레이션), `:shared:protocol`(생성 코드), `:shared:setting:storage`(객체 저장소 인프라, jar `loft-storage`), `:runnable:server`(Boot 앱). 폴더는 `contexts/<bc>/`, `shared/`, `runnable/`. jar 이름은 `loft-<모듈 이름>`(예: `loft-identity-app`, `loft-kernel`, `loft-server`).
- 도메인 모델 패키지: `<bc>.domain.model.<aggregate>`(애그리거트 루트, 자기 id, 그 애그리거트만 쓰는 값·enum), `<bc>.domain.model.common`(다른 BC 를 가리키는 id, 같은 BC 의 애그리거트 둘 이상이 쓰는 값), `<bc>.domain.support`(도메인 개념이 아닌 도우미). 애그리거트끼리는 id 로만 가리키고, 애그리거트가 하나뿐인 BC 도 같은 모양을 쓴다. UUID id 의 정식 표기 검사는 `com.jeeklee.loft.shared.id.Uuids`.
- 앱 포트 패키지: `<bc>.application.repository`(애그리거트 영속, 애그리거트당 하나), `<bc>.application.dao`(읽기 전용 조회, `application.dto`의 앱 DTO 반환), `<bc>.application.port`(외부 호출).
- Infra 패키지(ADR-0037): `config`, `entity`, `mapper`, `repository`, `repository.jpa`(custom fragment는 `.custom`/`.custom.impl`), `dao`, `external.<target>`, `listener`, `scheduler`, `exception`. Spring 설정·properties는 `config`, 엔티티·키는 `entity`, 매퍼는 `mapper`, Spring Data는 `repository.jpa`, 포트 구현은 `repository`/`dao`에 둔다. 다른 BC와 외부 시스템 어댑터는 모두 `external.<target>`(예: `external.identity`, `external.storage`). Spring 이벤트 소비자는 기존 이름 그대로 `listener`, 주기 작업·스위퍼·스케줄링 어댑터는 `scheduler`다. `config.<Bc>JpaConfig`는 자기 `entity`와 `repository.jpa`만 각각 스캔한다. ArchUnit `INFRASTRUCTURE_LAYOUT`와 `JPA_CONFIG_PER_BC`가 강제한다.
- API 패키지(ADR-0045): `<bc>.api.api`는 OpenAPI `*Api` 인터페이스, `controller`는 `*Controller`와 전용 helper, `request`는 요청·form·`*Requests`, `response`는 응답·view·`*Responses`, `config`는 API 설정·properties다. 기존 identity `security`·`session`·`dev`, studio `e2e`만 feature 예외이며 중첩 타입은 owner와 함께 둔다. `API_LAYOUT`가 강제한다.
- 클래스 이름: Spring Data `JpaXxxRepository`, 포트 구현 `XxxRepositoryImpl`·`XxxDaoImpl`, 매퍼 `XxxEntityMapper`, JPA 엔티티 `XxxJpaEntity`, BC 의 JPA 설정 `XxxJpaConfig`(예: `IdentityJpaConfig`), Swagger 인터페이스 `XxxApi` ← `XxxController`(예: `MeApi` ← `MeController`), BC 의 OpenAPI 설정 `XxxApiGroupConfig`.
- 도메인 모델은 불변 record. 상태 변경 메서드는 동사 이름에 새 인스턴스를 돌려준다(`User.recordLogin`, `promoteToAdmin`, `changeNickname`). `set*` 이름은 쓰지 않는다. record 에 `@CheckReturnValue`(`com.jeeklee.loft.shared.annotation`).
- BC 패키지: `com.jeeklee.loft.<bc>.(domain|application|api|infrastructure)..`. BC 이름은 `docs/CONTEXT_MAP.md`의 11개 모듈 BC와 `admin`만 쓴다. 공통 코드는 `com.jeeklee.loft.shared..`(`shared:kernel`; `com.jeeklee.loft.shared.setting.storage..`는 `shared:setting:storage`에만 두고 `<bc>-infra`와 `runnable:server`만 참조). BC 가 아닌 최상위 패키지는 `com.jeeklee.loft.api..`(조립 루트: 부팅, 설정, 전역 예외 처리, 실시간 어댑터)와 `com.jeeklee.loft.protocol..`(Protobuf 생성 코드) 둘뿐이고, BC 슬라이스 규칙 밖에 있다(`docs/CONTEXT_MAP.md` "BC 가 아닌 최상위 패키지"). 그 밖의 최상위 패키지는 만들지 않는다.
- ID 값 객체: `<애그리거트>Id`(`StudioId`, `UserId` …). JSON 에서는 문자열.
- 에러 코드: `<BC 3글자>-<3자리>`, 공통은 `COM-`(예: `COM-400`, `COM-500`). BC 접두어는 BC 이름을 대표하는 대문자 3글자다. 첫 세 글자와 다를 수 있다(예: `playback` → `PLB`). 다른 접두어와 겹치지 않고 읽어서 BC를 알 수 있어야 한다. **고정 wire 코드 예외(ADR-0033): social은 기존 MSG- 전체와 MOD-001–003을 소유한다. 웹이 코드 리터럴로 분기하므로 값·HTTP 상태·메시지를 바꾸지 않는다.** `SocialErrorCode`(SOC-), `MessageErrorCode`(MSG-), `BlockErrorCode`(MOD-001/002/003)를 합치지 않는다. MOD-002는 신고용 `ModerationErrorCode`에도 같은 값으로 남으며 MOD-001/003 번호는 그 enum에서 재사용하지 않는다. BC 접두어(`STU`·`COM`·`IDN`·`WLD`·`MOD`·`VOC`·`PLY`·`BLT`·`LIB`·`SOC`·`MSG`·`GTH` 외에는 초안. `VOC` 는 M3 가 확정했지만 아직 쓰는 코드가 없다 — 음성 토큰의 실패는 공통 코드 `COM-401`/`403`/`404`/`429` 로 충분했다):

  | BC | 접두어 |
  |---|---|
  | (공통) | `COM` |
  | `identity` | `IDN` |
  | `world` | `WLD` |
  | `studio` | `STU` |
  | `playback` | `PLY` (M5 가 확정, 초안 `PLB` 대신) |
  | `voice` | `VOC` |
  | `moderation` | `MOD` (신고: MOD-002·004–009) |
  | `admin` | `ADM` |
  | `bulletin` | `BLT` |
  | `social` | `SOC`, 고정 예외 `MSG`·`MOD-001–003` |
  | `track` | `LIB`, 고정 예외 `UPL` (UploadTrack, ADR-0035·0036) |
  | `gathering` | `GTH` |

- 에러 코드 목록(코드에 있는 것만. 새 코드는 BC 의 `XxxErrorCode` enum 과 이 표를 같은 PR 에서 고친다):

  | 코드 | HTTP | 뜻 | 쓰는 곳 |
  |---|---|---|---|
  | `COM-400` | 400 | 요청 형식 오류(본문 누락, 빈 값 검증 실패, 형식이 틀린 경로·쿼리 값 등) | `PUT /api/me/nickname` 에 `name` 없음, UUID 가 아닌 `userId`, `GET /api/admin/reports` 의 `limit` 이 1–100 밖, 깨진 WebSocket 프레임 응답 |
  | `COM-401` | 401 | 로그인 필요 | 익명 `/api/**`·`/ws`(리다이렉트 아님), 탈퇴한 사용자의 남은 세션, 익명의 메서드 보안 거부, 운영의 익명 `/v3/api-docs`·`POST /api/dev/login` |
  | `COM-403` | 403 | 권한 없음 | CSRF 토큰 누락·불일치, 로그인한 사용자의 권한 부족 |
  | `COM-404` | 404 | 없는 경로·자원 | 로그인한 사용자의 운영 `/v3/api-docs`·`POST /api/dev/login`, 음성 플래그(ADR-0042)가 꺼졌을 때 `/api/voice/token`·`/api/me/blocks/**`·`/api/reports`·`/api/admin/reports` |
  | `COM-409` | 409 | 현재 상태와 충돌. **재시도하면 풀릴 수 있는 동시성 충돌**에 쓴다 | 같은 사용자의 동시 저장(낙관적 잠금 `@Version`), 닉네임 태그 배정이 재시도 뒤에도 충돌. 로그인 중이면 `/login?error=server_error`(KI-007) |
  | `COM-413` | 413 | 요청 본문이 서버의 multipart 한도(파일 21MB, 요청 24MB)를 넘음. 업로드 본문 하나가 20MB 를 넘는 것은 `UPL-002` | `POST /api/uploads`, `PUT /api/uploads/{id}/cover` |
  | `COM-429` | 429 | 속도 제한(사용자 단위 슬라이딩 윈도, 판정 R11). 429 의 유일한 공통 코드(작업실 비밀번호 시도 초과는 studio 의 `STU-004`, `Retry-After` 없음). `Retry-After` 헤더(초, 올림)를 함께 보낸다. 어노테이션 `@RateLimited(key, permits, windowSeconds)`, 같은 `key` 는 한 예산을 나눠 쓴다 | `PUT /api/me/nickname` 5/분, `PUT /api/me/avatar` 20/분, `PUT`·`DELETE /api/me/blocks/{userId}` 합쳐 20/분, `POST /api/reports` 5/10분, `POST /api/voice/token` 10/분 |
  | `COM-500` | 500 | 예상하지 못한 서버 오류(내부 메시지 노출 없음) | 전역 |
  | `IDN-001` | 400 | 닉네임 형식 오류(길이 2–12, 허용 문자) | `PUT /api/me/nickname`, `POST /api/dev/login` |
  | `IDN-002` | 400 | 예약어 닉네임(`admin`, `관리자` 등, 대소문자·공백 무시) | 같음 |
  | `IDN-003` | 409 | 그 이름의 태그 10,000개가 모두 쓰임 | `PUT /api/me/nickname` |
  | `IDN-004` | 403 | 온보딩(닉네임 + 아바타) 전이라 허용 목록 밖의 `/api/**`·`/ws` 를 못 씀 | `OnboardingGuardFilter`, WebSocket 핸드셰이크 |
  | `IDN-005` | 404 | 사용자 없음 | `AccountService.get`(세션은 있는데 계정이 지워진 경우는 가드가 먼저 401) |
  | `IDN-006` | 400 | 아바타 외형 id 가 매니페스트(`avatar-manifest.json`)의 그 축 옵션에 없음 | `PUT /api/me/avatar` |
  | `MOD-001` | 400 | 자기 자신을 차단·해제하려 함 | social `BlockErrorCode` — `PUT`·`DELETE /api/me/blocks/{userId}` |
  | `MOD-002` | 404 | 대상 사용자 없음(없는 id 또는 탈퇴) | 차단은 social `BlockErrorCode`, 신고는 moderation `ModerationErrorCode` — `PUT /api/me/blocks/{userId}`, `POST /api/reports`, 쪽지 신고 중 보낸 사람이 탈퇴(경쟁). `DELETE /api/me/blocks/{userId}` 는 없는 대상에도 204(멱등, 404 없음) |
  | `MOD-003` | 409 | 이미 200명을 차단 중(같은 사람을 다시 차단하는 것은 성공) | social `BlockErrorCode` — `PUT /api/me/blocks/{userId}` |
  | `MOD-004` | 400 | 자기 자신을 신고 | moderation `ModerationErrorCode` — `POST /api/reports` |
  | `MOD-005` | 400 | 사유가 `OTHER` 인데 설명이 없음(공백만 포함) | moderation `ModerationErrorCode` — `POST /api/reports`, `POST /api/me/messages/{id}/report` |
  | `MOD-006` | 400 | 신고 설명이 500자(코드 포인트)를 넘음 | moderation `ModerationErrorCode` — `POST /api/reports`, `POST /api/me/messages/{id}/report` |
  | `MOD-007` | 400 | 이전 페이지가 준 것이 아닌 커서 | moderation `ModerationErrorCode` — `GET /api/admin/reports` |
  | `MOD-008` | 404 | 신고할 현재 문 사진 없음(공개·종료 작업실 포함) | moderation `ModerationErrorCode` — `POST /api/reports` 문 사진 대상 |
  | `MOD-009` | 400 | 신고 대상 형식 오류·사람/사진 대상 혼합 | moderation `ModerationErrorCode` — `POST /api/reports` |
  | `WLD-001` | 409 | 건물 정원(50명, 유예 중인 사람 포함)이 찼다 | `JoinWorld` (소켓은 열린 채 입장 안 됨, R9) |
  | `WLD-002` | 400 | 월드에 입장하지 않았거나 이 연결이 그 사용자의 현재 연결이 아니다 | 입장 전·교체된 탭의 월드 명령 |
  | `WLD-003` | 400 | 말풍선이 공백 제거 후 1–80 코드 포인트가 아니다 | `SendChat` |
  | `WLD-004` | 400 | 속도 제한(말풍선 초당 2회, 이모지 초당 3회, 앉기·일어서기 합쳐 초당 2회, 엘리베이터 초당 1회, 1초 슬라이딩 윈도; 실시간 어댑터가 소켓마다 `RequestSnapshot`·`ListFloors` 초당 2회, `JoinWorld` 초당 1회, 그리고 모든 프레임 합쳐 초당 60개·한 번에 30개(토큰 버킷 `loft.realtime.inbound-*`, R34)). 명령·프레임은 버린다. 프레임 예산을 넘으면 `WLD-004` 는 초당 한 번만 간다 | `SendChat`, `SendEmote`, `Sit`, `Stand`, `UseElevator`, `RequestSnapshot`, `ListFloors`, `JoinWorld`, 모든 프레임 |
  | `WLD-005` | 400 | 알 수 없는 이모지(`EMOTE_KIND_UNSPECIFIED`) | `SendEmote`(실시간 어댑터가 판정) |
  | `WLD-006` | 404 | 없는 층 | `UseElevator` |
  | `WLD-007` | 400 | 이미 그 층에 있다 | `UseElevator` |
  | `WLD-008` | 400 | 발이 엘리베이터 영역(또는 1타일 이내)에 없다 | `UseElevator` |
  | `WLD-009` | 404 | 그 층에 없는 좌석 | `Sit` |
  | `WLD-010` | 400 | 좌석이 1.5타일보다 멀다 | `Sit` |
  | `WLD-011` | 409 | 다른 사람이 앉아 있는 좌석 | `Sit` |
  | `STU-001` | 409 | 작업실 정원(8명, 유예 중인 사람 포함)이 찼다 | `EnterStudio`(월드 액터 `StudioEntryError`, 소켓은 열린 채 층에 남음) |
  | `STU-002` | 403 | 잠긴 작업실, 비밀번호 필요(주인이 아니고 비밀번호가 없거나, 확인한 뒤 잠금이 바뀌었다) | `EnterStudio` |
  | `STU-003` | 403 | 작업실 비밀번호가 틀렸다 | `EnterStudio` |
  | `STU-004` | 429 | 비밀번호 시도 초과(작업실·사용자당 10분에 5번 실패, 메모리 카운터) | `StudioAccessService.checkPassword` 의 `RateLimited` 결과(들어가기 응답은 M4 S4·S5) |
  | `STU-005` | 404 | 없는 작업실이거나 빈 칸 | `EnterStudio` |
  | `STU-006` | 400 | 문(또는 나가는 문) 닿는 거리(문 사각형에서 1.5타일) 밖이거나 다른 층의 문 | `EnterStudio`, `LeaveStudio` |
  | `STU-007` | 400 | 작업실 안에 있지 않다(나가기) / 이미 작업실 안(들어가기) | `EnterStudio`, `LeaveStudio` |
  | `STU-008` | 409 | 이미 분양 중인 작업실이 있거나 대기 중인 신청이 있다 | `StudioApplicationService.submit`(부분 유니크 인덱스가 최종 방어) |
  | `STU-009` | 400 | 작업실 이름이 앞뒤 공백 제거 후 1–20 코드 포인트가 아니거나 개행·제어 문자가 있다 | 신청, 이름 바꾸기 |
  | `STU-010` | 400 | 작업실 소개가 0–200 코드 포인트가 아니다 | 신청 |
  | `STU-011` | 400 | 잠금 비밀번호가 4–32 코드 포인트가 아니다 | 잠그기·비밀번호 바꾸기 |
  | `STU-012` | 403 | 작업실 주인이 아니다 / 내 작업실이 없다 | 반납, 이름 바꾸기, 잠그기, 잠금 풀기 |
  | `STU-013` | 409 | 상태가 맞지 않다(대기 중이 아닌 신청 승인·반려, 분양 중이 아닌 작업실·공개 작업실 회수) | 승인, 반려, 회수 |
  | `STU-014` | 400 | 사유가 앞뒤 공백 제거 후 1–200 코드 포인트가 아니다 | 반려, 회수 |
  | `STU-015` | 400 | 한 줄 소개가 정규화 후 80 코드 포인트 초과 | `PUT /api/me/studio/door-intro` |
  | `STU-016` | 400 | 96×96 불투명 RGB/RGBA PNG가 아님 | `PUT /api/me/studio/door-photo` |
  | `STU-017` | 400 | 처리된 PNG 본문이 64 KiB 초과 | 같음(본문을 한도 + 1바이트까지만 읽음) |
  | `STU-018` | 404 | 현재 문 사진 없음·버전 불일치 | `GET /api/studios/{id}/door-photo?v=` |
  | `STU-020` | 409 | 단골 50명 한도 | 단골 추가 |
  | `STU-021` | 400 | 주인이 자신을 단골로 추가 | 단골 추가 |
  | `STU-022` | 404 | 정확히 일치하는 이름#태그 또는 사용자 id 없음 | 단골 추가 |
  | `STU-023` | 400 | nickname/userId 중 정확히 하나가 아니거나 잘못된 값 | 단골 추가 |
  | `STU-024` | 403 | 유효한 입장 금지(관리자 제외) | `EnterStudio`, `retry_after_minutes` 올림 |
  | `STU-025` | 403 | 내보내기 권한·대상 거절 또는 금지 저장 실패 | `KickFromStudio`, 실패 시 이동하지 않음 |
  | `STU-026` | 400 | 금지 시간이 0/10/30/60분이 아님 | `KickFromStudio` |
  | `STU-027` | 429 | 주인당 내보내기 10회/분 초과 | `KickFromStudio` |
  | `STU-029` | 400 | 알 수 없는 작업실 디자인 id | 디자인 변경 |
  | `STU-030` | 409 | 관리자의 디자인 변경은 PUBLIC 작업실만 가능 | 관리자 디자인 변경 |
  | `STU-031` | 429 | 작업실 디자인 변경은 10초에 한 번 | 디자인 변경 |
  | `STU-032` | 409 | 관리자 공지 쓰기는 PUBLIC만 | 공지 관리 |
  | `STU-033` | 409 | 끝나지 않은 공지 10개 제한 | 공지 관리 |
  | `STU-034` | 409 | 고정 공지 1개 제한 | 공지 관리 |
  | `STU-035` | 409 | 기간 없는 공지 1개 제한 | 공지 관리 |
  | `STU-036` | 400 | 잘못된 공지 기간 | 공지 관리 |
  | `STU-037` | 400 | 잘못된 공지 제목·내용 | 공지 관리 |
  | `STU-038` | 404 | 공지를 찾을 수 없음 | 공지 관리 |
  | `STU-039` | 409 | 공지 버전 충돌 | 공지 관리 |
  | `STU-040` | 409 | 신청자 계정이 삭제되어 승인할 수 없음(작업실을 분양하지 않고 신청도 그대로) | 승인 |
  | `PLY-001` | — | Retired: YouTube 제거(M9), 번호 재사용 금지 | — |
  | `PLY-002` | — | Retired: YouTube 제거(M9), 번호 재사용 금지 | — |
  | `PLY-003` | 400 | 곡 길이가 1초–20분 밖(SoundCloud 위젯이 잰 필수 길이를 안 보냄 포함; API 키 없음, M9 R6) | 큐에 추가 |
  | `PLY-004` | 409 | 큐가 가득 참(대기 50곡, 홀 50곡) 또는 내 대기 곡이 이미 5곡(지금 곡은 세지 않음) | 큐·홀에 추가 |
  | `PLY-005` | 403 | 그 작업실 안에 있지 않다(추가·변경·조회; 예외: 내 곡 삭제·건너뛰기, 공개 작업실의 관리자, 분양 작업실 주인의 조회·D 변경(판정 R29)). 입력 검사(`PLY-014`·`PLY-009`)보다 먼저 본다(R26) | 큐 |
  | `PLY-006` | 403 | 권한 없음(공개 작업실의 남의 곡 삭제·순서·건너뛰기, 분양 작업실 OWNER_AND_REGULARS에서 비주인·비단골의 남의 곡 삭제·건너뛰기 및 모든 순서 변경, D·큐 권한 변경 권한 없음, 홀은 관리자만) | 큐, D, 홀 |
  | `PLY-007` | 404 | 없는 큐 항목(이미 끝났거나 지워짐, 건너뛰려던 곡이 이미 바뀜, 지금 곡 옮기기) | 큐·홀 |
  | `PLY-008` | 400 | SoundCloud 곡은 perform 할 수 없음 — perform 은 업로드 mp3 만 | 큐에 곡 추가 |
  | `PLY-009` | 400 | D 가 400–1500ms(50 단위) 밖 | D 변경 |
  | `PLY-010` | 404 | 없는 채널(형식이 틀린 채널 id, 빈 칸·회수·반납된 작업실, 작업실 API 에 `hall`) | 큐 |
  | `PLY-011` | — | Retired: YouTube 제거(M9), 번호 재사용 금지 | — |
  | `PLY-012` | — | Retired: YouTube 제거(M9), 번호 재사용 금지 | — |
  | `PLY-013` | 404 | 업로드를 찾을 수 없어요(없는 업로드 또는 남의 업로드, 판정 R26) | 큐·홀에 업로드 추가 |
  | `PLY-014` | 400 | 이 링크는 추가할 수 없어요(잘못된 SoundCloud 주소·세트·비공개·시크릿·트랙 id 없음) | 큐·홀에 SoundCloud 추가 |
  | `PLY-015` | 503 | SoundCloud 일시 장애(시간 초과·5xx·I/O); 잠시 후 재시도 | 큐·홀에 SoundCloud 추가 |
  | `PLY-016` | 409 | 기본 재생목록에 같은 출처가 이미 있음; 일괄 추가에서는 QUEUE·PLAYLIST 어느 대상 레인이든 `DUPLICATE` | 기본 재생목록 추가·일괄 추가(기존 큐 한 곡 추가 중복 규칙은 그대로) |
  | `PLY-017` | 400 | 기본 재생목록 곡은 공연할 수 없음 | 기본 재생목록 추가 |
  | `LIB-001` | 404 | 없거나 다른 사용자의 가방 곡·폴더·업로드 | `/api/library/**` 조회·쓰기·enqueue |
  | `LIB-002` | 400 | 폴더 이름 strip 후 1–40 코드 포인트 위반·줄바꿈 | 폴더 생성·이름 바꾸기 |
  | `LIB-003` | 409 | 같은 부모 아래 동일한 폴더 이름 | 폴더 생성·이름 바꾸기·이동 |
  | `LIB-004` | 409 | 하위 포함 폴더 깊이 10 초과 | 폴더 생성·이동 |
  | `LIB-005` | 409 | 자기 자신·하위 폴더로 이동 | 폴더 이동 |
  | `LIB-006` | 409 | 폴더 200개 초과 | 폴더 생성 |
  | `LIB-007` | 409 | 전체 곡 1,000개 이상에서 새 SoundCloud 저장 | `POST /api/library/items/soundcloud` (중복 재저장·자동 업로드 편입은 허용) |
  | `LIB-008` | 409 | 업로드 곡을 가방 API로 삭제하려 함 | `DELETE /api/library/items/{id}` (파일은 기존 upload API로 삭제) |
  | `LIB-009` | 409 | 재생 불가로 표시된 곡 | `POST /api/library/items/{id}/enqueue` |
  | `LIB-010` | 400 | 저장 길이 1초–20분 범위 위반 | `POST /api/library/items/soundcloud` (기존 큐 API의 PLY-003은 그대로) |
  | `LIB-011` | 400 | 요청 itemIds를 처음 나온 순서로 중복 제거한 뒤 서로 다른 id 수가 1–50 밖 | `POST /api/library/items/enqueue-batch` |
  | `UPL-001` | 400 | mp3 가 아니다(ID3 태그 뒤에 MPEG Layer III 프레임 헤더 두 개가 이어지지 않음) | `POST /api/uploads` |
  | `UPL-002` | 413 | mp3 가 20MB(20 × 1024 × 1024 바이트)를 넘음. 서블릿 컨테이너가 multipart 본문을 먼저 디스크에 받고(파일 21MiB·요청 24MiB 까지, 넘으면 `COM-413`), 유스케이스는 그 mp3 를 20MiB + 1 바이트까지만 읽는다 | `POST /api/uploads` |
  | `UPL-003` | 409 | 1인 용량 200MB(mp3 + 커버 바이트 합)를 넘음. 같은 사람의 동시 업로드도 사용자별 잠금으로 막는다 | `POST /api/uploads`, `PUT /api/uploads/{id}/cover` |
  | `UPL-004` | 404 | 없는 업로드(남의 업로드, UUID 가 아닌 id 포함) | `PATCH`·`DELETE /api/uploads/{id}`, `PUT /api/uploads/{id}/cover` |
  | `UPL-005` | — | 폐기 (M15), 재사용 금지 | — |
  | `UPL-006` | 400 | 제목이 앞뒤 공백 제거 후 1–100 코드 포인트가 아님(ID3·파일 이름에서 온 제목은 100자로 자른다) | 업로드, `PATCH /api/uploads/{id}` |
  | `UPL-007` | 400 | 커버가 jpg/png/webp(바이트로 판정)가 아니거나 2MB 초과 | 업로드, `PUT /api/uploads/{id}/cover` |
  | `UPL-008` | 503 | 저장소 오류(다시 시도). DB 행은 남지 않는다 | 업로드, 커버 바꾸기, 읽기 URL 서명 |

  M12 할당 범위 중 `STU-019`, `STU-028`·`029`는 미사용이며 구현된 에러가 아니다. 큐 권한 거절은 기존 `PLY-005`(방 밖)·`PLY-006`(권한 없음)을 쓴다.

  게시판 공지(bulletin, M11; 작업실 분양 결과 알림과 별개):

  | 코드 | HTTP | 뜻 | 쓰는 곳 |
  |---|---|---|---|
  | `BLT-001` | 400 | 공지 제목이 trim 후 1–60 코드 포인트가 아니다 | 관리자 공지 작성·수정 |
  | `BLT-002` | 400 | 공지 본문이 CRLF·CR → LF 및 trim 후 1–2000 코드 포인트가 아니다 | 관리자 공지 작성·수정 |

  회원 API는 `GET /api/notices`(최대 50개 + unread), `POST /api/notices/seen`(204), 관리자 API는 `GET/POST /api/admin/notices`, `PUT/DELETE /api/admin/notices/{id}`다. 작업실 컴퓨터 정보는 `GET /api/studios/{id}`(공개 작업실 포함)를 쓴다.

  없는 공지 id(UUID가 아닌 경로 포함)는 `COM-404`, 낙관적 잠금 충돌은 `COM-409`다.

- identity 용어: 계정 `User`(`UserId`, UUID v7 문자열), 역할 `Role`(`USER`, `ADMIN`), 닉네임 `Nickname` = 이름 `NicknameName`(정규화 값 `value()`, 비교 키 `key()`) + 태그 `NicknameTag`(4자리 `0000`–`9999`), 표기 `display` = `이름#1234`. 웹에서 로그인한 사람은 `viewer`(`entities/viewer`), 전체 표기 컴포넌트는 `DisplayName`. 온보딩 = 첫 로그인 뒤 닉네임, 그다음 아바타를 정하는 것(`OnboardingStep` `NICKNAME` → `AVATAR` → `COMPLETE`, 둘 다 끝나면 `onboarded()`). 아바타 외형 `AvatarAppearance`(축 `skin`, `hairStyle`, `hairColor`, `outfit`, `accessory`, id 는 매니페스트 문자열).
- studio 용어: 작업실 `Studio`(`StudioId`: 분양마다 새 UUID v7 문자열, 공개 작업실은 고정 `public-1`·`public-2`), 종류 `StudioKind`(`PUBLIC`, `ALLOCATED`), 상태 `StudioStatus`(`ALLOCATED` = 쓰는 중(공개 작업실 포함), `REVOKED` 회수, `RETURNED` 반납), 신청 `StudioApplication`(`ApplicationId`, `ApplicationStatus` `PENDING`→`APPROVED`|`REJECTED`), 층 `FloorNumber`(1층은 고정, 분양 층은 2층부터), 칸 `SlotNumber`(1–4), 위치 `FloorSlot`(예: "3층 2호"), 값 `StudioName`·`StudioIntro`·`Reason`·`StudioPassword`(평문, `toString` 가림), 잠금 판(版) `lockVersion`(잠금·풀기·회수·반납마다 1 증가, 들어가기 허가가 맞춰 보는 값). studio 쪽 사용자 id 는 `MemberId`(identity `UserId` 의 문자열 값; studio-domain 은 identity 타입을 import 하지 않는다). 목록 갱신 이벤트 `StudioRenamed`, `StudioLockChanged`.
- social 차단 용어: `Block`(차단한 사람 `blocker`, 차단당한 사람 `blocked`; 월드 쪽 순서 없는 쌍은 `BlockedPairs`), social 쪽 사용자 id `UserId`(UUID 값). 이벤트 `UserBlocked`, `UserUnblocked`; 친구·신청 정리는 `BlockService` → `SocialService.blocked` 직접 호출이다. 차단 HTTP만 항상 제공한다(ADR-0042).
- moderation 용어: 신고 `Report`(`ReportId`, 사유 `ReportReason` `HARASSMENT`·`SEXUAL`·`SPAM`·`OTHER`, 설명 `detail`, 맥락 `ReportContext`, 대상 스냅샷 `ReportedMessage`), moderation 쪽 사용자 id `MemberId`. 신고 접수·관리자 신고 검토를 소유하며 항상 제공한다(ADR-0042).
- voice 용어: LiveKit 방 `VoiceRoom`(건물 하나 = 방 하나, 이름 `loft-<worldId>` = `loft-loft`), 참가자 `VoiceParticipant`(identity = `UserId` 문자열 = 월드 `ParticipantId`, name = 닉네임 이름, 태그 없음), 입장 토큰 `VoiceToken`(`{token, url}`). 출시 플래그는 제거했다(ADR-0042). LiveKit 설정은 `loft.voice.livekit.*`(env `LOFT_VOICE_LIVEKIT_*`), 메트릭 `loft.voice.livekit.calls{call,outcome}`.
- playback 용어: 채널 `ChannelId`(`studio:<studioId>` 또는 `hall`, 2층 이상 복도는 채널 없음), 종류 `ChannelKind`(`QUEUE` 작업실: `Lane.QUEUE` 곡은 끝나면 지움, `Lane.PLAYLIST` 기본 재생목록은 저장된 `playlistCursor` 다음 곡으로 순환 / `PLAYLIST` 홀: 커서가 돌고 끝나면 처음으로), 채널 저장 상태 `PlaybackChannel`(애그리거트: 설정 + 곡 목록), 큐 항목 `QueueItem`(`ItemId` UUID v7, `position`, 출처 `ItemSource` `SOUNDCLOUD`·`UPLOAD`, `sourceRef`, 추가한 사람 이름 스냅샷 `addedByName`, `perform`), 청중 딜레이 `ListenerDelay`(D, 400–1500ms 50 단위, 기본 500), 곡 길이 `SongDuration`(1초–20분), 메모리 타임라인 `Timeline`(`IDLE`/지금 곡 `NowPlaying(itemId, startedAtMs, durationMs, delayMs)`, 전이 결과 `Transition`), 상태 `PlaybackStateView`(`version` = 부팅 ms × 1000 + 카운터), playback 쪽 사용자 id `MemberId`, 업로드 id `UploadId`. SoundCloud 설정 `loft.playback.soundcloud.*`(API 키 없음).
- track Track 용어(ADR-0035): 업로드 곡 `UploadTrack`(`TrackId` UUID v7 문자열, 주인 `MemberId` = identity `UserId` 값), 제목 `TrackTitle`, 커버 `Cover`(`CoverFormat` `JPEG`·`PNG`·`WEBP`), 길이·인코더 지연 `AudioFacts`, 용량 `StorageQuota`. 객체 키 `uploads/<ownerId>/<uploadId>.mp3`, `covers/<uploadId>-<token>.<jpg|png|webp>`(커버마다 새 16자리 hex `token`, 키는 재사용하지 않는다). 곡 파일 포트 `TrackFiles` → shared storage `ObjectStore`(`loft.storage.kind` = `local`·`oci`), 읽기 URL `TrackReadUrl`(URL + 만료 시각). 지운 업로드 이벤트 `UploadTrackDeleted`. ADR-0036: sealed `Track` = `UploadTrack` | 사용자별 `SoundCloudTrack`; `LibraryTrack`은 `LibraryTrackId`와 `TrackId`를 갖는다. `LibraryEntry`는 두 애그리거트를 합친 읽기 스냅샷이다. DB는 `tracks` + `upload_tracks`/`soundcloud_tracks` (JPA JOINED), 가방 `library_tracks` 및 폴더/소속 (scalar JPA + QueryDSL diff-save)이다.
- enum 은 `EnumType.STRING` 으로만 저장한다.

**프로토콜**
- Protobuf 패키지 `loft.v1`. 봉투 `ClientMessage`(클라이언트→서버), `ServerMessage`(서버→클라이언트).
- 직접 응답(`Pong`, `Error`, `Snapshot`, `FloorChanged`, `FloorList`, `PositionCorrection`)은 `seq = 0`, 브로드캐스트(층) 이벤트는 층별 `seq ≥ 1`(ADR-0010).
- world 용어: 건물 하나 = 월드 `"loft"`, 층 `FloorId`(`"1"`, `"2"`), 사람 `Presence`(월드 쪽 사용자 id `ParticipantId`), 연결 `ConnectionId`, 말풍선 `ChatBubble`(코드: `SendChat`·`ChatText`, 화면: "말풍선"; 채팅창은 없다), 이모지 `Emote`/`EmoteKind`, 좌석 id = Tiled 오브젝트 id, 작업실 칸 `StudioSlot`(`EMPTY`·`OCCUPIED`·`LOCKED`, M4), 작업실 안 = 방(room, `RoomId(studioId)`, 범위 `Scope.studio_id`, 방마다 seq), 월드 쪽 작업실 목록 `StudioEntry`(`StudioInfo` + `lockVersion`), 비밀번호 확인 결과 `EntryGrant`. 메트릭 이름은 점 구분 소문자(`loft.world.command`).
- WebSocket 종료 코드: 응용 범위 4000–4999 를 HTTP 상태에 맞춰 `4xxx` 로 쓴다. `4401 unauthenticated`(로그아웃·탈퇴로 로그인이 사라짐; 서버 `RealtimeConnections.UNAUTHENTICATED`, 클라이언트 `UNAUTHENTICATED_CLOSE_CODE`), `4409 replaced`(같은 계정의 다른 탭이 월드에 들어옴; `RealtimeConnections.REPLACED`, `REPLACED_CLOSE_CODE`). Spring 이 정한 `4500 SESSION_NOT_RELIABLE`(느린 소켓)과 표준 `1008` 정책 위반(프레임 예산을 계속 넘음; `RealtimeConnections.FLOODING`), `1013` 나중에 다시(월드 메일박스가 가득 참; `RealtimeConnections.OVERLOADED`)도 쓴다(R34). 표는 ADR-0004.

**프론트엔드**
- FSD 레이어 `app / pages / widgets / features / entities / shared`. 슬라이스 디렉터리는 kebab-case(예: `widgets/connection-indicator`).
- 환경 변수는 `shared/config/client-env.ts` 의 `clientEnv`, 토큰은 `shared/ui/tokens`.
- 클라이언트 이벤트 이름은 snake_case(예: `message_decode_failed`).

**문서와 커밋**
- ADR: `docs/adr/NNNN-kebab-case-title.md`, 형식 `Status / Context / Decision / Consequences`.
- 커밋: Conventional Commits.

### WebSocket intentional exit (M9 R36, refines R34)

- `4000 LEAVING`: client `pagehide` with `persisted=false`, or client teardown (logout/delete), closes without reconnecting; server keeps a silent 10 s `loft.world.leave-grace` (same floor/position/seat/studio, no away), resumes on JoinWorld within it, then emits one `PresenceLeft(DISCONNECTED)` and frees capacity on expiry. `persisted=true` does nothing; hidden tabs and unexpected drops retain ADR-0019 away behavior.
- Server login revocation keeps `4401 UNAUTHENTICATED` and also removes membership immediately.

## Social (M16) error codes

| Code | HTTP | Meaning |
|---|---|---|
| SOC-001 | 400 | Malformed exact nickname#tag or invalid target selector |
| SOC-002 | 404 | Unknown user or blocked either way (identical response) |
| SOC-003 | 403 | 신청을 받지 않는 사람이에요 |
| SOC-004 | 400 | Cannot request oneself |
| SOC-005 | 409 | Already friends |
| SOC-006 | 409 | Either user's 200 friend limit reached |
| SOC-007 | 409 | 50 outgoing requests reached (including DECLINED) |
| SOC-008 | 429 | 30 new requests per rolling hour exceeded |
| SOC-009 | 404 | Request/friendship missing; visit target is not a friend |
| SOC-010 | 404 | Friend has no ALLOCATED studio to visit |

## Notification (M20)

- `notification` BC owns `Notification`, `NotificationKind`, `NotificationPayload` and the conceptual inbox (no Inbox table). `StudioAnnouncement` and bulletin `Notice` remain separate content.
- Kinds: `STUDIO_APPROVED`, `STUDIO_REJECTED`, `STUDIO_REVOKED`, `FRIEND_REQUEST_RECEIVED`, `FRIEND_REQUEST_ACCEPTED`, `FRIEND_PERFORM_STARTED` (M22), `MESSAGE_RECEIVED` (M22). Request state: `PENDING`, `ACCEPTED`, `DECLINED`, `CANCELLED`.
- REST `NotificationItem` and proto `NotificationItem` are read-time views, with current actor names. `NotificationsChanged` is direct seq 0, field 220.

| Code | HTTP | Meaning |
|---|---|---|
| NTF-001 | 400 | Read IDs must contain 1..100 entries |
| NTF-002 | 400 | Invalid filter, page limit or before cursor; unread-studio filter cannot combine with paging |
| NTF-003 | 400 | Notification preferences body without a boolean `friendPerform` ("알림 설정 요청이 올바르지 않아요") |

### Friend perform alerts (M22, ADR-0031)

| Term | Meaning |
|---|---|
| `FRIEND_PERFORM_STARTED` | Kind 6: a friend began a perform in their own allocated studio. Payload `{studioId, floor, slot, itemId, live}`, REST `perform: {studioId, floor, slot, live}`, proto `NotificationPerform perform = 8`. Dedupe `perform:<itemId>:<recipient>`. 화면: "친구 ○○님이 작업실(3층 2번)에서 공연을 시작했어요", 끝나면 "· 끝났어요" |
| `PerformStarted` / `PerformEnded` | playback-app events (`studioId`, `itemId`, `performerId`, `at` / `studioId`, `itemId`, `at`), published from the world's stage changes (`StageChange`) by `api.realtime.PerformStageEvents` on the `perform-stage-events` thread, off the actor and the channel lock (ADR-0031) |
| `FriendshipEnded` | social-app event `(a, b)`: unfriend, or a block between friends; published in that social transaction |
| `FriendQueries` | social-app public query: `friendsOf(user)` (ids), `blockedEitherWay(a, b)` |
| re-point | Within 30 minutes of the last alert of one (recipient, friend) pair, a new perform replaces the existing item's payload instead of creating an item (no new id, so no new toast) |
| `notification_preference` | Per-user settings; absent row = defaults (`friendPerform` true). REST `GET|PUT /api/me/notification-preferences {friendPerform}` |
| `StudioOccupancy` | Notification port "is user X inside studio S now", implemented by `api.realtime.WorldStudioOccupancy` from the world's room-membership copy |
| `FriendPerforming` | Friends REST `presence.performing: {floor, slot} | null` while the friend holds a live stage in their allocated studio |

## Social: message (M22) error codes

`social` BC (ADR-0030 정책, ADR-0033 소유권). MSG-001…008 are the send refusals in ruling R7's order (first failure wins). The copy is the
user-facing Korean text (`MessageErrorCode`, the web shows it as is).

| Code | HTTP | 화면 글자 | Meaning |
|---|---|---|---|
| MSG-001 | 400 | 쪽지는 1–500자로 써 주세요 | Empty, blank-only (whitespace, `\p{Z}`, zero-width and Hangul fillers) or over 500 code points (C0 controls except `\n` and the bidi controls U+202A–U+202E, U+2066–U+2069 are removed first) |
| MSG-002 | 404 | 찾을 수 없는 사람이에요 | Recipient missing or deleted (no handle match, too) |
| MSG-003 | 400 | 나에게는 쪽지를 보낼 수 없어요 | Self |
| MSG-004 | 403 | 쪽지를 받지 않는 사람이에요 | Recipient blocked me **or** receives from nobody (identical: the block is never revealed) |
| MSG-005 | 403 | 친구에게서만 쪽지를 받는 사람이에요 | Recipient receives from friends only, and we are not friends |
| MSG-006 | 403 | 차단한 사람에게는 쪽지를 보낼 수 없어요 | I blocked the recipient |
| MSG-007 | 429 | 오늘은 친구가 아닌 사람에게 더 보낼 수 없어요. 내일 다시 보내 주세요 | 20 distinct unanswered non-friend conversations in the last 24 h |
| MSG-008 | 429 | 너무 빨리 보내고 있어요. 잠시 뒤에 보내 주세요 | 10 sends, 60 send requests of any outcome (R28) or 30 recipient lookups per rolling minute (`Retry-After`) |
| MSG-009 | 404 | 대화를 찾을 수 없어요 | Unknown conversation or not mine (identical) |
| MSG-010 | 400 | 쪽지 요청이 올바르지 않아요 | Malformed id, cursor, limit, handle, setting or body field |
| MSG-010 | 409 | 쪽지 요청이 올바르지 않아요 | `clientId` already used for another recipient or text (`CLIENT_ID_REUSED`) |
| MSG-011 | 404 | 쪽지를 찾을 수 없어요 | 신고(R26): a message I did not receive — mine, in a conversation I am not in, unknown, or older than 90 days (identical) (`MESSAGE_NOT_FOUND`). Web copy: "신고할 쪽지가 없어요. 지워졌거나 90일이 지났어요." |

### Social message events and realtime (M22)

| Term | Meaning |
|---|---|
| `MessageSent` | A message was stored (in the send transaction): messageId, conversationId, senderId, recipientId, preview (≤80 code points, one line), sentAt. Not for an idempotent replay |
| `ConversationRead` | A participant read up to a message (in the read transaction): conversationId, readerId, counterpartId, upToMessageId (cursor after the request), readToLatest |
| `MessagesForgotten` | Account deletion removed every message of a user's conversations (in that transaction, under the user's message locks): userId. Consumers drop copies, e.g. inbox previews (R32) |
| `MessagesChanged` | ServerMessage 230, direct seq 0, after commit, to both participants' connections, each with their own `ConversationSummary` |
| counting message (`counts_toward_quota`) | Sent to a non-friend who had never sent in that conversation (fixed at send time) |

### Notification items from social messages (M22, ADR-0030 "알림")

| Term | Meaning |
|---|---|
| `MESSAGE_RECEIVED` | Kind 7: unread messages from one sender, collapsed into one item per (recipient, sender). Payload `{conversationId, count, preview, lastMessageId}`, REST `message: {conversationId, count, preview}`, proto `NotificationMessage message = 9`. Actor = sender, dedupe `message:<first messageId>`. 화면(W2): "○○님이 쪽지를 보냈어요 · N개" + 미리보기 + "쪽지 읽기 ›" |
| collapse | A new message from the same sender into the unread item: count + 1; a newer message also takes the preview, conversation and `created_at` (its send time) |
| `MessageNotifications` | notification-app service: `received` (collapse or insert) and `conversationRead` (read to the latest → item read) |
| `MessageNotificationSource` | `notification.infrastructure.listener.MessageNotificationSource` in notification-infra; consumer of social-app `MessageSent` / `ConversationRead` (BEFORE_COMMIT), unconditionally (ADR-0042) |

### Social notification events (M20)

| Term | Meaning |
|---|---|
| `FriendRequestSent` | New pending request, with requester, addressee and requestCreatedAt |
| `FriendRequestAccepted` | Friendship created from a request, preserving original requester/addressee and friendshipCreatedAt |
| `FriendRequestClosed` | Pending request ended; requestCreatedAt identifies the original request and outcome is ACCEPTED, DECLINED or CANCELLED |

- M20b 폐기 이름: studio 도메인의 `StudioNotice`·`NoticeId`·`NoticeKind`, 프로토콜 `StudioNotice`·`StudioNoticeKind`, 봉투 65/`studio_notice`(영구 예약). bulletin `NoticeId`는 유지한다. 옛 확인 API의 전용 에러 번호는 없으며 번호 재사용은 하지 않는다(ADR-0029).
- Studio notification dedupe: `studio-decision:application:<applicationId>:approved` / `:rejected`, `studio-decision:allocation:<studioId>:revoked` (B5). V24의 `studio-notice:<id>`는 저장된 키로만 남는다.

### M23 네온

| 용어 | 뜻 |
|---|---|
| `NeonSign` | 작업실 문 표시: `OFF` 꺼짐, `LISTEN` 일반/기본 재생목록 재생, `LIVE` perform 곡 재생. JAM 미구현. |
| `StudioNeon` | 작업실 id와 네온 표시. 층 스냅샷에는 켜진 표시만 포함. |
| `StudioNeonChanged` | 문이 있는 층에 보내는 순번 있는 네온 변경 방송. |
| `StudioSignFeed` / `StudioSigns` | playback 상태를 2초 trailing debounce 뒤 world 액터 명령으로 전달하는 기존 playback → world 간선의 포트. |

## StudioEvent (M23, ADR-0034)

사용자 표기는 **이벤트**, BC는 `studio`, 애그리거트는 `studio.domain.model.event.StudioEvent`이다. `StudioEventId`는 canonical UUIDv7 문자열이다. 장소는 `StudioVenue(studio의 StudioId)`이며 홀 이벤트는 제거했다. `StudioEventKind` = PERFORMANCE(공연), LISTENING(음감회), JAM(합주), MEETUP(그 밖의 모임). `StudioEventTitle`(1–40 code points), `StudioEventDescription`(0–300, LF), `StudioEventSchedule`(UTC startsAt/endsAt/endedEarlyAt), `StudioEventState`(SCHEDULED 예정, LIVE 진행 중, ENDED 끝남, CANCELLED 취소됨). `CancelReason` = OWNER, ADMIN, TAKEDOWN, STUDIO_CLOSED, OWNER_DELETED.

| 코드 | 한국어 문구 |
|---|---|
| GTH-001 | 제목은 1–40자, 내용은 300자까지 써 주세요 |
| GTH-002 | 시작 시간이 지났어요 |
| GTH-003 | 앞으로 30일 안에 시작해야 해요 |
| GTH-004 | 이벤트는 30분 이상이어야 해요 |
| GTH-005 | 이벤트는 12시간 이하여야 해요 |
| GTH-006 | 예정 이벤트는 장소마다 최대 5개예요 |
| GTH-007 | 같은 장소의 다른 이벤트와 시간이 겹쳐요 |
| GTH-008 | 다른 창에서 바뀌었어요. 새로 읽고 다시 해 주세요 |
| GTH-009 | 이벤트를 찾을 수 없어요 |
| GTH-010 | 이 이벤트를 관리할 수 없어요 |
| GTH-011 | 지금은 이 이벤트를 바꿀 수 없어요 |
| GTH-012 | 이벤트를 만들 수 있는 장소가 아니에요 |
| GTH-013 | 이벤트 요청이 올바르지 않아요 |
| GTH-014 | 진행 중인 이벤트의 시작은 바꿀 수 없어요 |
| GTH-015 | 끝나는 시간은 지금보다 뒤여야 해요 |
| GTH-016 | 지금 찾아갈 수 있는 작업실 이벤트가 아니에요 |

GTH-016은 알 수 없음·진행 중 아님 이벤트 방문 거절이다. ADR-0034의 고정 wire 예외로 studio의 StudioEventErrorCode는 GTH-001…016을 유지하며 HTTP gathering 경로·OpenAPI 이름·JSON·protobuf·메시지 kind/필드·feature flag도 유지한다. 잠금·입장 금지·정원은 기존 STU 방문 오류와 한국어 문구를 재사용한다.

### M23 invitation messages

- `MessageKind`: `TEXT` | `GATHERING_INVITE`; `Message.gatheringId` is present iff GATHERING_INVITE. The id is opaque to social BC; no event-state dependency or FK.
- `Message.INVITATION_PREVIEW` = `"이벤트 초대"`. `Message.preview()` appends `": " + title` for a non-redacted invitation; redacted bodies are empty and previews stay the constant. TEXT keeps MessageBody.preview().
- `StudioEventInvitations.send(ownerId, gatheringId, title, recipientIds)` returns deliveredCount; one per owner→recipient per rolling 24 h, idempotent per gathering/conversation, silent refusal, no quota/send budget. `redact(gatheringId)` keeps kind/id while blanking bodies.
- `MessagesRedacted(messageIds, recipientIds, preview)` (M23 R28): social-app event inside TAKEDOWN redaction; notification consumes it BEFORE_COMMIT to neutralize only matching lastMessageId previews, preserving counts and read state, including retained rows while messages are off.
- `MessagesChanged.redacted` (proto tag 5): terminal body replacements, `MessageRedaction.message` (1) + neutral `preview` (2). They replace cached items by id without adding unread or inbox counts; stale deliveries cannot undo them. `MessageItem.kind/gathering_id` stay at 6/7 and ConversationLastMessage.kind stays at 5.

ADR-0035의 고정 wire 예외: track의 `TrackErrorCode`는 기존 UPL-001…008(005 폐기)의 값·HTTP 상태·메시지를 유지한다. `UploadApi`·Upload 요청/응답·OpenAPI schema 이름, HTTP 경로와 rate-limit key도 유지한다. 내부 모델은 `track.domain.model.track`이며 upload BC/모듈은 없다.

- QueryDSL custom fragment: `repository.jpa.custom.JpaXxxRepositoryCustom`, 구현 `repository.jpa.custom.impl.JpaXxxRepositoryCustomImpl`. PostgreSQL 전용 upsert는 custom impl, 잠금 helper는 `*RepositoryImpl`도 허용한다(기능 주석 필수). QueryDSL 타입은 `..infrastructure..`에만 두고 Q 클래스는 생성하며 커밋하지 않는다. BC 코드의 JdbcTemplate/JdbcClient/NamedParameterJdbcTemplate은 금지한다(ADR-0037, `NO_CONTEXT_JDBC`, `QUERYDSL_ONLY_IN_INFRASTRUCTURE`).


## Track bounded context (ADR-0039)

`track` is the bounded context; `Library` is its collection aggregate. Use
`track.domain.model.track` for Track and `track.domain.model.library` for Library.
BC-wide ports/configuration use Track names (`TrackAccounts`, `TrackPlayback`,
`TrackAccountDeletion`, `TrackJpaConfig`). Counterpart adapters use `IdentityTrackAccounts`
and `PlaybackTrack`; playback's adapters live in `external.track` as `TrackMediaUrls`
and `TrackLookupAdapter`, with `listener.TrackQueueCleanup` consuming deletion events.
Keep Library aggregate/service/repository/API names. Both `LIB` and `UPL` remain fixed
wire prefixes; HTTP paths, OpenAPI names and rate-limit keys retain their existing names.
See [ADR-0039](adr/0039-track-bounded-context.md).

## PostgreSQL advisory locks (ADR-0038)

`shared.lock.AdvisoryLock` + `LockNamespace`는 JDK-only `shared:kernel`의 선언이다. `shared:support:concurrency` → `shared:setting:database`·`shared:kernel` 의존을 허용하며 `shared.support.concurrency`의 `AdvisoryLockAspect`·`PgAdvisoryLocks`·설정은 기술 인프라다(`shared.setting.storage`처럼 infra/조립 루트만 참조). 커널 패키지/클래스패스 검사에서 이 인프라 패키지는 제외한다. Spring/SpEL은 concurrency 모듈에만 둔다.

기존 트랜잭션 안에서 public bean 메서드에 `@AdvisoryLock(namespace = ..., key = "#owner.value()")`를 쓴다. 트랜잭션 advice → lock advice 순서를 명시하고 활성 트랜잭션이 없으면 즉시 실패한다. 키는 PostgreSQL `hashtextextended(namespace + ':' + key, 0)` bigint 하나이며 namespace는 `upload-owner`·`social`·`block`·`message-user`·`studio-event`다. 여러 쪽지 사용자는 계산된 bigint 오름차순(ADR-0030), 이벤트는 client → owner(조건부) → venue 순서다. SQL은 `PgAdvisoryLocks`에만 두고 앱은 annotation 또는 기존 포트를 쓴다. 업로드는 `UploadTrackTransactions`의 owner 쓰기 단계에 annotation을 쓴다.

## Transaction step services (ADR-0038)

- `<X>Service`: orchestration facade when a use case mixes I/O, loops or memory locks with DB steps.
- `<X>Transactions`: Spring application service in the same BC's `application.service`; one public
  `@Transactional` method per transaction step, preserving propagation and boundaries. Referenced
  only by that BC's `application.service..`, through the injected proxy; never by API/infra or another BC.
- Current names: track `UploadTrackTransactions`; studio `StudioDoorTransactions`,
  `StudioDesignTransactions`, `StudioAllocationTransactions` (password-lock step only),
  `StudioEventRetentionTransactions`, `StudioAnnouncementRetentionTransactions`; social
  `MessageRetentionTransactions`, `MessageChangesTransactions`, `StudioEventInvitationTransactions`;
  notification `NotificationRetentionTransactions`, `NotificationChangesTransactions`; playback
  `PlaybackChannelTransactions` (generic apply/read callbacks and reconciler page reads).
- Retention loops stay in the facade; each batch and invitation recipient has a REQUIRES_NEW step.
  Changes delivery keeps its memory lock outside the REQUIRES_NEW read-only step, including push enqueueing.
  Playback keeps slot lock → REQUIRES_NEW transaction → commit → memory/publication → unlock;
  reconciler page reads alone use REQUIRED read-only transactions.
- BC app modules must not reference TransactionTemplate, TransactionOperations or
  PlatformTransactionManager (ArchUnit).
- Single-transaction use cases may keep annotated `*Service` methods. Transaction steps contain
  business rules and use ports; they are not repository adapters.

## Application packages (ADR-0040)

`application.service` contains Spring beans and package-private helpers; data carriers and sealed result families use `application.dto`, app enums use `application.enums`, and app exceptions use `application.exception`. `port`, `repository` and `dao` contain interfaces; events stay in `event`. World alone retains its actor engine in `application.actor` with only `WorldActor` public. ADR-0042 removed the root `*Feature` constants allowance.


## Bean style (ADR-0041)

Application service beans use `@Service`; constructor dependencies are `private final` fields with `@RequiredArgsConstructor`. Main code must not use `@Autowired`, setter/field injection or test-seam constructors. Factories supply derived dependencies; lifecycle hooks register callbacks after injection. `Qualifier` and `Value` are copied to Lombok constructor parameters. Keep profile restrictions and proxy boundaries. Named exceptions and rule boundaries are maintained in the [architecture exceptions register](ARCHITECTURE_EXCEPTIONS.md).


공유 기술 모듈 배치는 [ADR-0043](adr/0043-shared-layout-setting-vs-support.md)를 따른다: `shared/setting/storage`는 저장소 설정·수명주기, `shared/support/concurrency`는 advisory-lock 구현이다. `setting:*`는 kernel·다른 setting에, `support:*`는 kernel·setting에만 의존한다. BC infra와 조립 루트만 이 기술 모듈을 사용한다.

## Runtime nullability (ADR-0044)

Every reference component of a domain or `application.dto` record declares
`lombok.NonNull` for a runtime NPE check, or JSpecify `@Nullable` for absence.
Primitives need neither. Do not store `Optional<T>` in fields/components or accept it
as a parameter; use `@Nullable T`. Optional is a method-return boundary, with named
helpers such as `nicknameIfSet()` or `detailText()` when useful. Keep
`Objects.requireNonNull` for narrowing nullable state or checking returned values.


### Caller and authority surface (ADR-0047)

BC API handlers use `@CurrentUserId String callerId` from `shared.support.security.annotation`; subject ids keep their own names. `UserPrincipal.getUserId()` is the identity id, never the provider subject. `*Ids` helpers accept Strings. Springdoc ignores CurrentUserId. Admin-only controllers use class-level `@RequireAuthority(Authority.ADMIN)`; mixed controllers guard only admin methods. The aspect requires both session ROLE_ADMIN and the identity AuthorityVerifier current stored role (KI-005). `/api/admin/**` remains authenticated in the chain.

`:shared:support:security` may depend only on kernel/setting, and BC API modules plus runnable may consume it. Other technical shared-module restrictions remain unchanged. Generic security handlers and CSRF configuration live in support/security; identity retains OIDC/session/onboarding composition. See [ADR-0047](adr/0047-support-security-caller-and-authority-annotations.md).
