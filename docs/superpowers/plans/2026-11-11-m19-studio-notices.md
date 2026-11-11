# M19 작업실 공지 구현 계획

**목표:**
1. **작업실 공지.** 작업실마다 게시 기간이 있는 공지 목록. ALLOCATED 작업실은 **주인**이 작업실 컴퓨터에서, PUBLIC 작업실은 **관리자**가 관리자 페이지에서 관리한다. 손님이 작업실에 **들어오면** 게시 중인 공지가 창으로 뜬다.
2. **작업실 컴퓨터 탭 카테고리.** 주인 탭 8개를 카테고리 몇 개로 묶어 데스크톱과 폰에서 모두 맞게 한다.

**왜(사용자, 2026-11-11):** 주인은 "오늘 밤 9시 라이브", "이번 주는 로파이 위주" 처럼 지금 작업실에서 무슨 일이 있는지 손님에게 알리고 싶다. 공연 일정보다 일반 공지 목록이 더 넓게 쓰인다(일정은 나중에 시간이 붙은 공지가 될 수 있다). 컴퓨터 탭은 8개가 되어 폰에서 넘친다.

**승인된 디자인:** 목업 https://claude.ai/artifact/LrLNzRZRB9cNYR83dyTkNW (아트보드 6개, ①–⑥). 사본: `.superpowers/sdd/2026-11-11-m19-studio-notices/mockup/project/*.dc.html`. 목업과 아래 내용은 구속력이 있다. 탭 카테고리는 아직 사용자가 못 봤다 → T1 의 목업 GO 전에는 확정이 아니다.

오케스트레이터 판정은 레저 `.superpowers/sdd/2026-11-11-m19-studio-notices/progress.md` 의 "Rulings"(R1…)이고, 이 문서와 다르면 판정이 이긴다.

## 이름 (중요)

`StudioNotice`/`studio_notice`(신청 결과 알림, V6)와 `widgets/studio-notice`, 게시판 `Notice`(bulletin)가 **이미 있다.** 그래서 이번 기능의 코드 이름은 **`StudioAnnouncement`** 다(표 `studio_announcement`, REST `.../announcements`, 웹 `studio-announcement`). 화면 글자는 "공지". 플래그 이름만 계획대로 `studio-notices` 다.

## 사용자에게 보이는 기본값 (먼저 읽기)

- **주인 탭 "공지"(①):** 설명 한 줄, "게시 중 N개 · 최대 10개" + "+ 공지 쓰기". 행 = 제목, 내용, 기간, `고정`/`예약됨` 배지, 고치기·내리기. "지난 공지 N개 보기" → 끝난 공지, 각각 다시 걸기. 작업실 이름 머리말 없음.
- **쓰기/고치기(②):** 제목 ≤40자(한 줄), 내용 ≤300자(여러 줄), 기간 시작일 ~ 끝일(최대 30일), "기간 없이 계속 걸기"(작업실마다 1개), "맨 위에 고정"(작업실마다 1개). 시작일이 미래면 예약됨(주인만 보임), 그날 저절로 올라간다. 끝나면 저절로 내려간다.
- **입장 창(③, 폰 ⑤):** 손님이 작업실에 **들어올 때만**. 다시 연결, M18 디자인 바꾸기 재배치, 방 안 이동에서는 안 뜬다. 주인이 자기 작업실에 들어올 때 안 뜬다. 제목 "<작업실 이름> 공지". 고정 먼저, 그다음 최신순. 공지마다 "일주일 동안 안 보기", 확인 하나로 닫는다. 폰은 바텀 시트, 44px, 확인 막대 고정. 보여 줄 공지가 없으면 창 없음.
- **"일주일 동안 안 보기"는 브라우저에만(사용자 결정):** 공지 id + 버전으로 저장. 고치면 다시 보이고 새 공지는 항상 보인다. 체크 후 7일 뒤 만료. 저장소 접근은 모두 try/catch, 막히면 매번 보인다. 서버 열 없음.
- **패널 줄(④):** 창을 닫은 뒤 오른쪽 패널 맨 위 한 줄 "공지 · <맨 위 공지 제목> 외 N개 ›". 누르면 창이 다시 열린다(안 보기로 숨긴 공지도 보임). 게시 중인 공지가 없으면 줄 없음.
- **관리자(⑥):** 새 관리자 탭 "공개 작업실 공지": 공개 작업실 목록(작업실마다 게시 중 개수) → 주인과 같은 목록·편집기.
- **반복 글자 금지(M17):** 창 제목·탭·패널 머리말이 이미 말하는 것을 되풀이하지 않는다.

