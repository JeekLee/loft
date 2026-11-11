# M18 작업실 디자인 구현 계획

**목표:**
1. 작업실 실내 디자인 4종을 새로 만든다. 디자인마다 **분위기와 배치가 다르다**: 자리 수와 위치, 컴퓨터 위치, 공연 부스/무대 위치, 걸을 수 있는 곳, 방 크기.
2. ALLOCATED 작업실은 **주인**이 작업실 컴퓨터에서, PUBLIC 작업실은 **관리자**가 관리자 페이지에서 디자인을 고른다.
3. 지금 실내는 디자인 **"기본"** 으로 남는다. 모든 작업실은 기본에서 시작한다.

**왜(사용자, 2026-11-11):** 주인은 작업실이 자기 방처럼 느껴지길 원한다. 가구를 하나씩 옮기는 자유 배치가 아니라, 미리 만든 디자인 중에서 고른다.

**하지 않는 것(사용자 결정):** 자유 배치(가구 이동·추가, 색), 옥상처럼 건물 개념과 어긋나는 디자인(작업실은 층의 고정 칸에 있는 방이라 모든 디자인은 실내), 복도 쪽 문·명패·문 사진 변경(M12/V15 그대로, 안쪽만 바뀐다).

오케스트레이터 판정은 레저 `.superpowers/sdd/2026-11-11-m18-studio-designs/progress.md` 의 "Rulings"(R1…)이고, 이 문서와 다르면 판정이 이긴다.

## 디자인 5종 (이름은 사용자 승인, 그림은 아트 콘셉트 GO 대상)

| id (wire) | 이름 | mapId | 분위기 |
|---|---|---|---|
| `default` | 기본 | `studio` | 지금 실내 그대로(10×8) |
| `listening` | 리스닝 룸 | `studio-listening` | 아늑한 거실: 소파, 러그, 따뜻한 스탠드, 큰 스피커 |
| `recording` | 녹음 스튜디오 | `studio-recording` | 장비 가득: 믹싱 데스크, 모니터, 유리 보컬 부스, 흡음재 |
| `vinyl` | 바이닐 바 | `studio-vinyl` | 레코드 벽, 턴테이블 카운터, 바 스툴 |
| `live` | 라이브 룸 | `studio-live` | 앰프·드럼이 있는 작은 무대, 서서 보는 공간 + 의자 몇 개, 더 클 수 있음 |

모든 디자인: 컴퓨터 정확히 1개, 나가는 문(`exit`) 정확히 1개, 자리 1개 이상, 부스 1개 이상. 나가는 문은 위쪽 벽(기본·복도와 같은 쪽)에 있고 들어오면 문 바로 아래 칸(`spawn`)에 선다(R8).

## 사용자에게 보이는 기본값 (먼저 읽기)

- **바꾸면 바로 적용(사용자):** 안에 있는 모두(주인 포함)가 나가는 문 앞(방의 spawn)으로 옮겨지고, 앉아 있던 사람은 일어선다. 방을 나가지 않고 새 지도로 다시 그려진다. 음성·재생은 끊기지 않는다.
- **공연 중(R6):** 진행 중인 공연은 계속된다. 공연자는 문 앞이 아니라 새 디자인의 부스로 옮겨지고, 나머지는 문 앞으로.
- **그대로 남는 것(R7):** 잠금, 단골, 입장 금지, 큐, 기본 재생목록(M17), 재생, 공연 권한.
- **누가 바꾸나(R3):** ALLOCATED 작업실의 주인만(컴퓨터), PUBLIC 작업실은 관리자만(관리자 페이지). 서버가 권한을 판단하고, 클라이언트는 허용된 디자인 id 하나만 보낸다.
- **저장(R2):** 작업실마다 저장. 반납·회수·재배정된 작업실은 기본으로 돌아간다.
- **화면(R12, 아트 콘셉트 GO 때 제안 → 사용자 답을 따른다):** 작업실 컴퓨터 주인 탭에 새 탭 **"디자인"**: 미리보기 카드 5장(썸네일, 이름, 분위기·자리 한 줄, 지금 디자인 표시). 안에 사람이 있으면 확인 "안에 있는 N명은 문 앞으로 옮겨져요" 후 적용. 관리자: 공개 작업실마다 디자인 고르기. 폰: M9 레이아웃, 44px. **반복 글자 금지:** 창 제목·탭·패널 머리말이 이미 말하는 것을 되풀이하지 않는다. 탭 위 작업실 이름 머리말 금지.

## 전역 제약

