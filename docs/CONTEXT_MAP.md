# Context Map

백엔드 바운디드 컨텍스트(BC)와 허용 의존 방향. 근거: 설계 문서 §14.3, ADR-0001.

> **이 문서가 ArchUnit BC 허용 목록의 유일한 출처다.** 아래 "허용 의존 방향" 표에 없는 BC 간 의존은
> `ArchitectureRules.BC_SLICES_RESPECT_CONTEXT_MAP` 이 실패시킨다. 의존을 추가하려면 이 표를 먼저 고치고
> 같은 PR 에서 ArchUnit 허용 목록을 맞춘다.

## BC 목록

BC 는 정확히 8개다. 패키지 규약: `dev.jeeklee.loft.<bc>.(domain|application|api|infrastructure)..`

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
- `dev.jeeklee.loft.shared..` 는 BC 가 아니며 모든 BC 가 의존할 수 있다. `shared` 는 어떤 BC 에도 의존하지 않는다.
- BC 간 호출은 호출하는 쪽 BC 가 자기 용어로 정의한 포트를 통한다. 애그리거트 간 참조는 ID 값 객체로만 한다(BC 를 넘는 FK 없음).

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