## 전역 제약

- **기능 플래그(병렬 규칙 11):** 웹 `VITE_FEATURE_STUDIO_NOTICES` → `features.studioNotices`, 서버 `loft.features.studio-notices`(`LOFT_FEATURES_STUDIO_NOTICES`, 기본 false). dev·e2e·vitest·IT 에서 켬. **꺼져 있으면 오늘 그대로:** 공지 API 404, 공지 탭·창·패널 줄·관리자 탭 없음, `announcements_revision` 은 늘 0. LAUNCH 커밋에서 켠다. **탭 카테고리(T1)는 플래그 없이** 들어간다.
- **BC:** 새 BC 없음. 공지는 **studio BC** 가 소유한다(주인·종류·반납·회수가 모두 거기 있다). world 는 기존 디렉터리 경로(`StudioChanged` → `StudioUpdated`)로 리비전 숫자만 전한다. 새 BC 간선 없음.
- **Flyway:** 작업자는 `V960__…` 로 쓰고 오케스트레이터가 merge 직전 rebase 때 다음 빈 번호로 바꾼다(지금 V23). **ADR:** 다음 빈 번호(지금 0027), S1 이 쓴다.
- **Protobuf:** 추가만. `StudioInfo.announcements_revision = 9`(uint64). 새 oneof 메시지 없음(M19 블록 210–219 는 예약만).
- **M18 과 병렬:** M18 LAUNCH 의 플래그 파일(`application.yml` 의 `studio-designs`, `.env.*`, compose, `Dockerfile` ARG, `server-flags.sh`, 배포 preflight)은 M18 배포 전까지 M19 가 고치지 않는다. M19 플래그 줄은 M19 LAUNCH 에서만 그 파일들에 더한다(S1·W1 은 `application.yml`·dev·e2e yml·`features.ts`·`.env.development`/테스트 설정 정도만).
- **오류 코드:** `STU-032`… (`docs/NAMING.md` 에 등록, 아래 표).
- **텍스트 안전:** 공지는 일반 텍스트로만 렌더한다(HTML 금지, `dangerouslySetInnerHTML` 금지). 줄바꿈 유지(`white-space: pre-line`). 서버 규칙은 `StudioIntro`/`DoorIntro` 와 같은 `Text` 규칙: NFC, 앞뒤 공백 제거, 코드 포인트로 길이. 제목 = 한 줄(제어 문자·줄바꿈 금지) 1–40, 내용 = 0–300, `\n` 만 허용(다른 제어 문자 금지, `\r\n` → `\n`).

## 데이터 모델 (S1)

`studio_announcement`:

| 열 | 형 | 뜻 |
|---|---|---|
| `id` | uuid pk | |
| `studio_id` | fk → studio, on delete cascade | |
| `title` | varchar | 1–40 코드 포인트 |
| `body` | varchar | 0–300 코드 포인트 |
| `starts_at` | timestamptz not null | 시작일 00:00 KST 의 UTC |
| `ends_at` | timestamptz null | 끝일 다음날 00:00 KST 의 UTC(배타적 끝). null = 기간 없이 계속 |
| `pinned` | boolean | |
| `taken_down_at` | timestamptz null | 내리기 시각(끝난 공지가 됨) |
| `version` | bigint | 고칠 때마다 +1. 낙관적 잠금 겸 "안 보기" 키 |
| `created_at`, `updated_at` | timestamptz | |

