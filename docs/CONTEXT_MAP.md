# Context Map

백엔드 바운디드 컨텍스트(BC)와 허용 의존 방향. 근거: 설계 문서 §14.3, ADR-0001.

> **이 문서가 ArchUnit BC 허용 목록의 유일한 출처다.** 아래 "허용 의존 방향" 표에 없는 BC 간 의존은
> `ArchitectureRules.BC_SLICES_RESPECT_CONTEXT_MAP` 이 실패시킨다. 의존을 추가하려면 이 표를 먼저 고치고
> 같은 PR 에서 ArchUnit 허용 목록을 맞춘다.

## BC 목록

BC 는 정확히 8개다(BC 가 아닌 최상위 패키지는 아래 "BC 가 아닌 최상위 패키지" 참고). 패키지 규약: `dev.jeeklee.loft.<bc>.(domain|application|api|infrastructure)..`

| BC | 담당 |
|---|---|
| `identity` | 계정, Google 로그인, 사용자 역할(관리자 권한) |
| `world` | 건물, 층, 위치 |
| `studio` | 작업실, 분양(신청·승인·회수·반납), 잠금 |
| `playback` | 큐, 재생 타임라인, perform |
| `media` | 업로드, 가사 |
| `voice` | LiveKit 입장 토큰, 구독 권한 |
| `moderation` | 개인 음소거, 차단, 신고 |
| `admin` | 관리자 화면용 유스케이스 |

## 허용 의존 방향

왼쪽 BC 는 오른쪽 BC 에만 의존할 수 있다. 화살표 방향 = 의존 방향(`A → B` 는 A 가 B 를 안다).

| BC | 의존할 수 있는 BC |
|---|---|
| `admin` | `studio`, `identity`, `playback` |
| `studio` | `identity` |
| `playback` | `studio`, `media` |
| `voice` | `world`, `studio` |
| `moderation` | `identity` |
| `world` | `identity` |
| `media` | `identity` |
| `identity` | (없음) |

규칙:
- 표에 없는 방향은 모두 금지다. 의존은 전이되지 않는다(`admin → studio → identity` 라도 표에 적힌 것만 허용).
- `dev.jeeklee.loft.shared..` 는 BC 가 아니며 모든 BC 가 의존할 수 있다. 아래 "공유 커널" 절을 본다.
- BC 간 호출은 호출하는 쪽 BC 가 자기 용어로 정의한 포트를 통한다. 애그리거트 간 참조는 ID 값 객체로만 한다(BC 를 넘는 FK 없음).

## 공유 커널 (`shared`)

- 위치: Gradle 모듈 `apps/server/loft-shared-kernel`, 패키지 `dev.jeeklee.loft.shared..`. 레이어 모듈(`loft-domain`, `loft-app`, `loft-api`, `loft-infra`) 안에는 `shared` 코드를 두지 않는다.
- 담는 것: BC 를 가로지르는 원시 타입만 — 에러 모델(`shared.exception`: `ErrorCode`, `ErrorType`, `AbstractException` 과 6개 하위 예외, `ExceptionCreator`, `CommonErrorCode`), ID·값 객체 기반 타입. 비즈니스 로직은 두지 않는다.
- 의존할 수 있는 것: JDK(와 컴파일 시 Lombok)뿐. 어떤 BC 에도, `api`·`protocol` 에도, Spring·Jakarta·Jackson 에도 의존하지 않는다.
- 의존할 수 있는 쪽: 모든 BC 와 `api`.
- 강제: Gradle 컨벤션 `loft.shared-kernel`(프레임워크 제외, loft 모듈 의존 금지), `SharedKernelClasspathTest`, ArchUnit `SHARED_KERNEL_IS_INDEPENDENT` 와 `BC_SLICES_RESPECT_CONTEXT_MAP`, 레이어 모듈에 `shared` 클래스가 생기면 `ArchitectureTest.sharedPackageLivesOnlyInTheSharedKernelModule`.

## BC 가 아닌 최상위 패키지

BC 슬라이스는 위 **8개 BC 패키지 + `shared`** 만 대상으로 한다. `dev.jeeklee.loft.(*)..` 처럼 모든 최상위 패키지를 슬라이스로 잡지 않는다.
아래 두 패키지는 BC 가 아니며 BC 슬라이스 규칙(`BC_SLICES_RESPECT_CONTEXT_MAP`) 밖에 있다. 여기에 BC 코드를 두지 않는다.

| 패키지 | 무엇 | 이 패키지가 의존할 수 있는 것 | 이 패키지를 의존할 수 있는 것 |
|---|---|---|---|
| `dev.jeeklee.loft.api..` | 조립 루트(composition root): 부팅(`LoftApplication`), 설정(`config`), 전역 예외 처리(`error`), WebSocket 실시간 어댑터(`realtime`) | 모든 BC, `shared`, `protocol` | 없음(어떤 BC 도, `shared` 도 의존하지 않는다) |
| `dev.jeeklee.loft.protocol..` | `packages/protocol` 에서 생성한 Protobuf Java 코드(`protocol.v1`). 손으로 고치지 않는다 | (생성 코드, protobuf 런타임만) | `dev.jeeklee.loft.api..` 만(실제로는 `api.realtime` 어댑터). BC 는 생성 타입을 직접 쓰지 않는다 |

- 실시간 어댑터(`api.realtime`)는 BC 규칙을 거치지 않고 여러 BC 를 부를 수 있다. 이 예외는 M2(월드 액터·실시간 BC 구현) 때 다시 검토한다.
- 최상위 패키지를 새로 만들려면 BC 로 추가(위 표 갱신)하거나 이 표에 넣는다. 어느 쪽에도 없는 최상위 패키지는 두지 않는다. `ArchitectureRules.TOP_LEVEL_PACKAGES_ARE_KNOWN` 이 강제한다.

```mermaid
graph LR
  admin --> studio
  admin --> identity
  admin --> playback
  studio --> identity
  playback --> studio
  playback --> media
  voice --> world
  voice --> studio
  moderation --> identity
  world --> identity
  media --> identity
```