- **기능 플래그(병렬 규칙 11, R11):** 웹 `VITE_FEATURE_STUDIO_DESIGNS` → `features.studioDesigns`, 서버 `loft.features.studio-designs`(`LOFT_FEATURES_STUDIO_DESIGNS`, 기본 false). dev·e2e·vitest·IT 에서는 켬. **꺼져 있으면 오늘 그대로:** 모든 작업실이 기본(`studio` 지도), 디자인 API 404, 디자인 탭·관리자 고르기 없음, `StudioRedesigned` 안 보냄. 분기마다 플래그 끔 테스트. LAUNCH 커밋에서 켠다.
- **BC:** 새 BC 없음. 디자인 값은 studio BC 가 소유·저장하고, 이미 있는 studio → world 디렉터리 경로(`StudioChanged`)로 world 에 전해진다. world 가 지도를 고르고 방을 다시 배치한다. 새 BC 간선 없음.
- **Flyway:** merge 직전 rebase 시점의 다음 빈 번호(M17 이 V21 을 쓰면 V22). 작업자는 `V960__…` 로 쓰고 오케스트레이터가 바꾼다. **ADR:** 다음 빈 번호(아마 0026), S1 이 쓴다.
- **Protobuf:** 추가만. M18 블록 = `ServerMessage`/`ClientMessage` oneof **200–209**(R15). `StudioInfo.design` 은 다음 빈 필드 번호.
- **M17 과 병렬:** M17 은 작업실 컴퓨터(`widgets/studio-computer`, `features/studio-management`), 관리자 페이지, 재생·큐 추가·오른쪽 패널을 바꾼다. **U1 전까지 이 파일들을 건드리지 않는다.** U1 은 M17 의 컴퓨터·관리자 변경이 main 에 들어간 뒤 시작한다.
- **오류 코드:** `STU-029`… (`docs/NAMING.md` 에 등록, 아래 표).
- **아트:** ADR-0007 — 모든 타일·소품·지도 출력은 `packages/art` 코드로 생성한다. 손으로 고친 PNG 금지. loft-kit `draw*.py` 는 스파이크일 뿐 파이프라인이 아니다.

## 지도 (A1)

- 디자인마다 `maps/studio-<id>.tmj` 하나(기본은 지금 `maps/studio.tmj` 그대로, 바꾸지 않는다). 같은 타일 크기 32px, 같은 레이어·오브젝트 규칙(`floor/walls/glass`, `props/collision/spawn/door/seat/light/computer/booth`).
- **크기 한도(R9):** 프레임 포함 가로 10–16, 세로 8–12 타일. 자리 ≤ 10, 조명 ≤ 12. 모든 걷는 칸은 spawn 과 이어지고, 컴퓨터·모든 자리·부스에 닿을 수 있다. 부스에는 막히지 않은 칸이 있다(`Stages.boothTarget`).
- `loft_art/maps/validate.py` `MAP_SPECS` 에 디자인 지도마다 항목, `maps/conformance/studio-<id>.walk.json` 보행 벡터(서버 `WalkConformanceTest` 가 자동으로 모두 돈다), 웹 지도 `apps/web/public/assets/art/maps/studio-<id>.json`.
- **썸네일(R13):** 파이프라인이 지도마다(기본 포함) 위에서 본 그림을 `apps/web/public/assets/art/studio-designs/<id>.png` 로 렌더한다. U1 카드가 쓴다.
- 새 소품·타일은 `loft_art/props/*`, `loft_art/interior/*` 생성기에 추가하고, 타일셋은 기존 id 를 유지하며 뒤에 붙인다(또는 새 `.tsj`).

## 데이터 모델 (S1)

- `studio.design varchar(16) not null default 'DEFAULT'`, check (`DEFAULT|LISTENING|RECORDING|VINYL|LIVE`). 도메인 enum `StudioDesign`. wire 값은 소문자 id(위 표).
- 반납·회수 시 `DEFAULT` 로 되돌린다. 새 배정은 기본에서 시작한다(같은 행을 다시 쓰는 경로가 있는지 S1 이 확인하고 보고).

## REST 계약 (S1 구현, U1 소비)

| 메서드 | 경로 | 누가 | 본문 → 응답 |
|---|---|---|---|
| PUT | `/api/me/studio/design` | ACTIVE ALLOCATED 작업실 주인 | `{design}` → 200 `{design}` |
| PUT | `/api/admin/studios/{id}/design` | 관리자, PUBLIC 작업실만 | `{design}` → 200 `{design}` |

- 현재 디자인은 `GET /api/me/studio`, 작업실 정보(컴퓨터), 관리자 작업실 목록 응답에 `design` 으로 나온다.
- 같은 디자인 = 200, 아무 일도 없음(재배치 없음). 플래그 끔 = 404.
- 작업실마다 10초에 한 번(R3, `STU-031`).

## 실시간 (S1 프로토콜, R1 서버, C1 웹)

- `StudioInfo.design`(string, wire id) 추가. 방 스냅숏의 `floor.map_id` 는 그 방 디자인의 mapId(플래그 끔이면 항상 `studio`).
- 새 `ServerMessage.studio_redesigned = 200`: `StudioRedesigned { Snapshot snapshot = 1; }`, direct(seq 0), 방 안 연결마다 재배치 뒤의 방 스냅숏. 클라이언트는 방 상태를 그것으로 바꾸고 지도를 제자리에서 다시 불러온다. 방 범위(`studio_id`)는 같으므로 음성·재생·공연 구독은 그대로.
- 액터 순서(R5): 디자인 변경은 `StudioChanged` 로 액터에 들어와 다른 명령과 같은 줄에서 처리된다. 처리 시점 이전의 이동·앉기는 옛 지도에서 이미 끝났고, 이후의 이동은 새 지도로 검증된다(어긋나면 기존 `PositionCorrection`).