- `studio.announcements_revision bigint not null default 0`: 그 작업실의 공지가 바뀔 때마다 같은 트랜잭션에서 +1.
- **상태(시각 `now`):** 내림 = `taken_down_at` 있음 → 끝남. 아니면 `now < starts_at` = 예약됨, `ends_at` 이 있고 `now ≥ ends_at` = 끝남, 그 밖 = 게시 중. 끝난 시각 = `taken_down_at` 또는 `ends_at`.
- **제약(R4):** 끝나지 않은 공지(게시 중 + 예약됨) ≤ 10, 그중 고정 ≤ 1, 기간 없음 ≤ 1. 기간 = 끝일 − 시작일 + 1 ≤ 30일. 시작일 ≤ 오늘 + 60일. 새로 쓰거나 기간을 바꿀 때 끝일 ≥ 오늘(KST).
- **경쟁(R5):** 쓰기·고치기·다시 걸기·내리기는 같은 트랜잭션에서 `studio` 행을 `FOR UPDATE` 로 잠그고 센 뒤 쓴다 → 동시에 두 번 저장해도 11번째는 `STU-033`.
- **보존(R6):** 끝난 지 30일 지난 공지는 지운다. studio-infra 의 하루 한 번 `@Scheduled` 정리 + 읽을 때도 30일 지난 것은 빼고 보여 준다.
- **반납·회수·재배정·주인 삭제(R7):** 그 작업실의 공지를 모두 지운다(M17 재생목록과 같은 자리, 같은 트랜잭션). 새 배정은 빈 목록에서 시작한다.

## REST 계약 (S1 구현, W1·W2 소비)

| 메서드 | 경로 | 누가 | 본문 → 응답 |
|---|---|---|---|
| GET | `/api/me/studio/announcements` | ACTIVE ALLOCATED 주인 | → `{items, ended}`(예약·게시 중 + 30일 안의 끝난 공지) |
| POST | `/api/me/studio/announcements` | 주인 | `{title, body, startDate, endDate\|null, pinned}` → 201 항목 |
| PUT | `/api/me/studio/announcements/{id}` | 주인 | 위 + `version` → 200 항목 (다시 걸기도 PUT) |
| POST | `/api/me/studio/announcements/{id}/take-down` | 주인 | `{version}` → 200 항목 |
| GET/POST/PUT/POST take-down | `/api/admin/studios/{studioId}/announcements[...]` | 관리자 | 같은 모양. 쓰기·고치기·다시 걸기 = **PUBLIC 만**(`STU-032`), 읽기·내리기 = **모든 작업실**(관리자 내려받기, R9) |
| GET | `/api/admin/studio-announcements` | 관리자 | 공개 작업실마다 `{studioId, name, activeCount}` |
| GET | `/api/studios/{studioId}/announcements` | 로그인 사용자 | → `{revision, items(게시 중만, 고정 먼저 → 시작 최신순), nextChangeAt\|null}` |

- 항목: `{id, title, body, startDate, endDate|null, pinned, version, state: SCHEDULED|ACTIVE|ENDED, endedAt|null}`. 날짜는 `YYYY-MM-DD`(KST 달력 날짜). 손님 읽기는 `state` 를 빼도 된다.
- `nextChangeAt` = 지금 이후 가장 가까운 예약 시작 또는 게시 중 끝 시각(UTC). 내용은 알려 주지 않는다. 손님 클라이언트는 그 시각에 다시 읽는다.
- 손님 읽기 권한(R8): M17 재생목록 읽기(PLY-005)와 같다 — **방 안에 있는 사람 + 주인(어디서든) + 공개 작업실이면 관리자.** 잠긴 방의 공지가 문밖에 새지 않는다. 같은 world 조회 방식을 다시 쓴다.
- 플래그 끔 = 모두 404.

## 실시간 (S1)

