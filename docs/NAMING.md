# Naming

코드·문서·프로토콜에서 쓰는 이름. 용어는 설계 문서(`docs/superpowers/specs/2026-11-04-loft-design.md`) 표기를 그대로 따른다.
설계 문서에 없는 코드 이름(작업실 종류 값, BC 에러 접두어 등)은 초안이다. 처음 코드에 쓰는 PR 에서 확정하고 이 문서를 고친다.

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
| 신청 | `StudioApplication` | 분양 신청 애그리거트 |
| 회수 / 반납 | revoke (`StudioRevoked`) / return (`StudioReturned`) | 관리자가 거둬감 / 주인이 스스로 돌려줌 |
| 주인 | `owner` | 분양 작업실의 고정 관리자. `Studio` 의 단일 필드 |
| 잠금 | lock | 주인이 비밀번호로 작업실 출입을 막는 것 |
| 컨트롤룸 / 녹음 부스 | control room / `booth` | 작업실 안 두 구역 |
| 큐 | `Queue`, 큐 항목 `QueueItem` | 작업실마다 하나, FIFO |
| 재생 타임라인 | playback timeline, `playbackId` | 현재 곡과 시작한 서버 시각. 재생마다 새 `playbackId` |
| 고정 딜레이 | `D` (delay) | 청중이 서버 기준 시각보다 늦게 재생하는 값 |
| perform | `perform` | 곡을 넣은 본인이 부스에서 곡에 맞춰 부르는 것 |
| 공연자 / 청중 | performer / audience | perform 중 부스 안 사람 / 작업실 안 나머지 |
| 토크백 | talkback | 청중이 누르고 있는 동안만 공연자에게 가는 음성 |
| 업로드 | `Upload`, upload file | 사용자가 올린 mp3. 가사는 업로드 파일에 붙는다 |
| 가사 | lyrics (LRC / 텍스트) | perform 은 LRC 가 있는 업로드 mp3 만 |
| 서비스 관리자 | admin (`ADMIN` 역할) | DB 사용자 역할로 부여 |

도메인 이벤트 이름은 과거형 `<대상><동사 과거형>`: `StudioApplicationSubmitted`, `StudioApplicationApproved`, `StudioApplicationRejected`, `StudioAllocated`, `StudioRevoked`, `StudioReturned`, `FloorAdded`.

## 코드 규칙

**백엔드**
- Java 패키지 루트 `dev.jeeklee.loft`, Gradle group `dev.jeeklee.loft`.
- 레이어 모듈: `loft-domain`, `loft-app`, `loft-api`, `loft-infra`. 공유 커널 모듈: `loft-shared-kernel`.
- BC 패키지: `dev.jeeklee.loft.<bc>.(domain|application|api|infrastructure)..`. BC 이름은 `docs/CONTEXT_MAP.md` 의 8개만 쓴다. 공통 코드는 `dev.jeeklee.loft.shared..`(`loft-shared-kernel` 모듈에만). BC 가 아닌 최상위 패키지는 `dev.jeeklee.loft.api..`(조립 루트: 부팅, 설정, 전역 예외 처리, 실시간 어댑터)와 `dev.jeeklee.loft.protocol..`(Protobuf 생성 코드) 둘뿐이고, BC 슬라이스 규칙 밖에 있다(`docs/CONTEXT_MAP.md` "BC 가 아닌 최상위 패키지"). 그 밖의 최상위 패키지는 만들지 않는다.
- ID 값 객체: `<애그리거트>Id`(`StudioId`, `UserId` …). JSON 에서는 문자열.
- 에러 코드: `<BC 3글자>-<3자리>`, 공통은 `COM-`(예: `COM-400`, `COM-500`). BC 접두어는 BC 이름을 대표하는 대문자 3글자다. 첫 세 글자와 다를 수 있다(예: `playback` → `PLB`). 다른 접두어와 겹치지 않고 읽어서 BC 를 알 수 있어야 한다. BC 접두어(`STU`·`COM` 외에는 초안):

  | BC | 접두어 |
  |---|---|
  | (공통) | `COM` |
  | `identity` | `IDN` |
  | `world` | `WLD` |
  | `studio` | `STU` |
  | `playback` | `PLB` |
  | `media` | `MED` |
  | `voice` | `VOC` |
  | `moderation` | `MOD` |
  | `admin` | `ADM` |

- enum 은 `EnumType.STRING` 으로만 저장한다.

**프로토콜**
- Protobuf 패키지 `loft.v1`. 봉투 `ClientMessage`(클라이언트→서버), `ServerMessage`(서버→클라이언트).
- 직접 응답(`Pong`, `Error`)은 `seq = 0`, 브로드캐스트 이벤트는 `seq ≥ 1`.

**프론트엔드**
- FSD 레이어 `app / pages / widgets / features / entities / shared`. 슬라이스 디렉터리는 kebab-case(예: `widgets/connection-indicator`).
- 환경 변수는 `shared/config/client-env.ts` 의 `clientEnv`, 토큰은 `shared/ui/tokens`.
- 클라이언트 이벤트 이름은 snake_case(예: `message_decode_failed`).

**문서와 커밋**
- ADR: `docs/adr/NNNN-kebab-case-title.md`, 형식 `Status / Context / Decision / Consequences`.
- 커밋: Conventional Commits.