## 오류 코드 (`docs/NAMING.md`)

| 코드 | HTTP | 뜻 |
|---|---|---|
| `STU-029` | 400 | 알 수 없는 디자인 id |
| `STU-030` | 409 | 관리자가 PUBLIC 이 아닌 작업실의 디자인을 바꾸려 함 |
| `STU-031` | 429 | 디자인을 너무 자주 바꿈(작업실마다 10초) |

주인이 아님·작업실 없음은 기존 `/api/me/studio` 코드를 그대로 쓴다.

## 작업 분할

- **W0:** PLAN(이 문서).
- **W1:** A1(아트: 지도 4개 + 썸네일 + 콘셉트 렌더) ∥ S1(studio BC + REST + 프로토콜 + 플래그). **A1 콘셉트 렌더 → 플래너에게 아트 콘셉트 GO → 그 뒤에 A1 merge.**
- **W2:** R1(world: 디자인별 지도, 실시간 재배치, 실시간 어댑터) ∥ C1(웹: 방 지도 id 로 불러오기, 제자리 다시 불러오기, 큰 방 카메라). A1·S1 merge 뒤.
- **W3:** L(live spec). R1·C1 뒤.
- **W4:** U1(웹: 컴퓨터 "디자인" 탭 + 관리자 고르기). S1 과 **M17 의 컴퓨터·관리자 변경**이 main 에 들어간 뒤.
- **WRAP:** 최종 리뷰 → 수정 → LAUNCH(플래그 켬) → 전체 e2e:live 1회 → 스크린숏 GO → 배포 잠금.

### Task A1 — 아트 (packages/art, maps)
새 소품·타일 생성기, `maps/studio-{listening,recording,vinyl,live}.tmj`, `MAP_SPECS`, 보행 벡터, 웹 지도, 썸네일, 그리고 콘셉트 시트(5개 방을 실제 타일 크기로, 디자인마다 크기·자리 수·부스·컴퓨터 위치 메모). 게이트: `uv run loft-art build --check`, pytest, ruff, 루트 검사. 서버·웹 코드는 건드리지 않는다.

### Task S1 — studio BC + 프로토콜 (server + packages/protocol)
`StudioDesign`, Flyway, 도메인 규칙(주인/관리자, 반납·회수 시 기본), REST 2개, 응답 필드, 10초 제한, 오류 코드, 플래그, ADR, `StudioInfo.design` + `StudioRedesigned` 프로토콜(추가만). world 로 넘기는 디렉터리 항목에 디자인을 싣는다(포트 필드까지; 액터 동작은 R1).

### Task R1 — world 재배치 (server)
`TiledFloorMaps` 가 디자인 지도를 모두 읽고, `openRoom` 이 방의 디자인 지도를 쓴다. `studioChanged` 에서 디자인이 바뀌면 R5/R6 대로 재배치하고 `StudioRedesigned` 를 보낸다. 실시간 어댑터(`WorldMessages`) 매핑. 플래그 끔이면 항상 기본.

### Task C1 — 웹 지도 다시 불러오기 (apps/web, world-map·entities/world·shared/api)
방 스냅숏 `map_id` 로 지도 로드, `StudioRedesigned` 를 받으면 방 상태 교체 + 제자리 지도 교체(방 나가기·음성/재생 재연결 없음), 큰 방 카메라 맞춤(폰 412px 에서 방 전체), 목(mock)·픽스처. 컴퓨터·관리자 파일은 건드리지 않는다.

### Task L — live spec
진짜 서버에서: 주인이 REST 로 바꾸면 안의 두 클라이언트가 방을 나가지 않고 새 지도, 모두 문 앞, 앉은 사람 일어섬, 재생 계속, 공연자는 새 부스; 손님·다른 작업실 주인 거절; 관리자 PUBLIC; 플래그 끔이면 기본.

### Task U1 — 디자인 화면 (apps/web)
컴퓨터 주인 탭 "디자인"(카드 5장, 지금 표시, 사람 있으면 확인), 관리자 공개 작업실 고르기, 폰, 플래그. R12 와 사용자 답을 따른다.

### WRAP
최종 리뷰 → 한 번의 수정 → 재리뷰 → LAUNCH → 전체 e2e:live → 스크린숏 → 배포.

## Review Focus

- 플래그 끔 = 오늘 그대로(지도 `studio`, API 404, 새 메시지 없음).
- 권한은 서버가 판단. 클라이언트는 디자인 id 만 보낸다.
- 재배치는 액터 한 줄 안에서: 같은 방 상태로 이어지고(방 seq, 음성 범위, 재생, 공연), 모두 spawn, 좌석 비움, 공연자는 새 부스.
- 지도는 모두 생성물(ADR-0007), `build --check` 깨끗, 보행 벡터가 서버 보행과 일치.
- M17 파일과 겹치지 않음(U1 전까지).