- `StudioInfo.announcements_revision`(uint64, 필드 9)을 world 디렉터리 항목까지 싣는다. 공지가 바뀌면 studio BC 가 이미 있는 이벤트 경로로 world 에 알리고(`StudioChanged` 재조회), 액터는 방 안에 이미 하는 `StudioUpdated` 를 보낸다. 방 스냅숏의 `StudioInfo` 에도 들어간다 → 다시 연결해도 최신 리비전.
- 웹: 리비전이 바뀌면 손님 공지를 다시 읽는다. 패널 줄은 바로 바뀌고 **창은 다시 뜨지 않는다.** 예약 공지가 올라가는 순간은 `nextChangeAt` 타이머(0–5초 지터)로 다시 읽는다. 끝나는 순간은 같은 타이머.
- 디자인 재배치처럼 액터가 지도를 바꾸지 않으므로 다른 부작용 없음. 리비전만 바뀐 `StudioChanged` 는 재배치·복도 문 다시 그리기를 일으키지 않아야 한다(S1 이 확인하고 테스트).

## 웹 (T1, W1, W2)

- **탭 카테고리(T1, 플래그 없음, 목업 GO 먼저):** 작업실(기본 관리, 디자인, 문 꾸미기) · 음악(기본 재생목록, 큐 권한) · 사람(단골, 내보내기) · 공지. 플래그로 빠지는 항목은 숨기고, 항목이 하나뿐인 카테고리는 둘째 줄 없음. 데스크톱 = 왼쪽 내비에 카테고리 이름 + 그 아래 항목. 폰 = 카테고리 한 줄(가로 스크롤 없음) + 항목 둘째 줄(세그먼트), 44px. 선택한 카테고리 + 항목이 곧 이름이므로 머리말을 되풀이하지 않는다. 카테고리로 돌아가면 그 카테고리에서 마지막에 연 항목. 마지막에 연 탭은 지금처럼 기억한다. 손님 `Info` 는 그대로.
- **주인·관리자 화면(W1):** 탭 "공지"(①), 쓰기/고치기(②), 지난 공지, 관리자 탭(⑥). 기간 없음·고정이 이미 있으면 체크 상자를 끄고 "(1개만 · 지금은 '<제목>'이 걸려 있어요)".
- **손님 창·패널 줄(W2):** 입장 감지는 `StudioEntered` 리스너(기존 `studioEnteredListeners`)만. 스냅숏(다시 연결)·`StudioRedesigned` 는 입장이 아니다. 주인이 자기 ALLOCATED 작업실에 들어오면 창 없음(패널 줄은 있음).
- **안 보기 저장(R12):** `localStorage["loft.studioAnnouncements.dismissed.v1"]` = `{"<id>:<version>": <만료 epoch ms>}`. 읽을 때 만료된 것을 지우고, 200개를 넘으면 오래된 것부터 버린다. 모든 접근 try/catch.
- **창·줄 상태 공유(R13):** 한 곳(`features/studio-announcement` 의 스토어 + react-query 키 `["studio", id, "announcements"]`). 창 모드 = `entry`(안 보기 거른 목록) 또는 `all`(패널 줄에서 연 것, 다 보임). 창은 열려 있는 동안 최신 목록을 따른다: 고쳐진 공지는 새 내용으로, 끝난 공지는 빠지고, 다 빠지면 창이 닫힌다. 체크는 닫을 때(확인·✕·Esc) 그때 본 id:version 으로 저장.

## 오류 코드 (`docs/NAMING.md`)

| 코드 | HTTP | 뜻 |
|---|---|---|
| `STU-032` | 409 | 관리자가 PUBLIC 이 아닌 작업실 공지를 쓰거나 고치려 함 |
| `STU-033` | 409 | 끝나지 않은 공지가 이미 10개 |
| `STU-034` | 409 | 고정 공지가 이미 있음 |
| `STU-035` | 409 | 기간 없는 공지가 이미 있음 |
| `STU-036` | 400 | 기간이 잘못됨(끝 < 시작, 30일 넘음, 끝일이 지남, 시작이 60일 넘게 뒤) |
| `STU-037` | 400 | 제목·내용이 잘못됨(길이, 줄바꿈, 제어 문자) |
| `STU-038` | 404 | 공지가 없음(다른 작업실 것 포함) |
| `STU-039` | 409 | 버전이 맞지 않음(다른 곳에서 고쳐짐) |

주인이 아님·작업실 없음은 기존 `/api/me/studio` 코드, 손님 읽기 권한 없음은 기존 접근 코드를 쓴다. 번호는 rebase 때 M18 LAUNCH 가 코드를 더했으면 밀린다.

## 작업 분할

- **W0:** PLAN(이 문서).
- **W1:** S1(server + protocol) ∥ T1(웹 탭 카테고리: 먼저 실제 앱 스크린숏 → **플래너 목업 GO** → 마무리).
- **W2:** W1(주인·관리자 화면) ∥ W2(손님 창·패널 줄). S1 merge 뒤, W1 은 T1 merge 뒤.
- **W3:** L(live spec).
- **WRAP:** 최종 리뷰 → 한 번의 수정 → 재리뷰 → LAUNCH(플래그 켬, M18 LAUNCH 뒤) → 전체 e2e:live 1회 → 스크린숏 GO → 배포 잠금(M18 배포 뒤).

### Task S1 — studio BC + REST + 프로토콜 (server + packages/protocol)
도메인(`StudioAnnouncement`, 상태, 제약, KST 날짜 ↔ UTC), Flyway, 서비스(주인/관리자, 행 잠금), REST 와 OpenAPI, 정리 작업, 반납·회수·주인 삭제 정리, `announcements_revision` + world 디렉터리 전달, 플래그, 오류 코드, ADR-0027, 웹 `schema.d.ts` 재생성. 웹 화면은 만들지 않는다.

### Task T1 — 컴퓨터 탭 카테고리 (apps/web)
`GameWindow` 에 카테고리(그룹) 탭, `managementTabs` → 카테고리 정의, 폰 두 줄, 접근성(roving tab, 화살표), 테스트. 1단계 = 실제 앱 스크린숏(데스크톱 1920 내비, 폰 412 내비, 카테고리마다 주인 화면 하나) → 오케스트레이터가 플래너에게 GO 를 받는다 → 2단계 마무리.

### Task W1 — 공지 관리 화면 (apps/web)
주인 탭 "공지"(①②, 지난 공지, 다시 걸기), 관리자 탭 "공개 작업실 공지"(⑥), 공용 API 클라이언트, 플래그, 폰.

### Task W2 — 입장 창 + 패널 줄 (apps/web)
입장 감지, 창(③⑤), 안 보기 저장, 패널 줄(④), 리비전·`nextChangeAt` 다시 읽기, 플래그.

### Task L — live spec
진짜 서버: 주인이 쓰면 손님 입장 때 창, 안 보기 → 다시 들어와도 안 뜸 → 고치면 다시 뜸, 방 안 사람은 줄만 바뀌고 창 안 뜸, 예약 공지(시계 조작 또는 짧은 기간 대체), 10개 제한, 관리자 PUBLIC, 반납 시 삭제, 플래그 끔.

### WRAP
최종 리뷰 → 한 번의 수정 → 재리뷰 → LAUNCH → 전체 e2e:live → 스크린숏 → 배포.

## Review Focus

- 플래그 끔 = 오늘 그대로(API 404, 탭·창·줄·관리자 탭 없음, 리비전 0).
- 권한은 서버가 판단(주인 = ACTIVE ALLOCATED, 관리자 쓰기 = PUBLIC).
- 일반 텍스트만 렌더, 줄바꿈 유지, 서버 길이 규칙.
- 시간: KST 날짜 입력·표시, UTC 저장, 00:00 시작 ~ 끝일 23:59:59(배타적 다음날 00:00).
- 제약은 행 잠금 아래에서 센다(경쟁).
- 창은 입장 때만, 주인 자기 작업실 제외, 안 보기는 id+버전.
- 반복 글자 없음, 폰 44px, 가로 스크롤 없음.
